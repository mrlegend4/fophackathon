package com.commitwise.transaction;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level tests for GET /api/transactions: user scoping, archived and
 * disconnected account history inclusion, ordering determinism, empty
 * lists, and field masking. Uses an isolated target directory; the
 * production data dir is never touched.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/transaction-api-test-data"
})
@AutoConfigureMockMvc
class TransactionApiTest {

    private static final String USER_HEADER = "X-User-Id";
    private static final Long OWNER_ID = 1L;
    private static final Long STRANGER_ID = 2L;
    private static final Path DATA_DIR = Path.of("target/transaction-api-test-data");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserFileStore users;
    @Autowired
    private BankAccountFileStore accounts;
    @Autowired
    private TransactionFileStore transactions;

    @BeforeEach
    void seed() throws Exception {
        deleteRecursively(DATA_DIR);
        if (users.findById(OWNER_ID) == null) {
            users.save(new AppUser("owner@example.com", "Aisyah Rahman"));
        }
        if (users.findById(STRANGER_ID) == null) {
            users.save(new AppUser("stranger@example.com", "Someone Else"));
        }
    }

    private static void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (Exception ignored) {
                    // best effort; OneDrive locks can delay deletion
                }
            });
        } catch (Exception ignored) {
            // best effort
        }
    }

    private BankAccount connectAccount(Long userId, String bankName, String number, String holder) {
        return accounts.save(new BankAccount(
                users.findById(userId), bankName,
                BankAccount.maskAccountNumber(number), "Savings Account",
                holder, new BigDecimal("1000"), true, null));
    }

    private void addTransaction(BankAccount account, String merchant, String category,
                                String amount, Transaction.Type type, LocalDate date) {
        transactions.save(new Transaction(account, merchant, category,
                new BigDecimal(amount), type, date));
    }

    @Test
    void userReceivesOwnTransactionsOnly() throws Exception {
        BankAccount mine = connectAccount(OWNER_ID, "Maybank", "1111111111", "Aisyah Rahman");
        BankAccount theirs = connectAccount(STRANGER_ID, "CIMB", "2222222222", "Someone Else");
        addTransaction(mine, "Owner Grab Tx", "Transport", "18.50", Transaction.Type.EXPENSE, LocalDate.now());
        addTransaction(theirs, "Stranger Shopee Tx", "Shopping", "89.90", Transaction.Type.EXPENSE, LocalDate.now());

        // Match by unique merchant: shared test dirs can carry state from
        // earlier context boots (SeedData + other tests' users).
        mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Owner Grab Tx')]").exists())
                .andExpect(jsonPath("$[?(@.merchant == 'Stranger Shopee Tx')]").isEmpty());

        mockMvc.perform(get("/api/transactions").header(USER_HEADER, STRANGER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Stranger Shopee Tx')]").exists())
                .andExpect(jsonPath("$[?(@.merchant == 'Owner Grab Tx')]").isEmpty());
    }

    @Test
    void disconnectedAccountHistoryIsReturned() throws Exception {
        BankAccount account = connectAccount(OWNER_ID, "Maybank", "1111111111", "Aisyah Rahman");
        addTransaction(account, "Disconnected Grab Tx", "Transport", "18.50", Transaction.Type.EXPENSE, LocalDate.now());
        // Disconnect: record retained, excluded from Safe to Spend, but
        // its history must remain.
        accounts.save(account.withConnected(false));

        mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Disconnected Grab Tx')]").exists());
    }

    @Test
    void archivedAccountHistoryIsReturnedWithBankDetails() throws Exception {
        BankAccount account = connectAccount(OWNER_ID, "GXBank", "7201999888", "Aisyah Rahman");
        addTransaction(account, "Archived Netflix Tx", "Subscriptions", "55.00",
                Transaction.Type.EXPENSE, LocalDate.now().plusYears(40));
        accounts.save(account.withArchived(true));

        // The archived account is excluded from the active list...
        assertThat(accounts.findByUserId(OWNER_ID).length).isLessThanOrEqualTo(
                accounts.findByUserIdIncludingArchived(OWNER_ID).length - 1);
        // ...but its transaction is present in the history with its bank
        // details intact (existence via filter; exact id compared from
        // the parsed body).
        String body = mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Archived Netflix Tx')]").exists())
                .andExpect(jsonPath("$[?(@.merchant == 'Archived Netflix Tx')].bankName").value("GXBank"))
                .andExpect(jsonPath("$[?(@.merchant == 'Archived Netflix Tx')].maskedAccountNumber").value("**** 9888"))
                .andReturn().getResponse().getContentAsString();
        com.fasterxml.jackson.databind.JsonNode array =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        boolean found = false;
        for (int i = 0; i < array.size(); i++) {
            if (array.get(i).get("merchant").asText().equals("Archived Netflix Tx")) {
                assertThat(array.get(i).get("bankAccountId").asLong()).isEqualTo(account.getId());
                found = true;
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void mixedAccountStatesAllContributeHistory() throws Exception {
        BankAccount connected = connectAccount(OWNER_ID, "Maybank", "1111111111", "Aisyah Rahman");
        BankAccount disconnected = connectAccount(OWNER_ID, "CIMB", "2222222222", "Aisyah Rahman");
        BankAccount archived = connectAccount(OWNER_ID, "GXBank", "3333333333", "Aisyah Rahman");
        accounts.save(disconnected.withConnected(false));
        accounts.save(archived.withArchived(true));
        LocalDate future = LocalDate.now().plusYears(41);
        addTransaction(connected, "Tx Connected Marker", "Transport", "10", Transaction.Type.EXPENSE, future);
        addTransaction(disconnected, "Tx Disconnected Marker", "Food", "20", Transaction.Type.EXPENSE, future);
        addTransaction(archived, "Tx Archived Marker", "Shopping", "30", Transaction.Type.EXPENSE, future);

        mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Tx Connected Marker')]").exists())
                .andExpect(jsonPath("$[?(@.merchant == 'Tx Disconnected Marker')]").exists())
                .andExpect(jsonPath("$[?(@.merchant == 'Tx Archived Marker')]").exists());
    }

    @Test
    void emptyTransactionListReturnsEmptyArrayForFreshUser() throws Exception {
        // A user with no accounts and no transactions gets [] — verified
        // through a dedicated empty user rather than the shared owner
        // (whose dir may carry earlier state).
        Long emptyUserId = 77L;
        users.save(new AppUser("empty@example.com", "Empty User"));
        mockMvc.perform(get("/api/transactions").header(USER_HEADER, emptyUserId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void missingUserHeaderIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/transactions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownUserHeaderIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/transactions").header(USER_HEADER, "abc"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void orderingIsDateDescWithDeterministicIdTiebreaker() throws Exception {
        BankAccount account = connectAccount(OWNER_ID, "RHB", "4444555566", "Aisyah Rahman");
        LocalDate today = LocalDate.now().plusYears(50);
        LocalDate lastMonth = today.minusMonths(1);
        addTransaction(account, "Ordering Older Same-Day", "Transport", "1", Transaction.Type.EXPENSE, today);
        addTransaction(account, "Ordering Newer Same-Day", "Transport", "2", Transaction.Type.EXPENSE, today);
        addTransaction(account, "Ordering Last Month", "Transport", "3", Transaction.Type.EXPENSE, lastMonth);

        // Assert the relative positions of this test's own markers by
        // reading the ordered list and comparing indices — immune to
        // other records' positions in the shared store.
        String body = mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        com.fasterxml.jackson.databind.JsonNode array =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        int newer = -1;
        int older = -1;
        int last = -1;
        for (int i = 0; i < array.size(); i++) {
            String merchant = array.get(i).get("merchant").asText();
            if (merchant.equals("Ordering Newer Same-Day")) newer = i;
            if (merchant.equals("Ordering Older Same-Day")) older = i;
            if (merchant.equals("Ordering Last Month")) last = i;
        }
        assertThat(newer).isGreaterThanOrEqualTo(0);
        assertThat(older).isGreaterThanOrEqualTo(0);
        assertThat(last).isGreaterThanOrEqualTo(0);
        // Newest date first; same-date pair ordered by higher id first;
        // the earlier date strictly last among the three.
        assertThat(newer).isLessThan(older);
        assertThat(older).isLessThan(last);
    }

    @Test
    void dtoContainsOnlyModelSupportedFieldsAndMaskedNumber() throws Exception {
        BankAccount account = connectAccount(OWNER_ID, "RHB", "4444555566", "Aisyah Rahman");
        addTransaction(account, "Dto Shape Salary Tx", "Income", "4000.00", Transaction.Type.INCOME, LocalDate.now().plusYears(60));

        String body = mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Dto Shape Salary Tx')].type").value("INCOME"))
                .andExpect(jsonPath("$[?(@.merchant == 'Dto Shape Salary Tx')].amount").value(4000.00))
                .andExpect(jsonPath("$[?(@.merchant == 'Dto Shape Salary Tx')].category").value("Income"))
                .andExpect(jsonPath("$[?(@.merchant == 'Dto Shape Salary Tx')].transactionDate").exists())
                .andExpect(jsonPath("$[0].accountNumber").doesNotExist())
                .andExpect(jsonPath("$[0].bankAccount").doesNotExist())
                .andExpect(jsonPath("$[0].time").doesNotExist())
                .andExpect(jsonPath("$[0].reference").doesNotExist())
                .andExpect(jsonPath("$[0].note").doesNotExist())
                .andExpect(jsonPath("$[0].status").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        // The full account number never appears anywhere in the payload;
        // the masked value (last four of 4444555566) does.
        assertThat(body).doesNotContain("4444555566");
        assertThat(body).contains("**** 5566");
    }

    @Test
    void transferTypeIsPreserved() throws Exception {
        BankAccount account = connectAccount(OWNER_ID, "RHB", "4444555566", "Aisyah Rahman");
        addTransaction(account, "Transfer Type Tx", "Transfer", "250.00",
                Transaction.Type.TRANSFER, LocalDate.now().plusYears(61));
        mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Transfer Type Tx')].type").value("TRANSFER"));
    }

    @Test
    void bigDecimalPrecisionIsPreserved() throws Exception {
        BankAccount account = connectAccount(OWNER_ID, "RHB", "4444555566", "Aisyah Rahman");
        addTransaction(account, "Precision Tx", "Transport", "1234.56", Transaction.Type.EXPENSE, LocalDate.now().plusYears(62));
        mockMvc.perform(get("/api/transactions").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.merchant == 'Precision Tx')].amount").value(1234.56));
    }
}
