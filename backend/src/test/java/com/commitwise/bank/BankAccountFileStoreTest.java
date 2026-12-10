package com.commitwise.bank;

import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Stage 2 tests: model validation and replacement semantics, dual-format
 * persistence, and the one-time demo-balance migration (idempotence,
 * isolation, restart survival, interrupted-migration resume).
 */
class BankAccountFileStoreTest {

    @TempDir
    Path tempDir;

    private AppUserFileStore users;
    private AppUser user1;
    private AppUser user2;

    @BeforeEach
    void setUp() {
        users = new AppUserFileStore(tempDir.toString());
        user1 = users.save(new AppUser("one@example.com", "One"));
        user2 = users.save(new AppUser("two@example.com", "Two"));
    }

    // ---- Model ----

    @Test
    void legacyFourArgumentConstructorDefaults() {
        BankAccount account = new BankAccount(user1, "RHB", "**** 0001", "Savings");
        assertThat(account.getAvailableBalance()).isNull();
        assertThat(account.isConnected()).isFalse();
    }

    @Test
    void fullConstructorAcceptsFields() {
        BankAccount account = new BankAccount(user1, "Public Bank", "**** 0002", "Current",
                new BigDecimal("1000.50"), true);
        assertThat(account.getAvailableBalance()).isEqualByComparingTo(new BigDecimal("1000.50"));
        assertThat(account.isConnected()).isTrue();
    }

    @Test
    void nullBalanceAccepted() {
        BankAccount account = new BankAccount(user1, "Hong Leong Bank", "**** 0003", "Savings",
                null, true);
        assertThat(account.getAvailableBalance()).isNull();
    }

    @Test
    void negativeBalanceRejected() {
        assertThatThrownBy(() -> new BankAccount(user1, "RHB", "**** 1", "S",
                new BigDecimal("-0.01"), true))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("availableBalance");
    }

    @Test
    void replacementPreservesIdentityAndId() {
        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount original = store.save(
                new BankAccount(user1, "Maybank", "**** 1111", "Savings",
                        new BigDecimal("500"), false));
        Long id = original.getId();

        BankAccount updated = original.withAvailableBalance(new BigDecimal("800")).withConnected(true);
        BankAccount saved = store.save(updated);

        assertThat(saved.getId()).isEqualTo(id);
        assertThat(saved.getBankName()).isEqualTo("Maybank");
        assertThat(saved.getMaskedAccountNumber()).isEqualTo("**** 1111");
        assertThat(saved.getUser().getId()).isEqualTo(user1.getId());
        assertThat(store.count()).isEqualTo(1); // replaced, not duplicated
    }

    @Test
    void withAvailableBalanceRejectsNegative() {
        BankAccount account = new BankAccount(user1, "RHB", "**** 1", "S",
                new BigDecimal("10"), true);
        assertThatThrownBy(() -> account.withAvailableBalance(new BigDecimal("-5")))
                .isInstanceOf(InvalidBankAccountException.class);
    }

    // ---- Persistence ----

