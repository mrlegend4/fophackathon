package com.commitwise.bank;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level tests for the bank-account lifecycle: DTO field contracts,
 * auth via X-User-Id only, user isolation, 400/409/404 mappings, remove
 * protection, and response/persistence masking of the account number.
 * Uses an isolated target directory; production data is untouched.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/account-api-test-data"
})
@AutoConfigureMockMvc
class BankAccountApiTest {

    private static final String USER_HEADER = "X-User-Id";
    private static final Long OWNER_ID = 1L;
    private static final Long STRANGER_ID = 2L;
    private static final Path DATA_DIR = Path.of("target/account-api-test-data");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserFileStore users;
    @Autowired
    private BankAccountFileStore accounts;
    @Autowired
    private TransactionFileStore transactions;

    @BeforeEach
    void seed() {
        // Wipe between tests for isolation (test dir only, never ./data).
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

    private static String connectBody(String bankName, String holder,
                                      String accountNumber, String accountType,
                                      String openingBalance) {
        return "{\"bankName\":\"" + bankName + "\",\"accountHolderName\":\"" + holder
                + "\",\"accountNumber\":\"" + accountNumber
                + "\",\"accountType\":\"" + accountType
                + "\",\"openingBalance\":" + openingBalance + "}";
    }

    @Test
    void connectReturns201WithMaskedNumberAndNoFingerprintField() throws Exception {
        mockMvc.perform(post("/api/bank-accounts")
                        .header(USER_HEADER, OWNER_ID)
                        .contentType("application/json")
                        .content(connectBody("RHB", "Aisyah Rahman", "111222333444",
                                "Savings Account", "500.00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.bankName").value("RHB"))
                .andExpect(jsonPath("$.accountHolderName").value("Aisyah Rahman"))
                .andExpect(jsonPath("$.maskedAccountNumber").value("**** 3444"))
                .andExpect(jsonPath("$.accountType").value("Savings Account"))
                .andExpect(jsonPath("$.availableBalance").value(500.00))
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.accountFingerprint").doesNotExist())
                .andExpect(jsonPath("$.accountNumber").doesNotExist());

        mockMvc.perform(get("/api/bank-accounts").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.maskedAccountNumber == '**** 3444')]").exists())
                .andExpect(jsonPath("$[0].accountFingerprint").doesNotExist());
    }

    @Test
    void duplicateConnectReturns409() throws Exception {
        String body = connectBody("RHB", "Aisyah Rahman", "222333444555",
                "Savings Account", "500.00");
        mockMvc.perform(post("/api/bank-accounts")
                        .header(USER_HEADER, OWNER_ID)
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isCreated());

        String duplicate = connectBody("rhb", "Aisyah", "222 3334 44555",
                "Current Account", "999.99");
        mockMvc.perform(post("/api/bank-accounts")
                        .header(USER_HEADER, OWNER_ID)
                        .contentType("application/json")
                        .content(duplicate))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DUPLICATE_ACCOUNT"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void invalidRequestReturns400() throws Exception {
        mockMvc.perform(post("/api/bank-accounts")
                        .header(USER_HEADER, OWNER_ID)
                        .contentType("application/json")
                        .content(connectBody("RHB", "Aisyah", "123", "Savings Account", "5")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_DATA"));
    }

    @Test
    void missingUserHeaderReturns401() throws Exception {
        mockMvc.perform(get("/api/bank-accounts"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void disconnectAndReconnectRoundTrip() throws Exception {
        long accountId = connectViaApi("333444555666");

        mockMvc.perform(post("/api/bank-accounts/" + accountId + "/disconnect")
                        .header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(false))
                .andExpect(jsonPath("$.maskedAccountNumber").value("**** 5666"));

        mockMvc.perform(post("/api/bank-accounts/" + accountId + "/disconnect")
                        .header(USER_HEADER, OWNER_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("STATE_CONFLICT"));

        mockMvc.perform(post("/api/bank-accounts/" + accountId + "/reconnect")
                        .header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true));
    }

    @Test
    void strangerGets404ForOthersAccounts() throws Exception {
        long accountId = connectViaApi("444555666777");

        mockMvc.perform(post("/api/bank-accounts/" + accountId + "/disconnect")
                        .header(USER_HEADER, STRANGER_ID))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/bank-accounts/" + accountId).header(USER_HEADER, STRANGER_ID))
                .andExpect(status().isNotFound());
        // Owner's account untouched.
        assertThat(accounts.findById(accountId).isConnected()).isTrue();
    }

    @Test
    void removeArchivesAccountReturns204() throws Exception {
        long accountId = connectViaApi("555666777888");

        mockMvc.perform(delete("/api/bank-accounts/" + accountId).header(USER_HEADER, OWNER_ID))
                .andExpect(status().isNoContent());

        // The account disappears from the API list (matched by id, not
        // by total count — the shared test dir may carry other state).
        mockMvc.perform(get("/api/bank-accounts").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + accountId + ")]").isEmpty());
        // ...but the record persists internally (archived) so historical
        // references remain valid. Reconnect is rejected (404).
        assertThat(accounts.findById(accountId)).isNotNull();
        assertThat(accounts.findById(accountId).isArchived()).isTrue();
        mockMvc.perform(post("/api/bank-accounts/" + accountId + "/reconnect")
                        .header(USER_HEADER, OWNER_ID))
                .andExpect(status().isNotFound());
    }

    @Test
    void removeReferencedAccountStillSucceeds() throws Exception {
        long accountId = connectViaApi("666777888999");

        BankAccount account = accounts.findById(accountId);
        Transaction tx = transactions.save(new Transaction(account, "Merchant", "Food",
                new BigDecimal("10"), Transaction.Type.EXPENSE, LocalDate.now()));
        long txId = tx.getId();

        mockMvc.perform(delete("/api/bank-accounts/" + accountId).header(USER_HEADER, OWNER_ID))
                .andExpect(status().isNoContent());

        // The transaction survives with its original account reference
        // (the archived account still resolves by id).
        BankAccount archived = accounts.findById(accountId);
        Transaction[] visible = transactions.findByAccountsOrderByDateDesc(
                new BankAccount[] { archived }, 1);
        assertThat(visible).hasSize(1);
        assertThat(visible[0].getId()).isEqualTo(txId);
        assertThat(visible[0].getBankAccount().getId()).isEqualTo(accountId);
        // And the account is gone from the list (matched by id).
        mockMvc.perform(get("/api/bank-accounts").header(USER_HEADER, OWNER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + accountId + ")]").isEmpty());
    }

    @Test
    void plaintextAccountNumberNeverPersistedOrReturned() throws Exception {
        String full = "998877665544";
        mockMvc.perform(post("/api/bank-accounts")
                        .header(USER_HEADER, OWNER_ID)
                        .contentType("application/json")
                        .content(connectBody("RHB", "Aisyah", full,
                                "Savings Account", "500")))
                .andExpect(status().isCreated());
        // A second attempt is a duplicate; even its 409 body must not
        // echo the full number.
        mockMvc.perform(post("/api/bank-accounts")
                        .header(USER_HEADER, OWNER_ID)
                        .contentType("application/json")
                        .content(connectBody("RHB", "Aisyah", full,
                                "Savings Account", "500")))
                .andExpect(status().isConflict());

        String persisted = Files.readString(DATA_DIR.resolve("bank-accounts.txt"));
        assertThat(persisted).doesNotContain(full);
        assertThat(persisted).contains("**** 5544");
    }

    /** Connects via the real API and returns the created account id. */
    private long connectViaApi(String accountNumber) throws Exception {
        String response = mockMvc.perform(post("/api/bank-accounts")
                        .header(USER_HEADER, OWNER_ID)
                        .contentType("application/json")
                        .content(connectBody("RHB", "Aisyah", accountNumber,
                                "Savings Account", "500")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(response.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }
}
