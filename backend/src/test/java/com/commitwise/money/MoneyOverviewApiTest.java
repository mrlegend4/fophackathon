package com.commitwise.money;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level tests for GET /api/money/overview: DTO contract, auth,
 * TRANSFER exclusion, aggregation values, and user isolation. Isolated
 * target directory; production data is never touched.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/money-api-test-data"
})
@AutoConfigureMockMvc
class MoneyOverviewApiTest {

    private static final String USER_HEADER = "X-User-Id";
    private static final Long OWNER_ID = 1L;
    private static final Long STRANGER_ID = 2L;
    private static final Path DATA_DIR = Path.of("target/money-api-test-data");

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
        // A dedicated user per test method: the shared Spring context
        // keeps in-memory store state across @BeforeEach file wipes (the
        // known OneDrive-locked-delete limitation), so each test owns a
        // pristine user whose aggregates are exactly its own fixtures.
    }

    /** Creates a fresh dedicated user and returns its actual store id. */
    private Long freshUser(String email) {
        AppUser created = users.save(new AppUser(email, "Money Test"));
        return created.getId();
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

    private BankAccount connectAccount(Long userId, String bankName) {
        return accounts.save(new BankAccount(users.findById(userId), bankName,
                "**** 1111", "Savings Account", "Holder",
                new BigDecimal("1000"), true, null));
    }

    private void addTx(BankAccount account, String merchant, String category,
                       String amount, Transaction.Type type, LocalDate date) {
        transactions.save(new Transaction(account, merchant, category,
                new BigDecimal(amount), type, date));
    }

    @Test
    void overviewReturnsFullDtoContract() throws Exception {
        Long testUser = freshUser("dto@example.com");
        BankAccount account = connectAccount(testUser, "Maybank");
        addTx(account, "Overview Salary", "Income", "4000.00",
                Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));
        addTx(account, "Overview Grab", "Transport", "18.50",
                Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        addTx(account, "Overview Netflix", "Subscriptions", "55.00",
                Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 3));
        addTx(account, "Overview Transfer", "Transfer", "250.00",
                Transaction.Type.TRANSFER, LocalDate.of(2026, 12, 4));

        mockMvc.perform(get("/api/money/overview").header(USER_HEADER, testUser))
                .andExpect(status().isOk())
                // Summary excludes the TRANSFER.
                .andExpect(jsonPath("$.summary.totalIncome").value(4000.00))
                .andExpect(jsonPath("$.summary.totalExpenses").value(73.50))
                .andExpect(jsonPath("$.summary.netCashFlow").value(3926.50))
                .andExpect(jsonPath("$.summary.transactionCount").value(3))
                // One month (all December), income 4000 / expenses 73.50.
                .andExpect(jsonPath("$.monthly.length()").value(1))
                .andExpect(jsonPath("$.monthly[0].month").value("2026-12"))
                .andExpect(jsonPath("$.monthly[0].income").value(4000.00))
                .andExpect(jsonPath("$.monthly[0].expenses").value(73.50))
                .andExpect(jsonPath("$.monthly[0].netCashFlow").value(3926.50))
                // Categories sorted descending: Subscriptions 55 > Transport 18.50.
                .andExpect(jsonPath("$.categories.length()").value(2))
                .andExpect(jsonPath("$.categories[0].category").value("Subscriptions"))
                .andExpect(jsonPath("$.categories[0].amount").value(55.00))
                .andExpect(jsonPath("$.categories[0].percentage").value(74.83))
                .andExpect(jsonPath("$.categories[1].category").value("Transport"))
                .andExpect(jsonPath("$.categories[1].amount").value(18.50))
                .andExpect(jsonPath("$.categories[1].percentage").value(25.17));
    }

    @Test
    void missingUserHeaderIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/money/overview"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidUserHeaderIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/money/overview").header(USER_HEADER, "abc"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void emptyHistoryReturnsZeroSummaryAndEmptyArrays() throws Exception {
        Long testUser = freshUser("empty@example.com");
        connectAccount(testUser, "Maybank");
        mockMvc.perform(get("/api/money/overview").header(USER_HEADER, testUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalIncome").value(0))
                .andExpect(jsonPath("$.summary.totalExpenses").value(0))
                .andExpect(jsonPath("$.summary.netCashFlow").value(0))
                .andExpect(jsonPath("$.summary.transactionCount").value(0))
                .andExpect(jsonPath("$.monthly.length()").value(0))
                .andExpect(jsonPath("$.categories.length()").value(0));
    }

    @Test
    void userIsolationStrangerSeesOnlyOwnData() throws Exception {
        Long testUserA = freshUser("iso-a@example.com");
        Long testUserB = freshUser("iso-b@example.com");
        BankAccount mine = connectAccount(testUserA, "Maybank");
        BankAccount theirs = connectAccount(testUserB, "CIMB");
        addTx(mine, "Isolation Owner Tx", "Food", "10.00",
                Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        addTx(theirs, "Isolation Stranger Tx", "Food", "999.00",
                Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));

        mockMvc.perform(get("/api/money/overview").header(USER_HEADER, testUserA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalExpenses").value(10.00))
                .andExpect(jsonPath("$.summary.transactionCount").value(1));

        mockMvc.perform(get("/api/money/overview").header(USER_HEADER, testUserB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalExpenses").value(999.00))
                .andExpect(jsonPath("$.summary.transactionCount").value(1));
    }

    @Test
    void archivedAccountHistoryIsAggregated() throws Exception {
        Long testUser = freshUser("arch@example.com");
        BankAccount archived = connectAccount(testUser, "GXBank");
        addTx(archived, "Archived Overview Tx", "Food", "80.00",
                Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        accounts.save(archived.withArchived(true));

        mockMvc.perform(get("/api/money/overview").header(USER_HEADER, testUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalExpenses").value(80.00))
                .andExpect(jsonPath("$.summary.transactionCount").value(1));
    }

    @Test
    void monthlyOrderIsChronologicalOldestFirst() throws Exception {
        Long testUser = freshUser("order@example.com");
        BankAccount account = connectAccount(testUser, "Maybank");
        addTx(account, "Order Dec", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        addTx(account, "Order Oct", "Food", "20.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 10, 1));
        addTx(account, "Order Nov", "Food", "30.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 11, 1));

        mockMvc.perform(get("/api/money/overview").header(USER_HEADER, testUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthly.length()").value(3))
                .andExpect(jsonPath("$.monthly[0].month").value("2026-10"))
                .andExpect(jsonPath("$.monthly[1].month").value("2026-11"))
                .andExpect(jsonPath("$.monthly[2].month").value("2026-12"));
    }
}