    @Test
    void legacyFiveFieldLoading() {
        // A legacy line for a NON-demo account (user2, arbitrary mask) so
        // the demo migration never interferes with this test.
        String legacy = "1|" + user2.getId() + "|RHB|**** 9999|Savings";
        writeFile(legacy);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount loaded = store.findById(1L);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getAvailableBalance()).isNull();
        assertThat(loaded.isConnected()).isFalse();
        assertThat(loaded.getBankName()).isEqualTo("RHB");
        assertThat(loaded.getMaskedAccountNumber()).isEqualTo("**** 9999");
    }

    @Test
    void sevenFieldRoundTripPreservesPrecision() {
        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        store.save(new BankAccount(user1, "CIMB", "**** 2222", "Current",
                new BigDecimal("6320.42"), true));

        BankAccountFileStore reloaded = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount loaded = reloaded.findById(1L);
        assertThat(loaded.getAvailableBalance()).isEqualByComparingTo(new BigDecimal("6320.42"));
        // Exact plain-string precision survives.
        assertThat(loaded.getAvailableBalance().toPlainString()).isEqualTo("6320.42");
        assertThat(loaded.isConnected()).isTrue();
    }

    @Test
    void emptyBalanceFieldMeansNull() {
        writeFile("1|" + user1.getId() + "|RHB|**** 1|Savings||false");
        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(store.findById(1L).getAvailableBalance()).isNull();
        assertThat(store.findById(1L).isConnected()).isFalse();
    }

    @Test
    void invalidBalanceHandledAsCorruptRecord() {
        String content = "1|" + user1.getId() + "|RHB|**** 1|Savings|not-a-number|true\n"
                + "2|" + user1.getId() + "|CIMB|**** 2|Current|100|false\n";
        writeFile(content);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        // Only the valid record loads; the corrupt one is skipped.
        assertThat(store.count()).isEqualTo(1);
        assertThat(store.findById(2L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("100"));
    }

    @Test
    void invalidBooleanHandledAsCorruptRecord() {
        String content = "1|" + user1.getId() + "|RHB|**** 1|Savings|100|maybe\n"
                + "2|" + user1.getId() + "|CIMB|**** 2|Current|100|true\n";
        writeFile(content);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(store.count()).isEqualTo(1);
        assertThat(store.findById(2L).isConnected()).isTrue();
    }

    @Test
    void saveRewritesInCurrentFieldFormat() throws Exception {
        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        store.save(new BankAccount(user1, "Maybank", "**** 1111", "Savings",
                new BigDecimal("12450.80"), true));

        String line = Files.readAllLines(tempDir.resolve("bank-accounts.txt")).get(0);
        // limit -1 keeps the trailing empty fingerprint field.
        String[] f = line.split("\\|", -1);
        // Current format:
        // id|user|bank|maskedNumber|type|holder|balance|connected|fingerprint|archived
        assertThat(f.length).isEqualTo(10);
        assertThat(f[4]).isEqualTo("Savings");
        assertThat(f[5]).isEqualTo(user1.getDisplayName());
        assertThat(f[6]).isEqualTo("12450.80");
        assertThat(f[7]).isEqualTo("true");
        assertThat(f[8]).isEmpty();
        assertThat(f[9]).isEqualTo("false");
    }

    // ---- Demo migration ----

    /** Writes the production-shaped legacy file (three demo accounts,
     *  5-field, user 1). */
    private void writeLegacyDemoFile() {
        String content = "1|1|Maybank|**** 1542|Savings Account\n"
                + "2|1|CIMB|**** 8830|Current Account\n"
                + "3|1|GXBank|**** 7201|Main Account\n";
        writeFile(content);
    }

    @Test
    void migrationInitialisesExactlyTheThreeDemoAccounts() {
        writeLegacyDemoFile();

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(store.findById(1L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("12450.80"));
        assertThat(store.findById(2L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("6320.42"));
        assertThat(store.findById(3L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("2185.36"));
        assertThat(store.findById(1L).isConnected()).isTrue();
        assertThat(store.findById(2L).isConnected()).isTrue();
        assertThat(store.findById(3L).isConnected()).isTrue();
        // Total.
        BigDecimal total = store.findById(1L).getAvailableBalance()
                .add(store.findById(2L).getAvailableBalance())
                .add(store.findById(3L).getAvailableBalance());
        assertThat(total).isEqualByComparingTo(new BigDecimal("20956.58"));
        // No duplicates created.
        assertThat(store.count()).isEqualTo(3);
    }

    @Test
    void migrationIsIdempotentAcrossRestarts() {
        writeLegacyDemoFile();

        BankAccountFileStore first = new BankAccountFileStore(tempDir.toString(), users);
        // Simulate the user modifying a balance after migration.
        first.save(first.findById(2L).withAvailableBalance(new BigDecimal("9999.99")));

        // Restart: second store over the same files.
        BankAccountFileStore second = new BankAccountFileStore(tempDir.toString(), users);
        // User-modified balance survives; others untouched.
        assertThat(second.findById(2L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("9999.99"));
        assertThat(second.findById(1L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("12450.80"));
        assertThat(second.findById(3L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("2185.36"));
        // And a third restart after that still changes nothing.
        BankAccountFileStore third = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(third.findById(2L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("9999.99"));
    }

    @Test
    void migrationDoesNotTouchOtherUsers() {
        // Same bank names and ids but user 2: must NOT receive balances.
        String content = "1|" + user2.getId() + "|Maybank|**** 1542|Savings Account\n"
                + "2|" + user2.getId() + "|CIMB|**** 8830|Current Account\n"
                + "3|" + user2.getId() + "|GXBank|**** 7201|Main Account\n";
        writeFile(content);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        for (long id = 1; id <= 3; id++) {
            assertThat(store.findById(id).getAvailableBalance()).isNull();
            assertThat(store.findById(id).isConnected()).isFalse();
        }
    }

    @Test
    void migrationDoesNotTouchUnknownBanks() {
        // User 1, but banks not among the three demo accounts; also a
        // same-name account with the wrong id (bank name alone must not
        // match).
        String content = "1|1|Public Bank|**** 5000|Savings\n"
                + "4|1|RHB|**** 6000|Savings\n"
                + "5|1|Maybank|**** 7000|Savings\n"
                + "6|1|Hong Leong Bank|**** 8000|Current\n";
        writeFile(content);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        for (long id = 1; id <= 6; id++) {
            if (store.findById(id) == null) {
                continue;
            }
            assertThat(store.findById(id).getAvailableBalance()).isNull();
            assertThat(store.findById(id).isConnected()).isFalse();
        }
    }

    @Test
    void newAccountsDoNotReceiveDemoBalances() {
        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount newAccount = store.save(
                new BankAccount(user1, "Public Bank", "**** 1234", "Savings"));
        assertThat(newAccount.getAvailableBalance()).isNull();
        assertThat(newAccount.isConnected()).isFalse();

        BankAccount anotherMaybank = store.save(
                new BankAccount(user1, "Maybank", "**** 5678", "Savings"));
        assertThat(anotherMaybank.getAvailableBalance()).isNull();
    }

    @Test
    void interruptedMigrationResumesSafely() {
        // Simulate an interrupted migration: only account 1 was written
        // before the interruption (7-field), accounts 2 and 3 remain
        // legacy 5-field with null balances.
        String content = "1|1|Maybank|**** 1542|Savings Account|12450.80|true\n"
                + "2|1|CIMB|**** 8830|Current Account\n"
                + "3|1|GXBank|**** 7201|Main Account\n";
        writeFile(content);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        // Account 1 kept its already-migrated value; the other two were
        // completed by the resumed migration.
        assertThat(store.findById(1L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("12450.80"));
        assertThat(store.findById(2L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("6320.42"));
        assertThat(store.findById(3L).getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("2185.36"));
        assertThat(store.count()).isEqualTo(3);
    }

    @Test
    void migrationPreservesExplicitlyDisconnectedAccount() {
        // A 7-field demo account the user configured post-upgrade with
        // balance unset and connected explicitly false: the migration
        // fills the null balance but does not flip the written
        // connection status.
        String content = "1|1|Maybank|**** 1542|Savings Account||false\n";
        writeFile(content);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount loaded = store.findById(1L);
        assertThat(loaded.getAvailableBalance())
                .isEqualByComparingTo(new BigDecimal("12450.80"));
        assertThat(loaded.isConnected()).isFalse();
    }

    @Test
    void arbitraryBankNamesSupported() {
        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        String[] banks = {"Maybank", "CIMB", "GXBank", "Public Bank", "RHB",
                "Hong Leong Bank", "AmBank", "Bank Islam"};
        for (int i = 0; i < banks.length; i++) {
            store.save(new BankAccount(user1, banks[i], "**** " + i, "Savings",
                    new BigDecimal("100"), false));
        }
        assertThat(store.count()).isEqualTo(banks.length);
        BankAccountFileStore reloaded = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(reloaded.count()).isEqualTo(banks.length);
        for (int i = 0; i < banks.length; i++) {
            assertThat(reloaded.findById((long) (i + 1)).getBankName()).isEqualTo(banks[i]);
        }

        // Multiple accounts from the same bank.
        store.save(new BankAccount(user1, "Maybank", "**** A", "Savings"));
        store.save(new BankAccount(user1, "Maybank", "**** B", "Current"));
        assertThat(store.count()).isEqualTo(banks.length + 2);
    }

    private void writeFile(String content) {
        try {
            Files.writeString(tempDir.resolve("bank-accounts.txt"), content);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
