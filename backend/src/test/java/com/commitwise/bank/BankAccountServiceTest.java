package com.commitwise.bank;

import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.CommitmentNotFoundException;
import com.commitwise.exception.CommitmentStateException;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Account lifecycle: connect validation, plaintext-number safety,
 * duplicate detection (exact, normalization, legacy conservative),
 * disconnect/reconnect, guarded remove, ownership, and persistence
 * round trips. All stores use isolated temp directories; the production
 * data dir is never touched.
 */
class BankAccountServiceTest {

    @TempDir
    Path tempDir;

    private AppUserFileStore users;
    private AppUser user;
    private AppUser stranger;
    private BankAccountFileStore accounts;
    private TransactionFileStore transactions;
    private CommitmentDetectionFileStore detections;
    private SalaryDetectionFileStore salaryDetections;
    private AccountFingerprintKey key;
    private BankAccountService service;

    @BeforeEach
    void setUp() {
        users = new AppUserFileStore(tempDir.toString());
        user = users.save(new AppUser("owner@example.com", "Aisyah Rahman"));
        stranger = users.save(new AppUser("stranger@example.com", "Someone Else"));
        accounts = new BankAccountFileStore(tempDir.toString(), users);
        transactions = new TransactionFileStore(tempDir.toString(), accounts);
        detections = new CommitmentDetectionFileStore(tempDir.toString(), accounts);
        salaryDetections = new SalaryDetectionFileStore(tempDir.toString(), accounts);
        key = new AccountFingerprintKey(tempDir.toString());
        service = new BankAccountService(users, accounts, transactions,
                detections, salaryDetections, key);
    }

    // --- Connect validation ---

    @Test
    void connectPersistsMaskedNumberAndFingerprintOnly() {
        BankAccount created = service.connect(user.getId(), "RHB",
                "Aisyah Rahman", "1234567890", "Savings Account", new BigDecimal("500"));

        assertThat(created.getId()).isNotNull();
        assertThat(created.getMaskedAccountNumber()).isEqualTo("**** 7890");
        assertThat(created.getAccountFingerprint()).isNotBlank();
        assertThat(created.getAccountFingerprint()).startsWith(key.keyId() + ":");
        assertThat(created.isConnected()).isTrue();
        assertThat(created.getAvailableBalance()).isEqualByComparingTo("500");

        // The plaintext number never reaches disk: assert against the raw
        // persisted bytes.
        String persisted = readDataFile("bank-accounts.txt");
        assertThat(persisted).doesNotContain("1234567890");
        assertThat(persisted).contains("**** 7890");
    }

    @Test
    void connectNormalizesSeparatorsAndCase() {
        BankAccount withHyphens = service.connect(user.getId(), "Maybank",
                "Aisyah Rahman", "12 3456-7890", "Current Account", BigDecimal.TEN);
        // Same canonical number under different formatting is a duplicate.
        assertThatThrownBy(() -> service.connect(user.getId(), "maybank",
                "Aisyah Rahman", "1234 567890", "Savings Account", BigDecimal.TEN))
                .isInstanceOf(DuplicateBankAccountException.class)
                .hasMessageContaining("Exact match");
        assertThat(withHyphens.getMaskedAccountNumber()).isEqualTo("**** 7890");
    }

    @Test
    void connectRejectsEachInvalidField() {
        assertThatThrownBy(() -> service.connect(user.getId(), " ",
                "Aisyah", "1234567890", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("bankName");
        assertThatThrownBy(() -> service.connect(user.getId(), "RHB",
                " ", "1234567890", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("accountHolderName");
        assertThatThrownBy(() -> service.connect(user.getId(), "RHB",
                "Aisyah", "1234", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("6-20");
        assertThatThrownBy(() -> service.connect(user.getId(), "RHB",
                "Aisyah", "12345678_90", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("letters, digits");
        assertThatThrownBy(() -> service.connect(user.getId(), "RHB",
                "Aisyah", "1234567890", "Main Account", BigDecimal.ONE))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("accountType");
        assertThatThrownBy(() -> service.connect(user.getId(), "RHB",
                "Aisyah", "1234567890", "Savings Account", null))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("openingBalance");
        assertThatThrownBy(() -> service.connect(user.getId(), "RHB",
                "Aisyah", "1234567890", "Savings Account", new BigDecimal("-1")))
                .isInstanceOf(InvalidBankAccountException.class)
                .hasMessageContaining("negative");
    }

    @Test
    void alphanumericNumbersWithLettersAreDistinct() {
        // Canonical normalization preserves letters, so two numbers that
        // would collapse under a digits-only rule remain distinct.
        service.connect(user.getId(), "RHB", "Aisyah", "AB123456789",
                "Savings Account", BigDecimal.ONE);
        BankAccount second = service.connect(user.getId(), "RHB", "Aisyah",
                "123456789", "Savings Account", BigDecimal.ONE);
        assertThat(second.getId()).isNotNull();
    }

    // --- lastFourOf: the conservative-detection tail extraction ---

    @Test
    void lastFourOfNumericAccountNumber() {
        assertThat(BankAccount.lastFourOf("**** 7890")).isEqualTo("7890");
        assertThat(BankAccount.lastFourOf("1234567890")).isEqualTo("7890");
    }

    @Test
    void lastFourOfAlphanumericEndingInDigits() {
        assertThat(BankAccount.lastFourOf("**** 3789")).isEqualTo("3789");
        assertThat(BankAccount.lastFourOf("AB123456789")).isEqualTo("6789");
    }

    @Test
    void lastFourOfAlphanumericEndingInLetters() {
        // The digits-only extraction previously returned "" here, breaking
        // the conservative fallback after key rotation.
        assertThat(BankAccount.lastFourOf("**** ABCD")).isEqualTo("ABCD");
        assertThat(BankAccount.lastFourOf("123456ABCD")).isEqualTo("ABCD");
        assertThat(BankAccount.lastFourOf("**** WXYZ")).isEqualTo("WXYZ");
    }

    @Test
    void lastFourOfNormalizesCaseAndSeparators() {
        // Case and separators collapse before extraction: the same
        // canonical number yields the same tail.
        assertThat(BankAccount.lastFourOf("**** abcd")).isEqualTo("ABCD");
        assertThat(BankAccount.lastFourOf("ab12-34 cd")).isEqualTo("34CD");
        assertThat(BankAccount.lastFourOf("AB12 34 CD")).isEqualTo("34CD");
        // Too short: no tail.
        assertThat(BankAccount.lastFourOf("**** 12")).isEmpty();
        assertThat(BankAccount.lastFourOf("")).isEmpty();
        assertThat(BankAccount.lastFourOf(null)).isEmpty();
    }

    @Test
    void legacyMaskedNumericValuesKeepTheirTail() {
        // The three production demo masks.
        assertThat(BankAccount.lastFourOf("**** 1542")).isEqualTo("1542");
        assertThat(BankAccount.lastFourOf("**** 8830")).isEqualTo("8830");
        assertThat(BankAccount.lastFourOf("**** 7201")).isEqualTo("7201");
    }

    @Test
    void keyRotationFallbackWorksWithAlphanumericNumbers() {
        // Create an alphanumeric account under the active key.
        service.connect(user.getId(), "RHB", "Aisyah", "MY123456ABCD",
                "Savings Account", BigDecimal.ONE);

        // Rotate the key: a fresh key (different id) in a separate
        // location. The stored fingerprint becomes untrusted, so the
        // conservative layer must fire — and it must see ABCD, not "".
        java.nio.file.Path otherKeyDir = tempDir.resolve("rotated-alnum-key");
        AccountFingerprintKey rotatedKey = new AccountFingerprintKey(otherKeyDir.toString());
        BankAccountService rotatedService = new BankAccountService(users, accounts,
                transactions, detections, salaryDetections, rotatedKey);
        assertThatThrownBy(() -> rotatedService.connect(user.getId(), "rhb",
                "Aisyah", "MY123456ABCD", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(DuplicateBankAccountException.class)
                .hasMessageContaining("legacy or rotated");
        // A different tail under the rotated key is NOT blocked (proves
        // the fallback matches on the alphanumeric tail, not blank==blank).
        BankAccount other = rotatedService.connect(user.getId(), "RHB", "Aisyah",
                "MY123456WXYZ", "Savings Account", BigDecimal.ONE);
        assertThat(other.getId()).isNotNull();
    }

    @Test
    void sameNumberDifferentUsersIsNotADuplicate() {
        service.connect(user.getId(), "RHB", "Aisyah", "1234567890",
                "Savings Account", BigDecimal.ONE);
        BankAccount other = service.connect(stranger.getId(), "RHB",
                "Someone", "1234567890", "Savings Account", BigDecimal.ONE);
        assertThat(other.getId()).isNotNull();
    }

    // --- Duplicate detection: legacy and key-rotation fallback ---

    @Test
    void legacyPreMaskedRecordBlocksSameBankAndLastFour() {
        // A legacy record: masked number, no fingerprint.
        accounts.save(new BankAccount(user, "Maybank", "**** 1542", "Savings Account",
                new BigDecimal("100"), true));
        assertThatThrownBy(() -> service.connect(user.getId(), "Maybank",
                "Aisyah", "1111111542", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(DuplicateBankAccountException.class)
                .hasMessageContaining("last four");
    }

    @Test
    void legacyRecordDifferentBankDoesNotBlock() {
        accounts.save(new BankAccount(user, "Maybank", "**** 1542", "Savings Account",
                new BigDecimal("100"), true));
        BankAccount created = service.connect(user.getId(), "CIMB", "Aisyah",
                "999991542", "Savings Account", BigDecimal.ONE);
        assertThat(created.getId()).isNotNull();
    }

    @Test
    void keyRotationFallsBackToConservativeMatching() {
        // Account created under the active key.
        service.connect(user.getId(), "RHB", "Aisyah", "1234567890",
                "Savings Account", BigDecimal.ONE);

        // Simulate key loss: a fresh key (different id) in a fresh key
        // file location. Old fingerprints no longer match the active id,
        // so the exact layer is skipped and the conservative layer fires
        // on bank + last four.
        java.nio.file.Path otherKeyDir = tempDir.resolve("other-key");
        AccountFingerprintKey rotatedKey = new AccountFingerprintKey(otherKeyDir.toString());
        BankAccountService rotatedService = new BankAccountService(users, accounts,
                transactions, detections, salaryDetections, rotatedKey);
        assertThatThrownBy(() -> rotatedService.connect(user.getId(), "rhb",
                "Aisyah", "1234567890", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(DuplicateBankAccountException.class)
                .hasMessageContaining("legacy or rotated");
    }

    @Test
    void hmacStableAcrossRestartWithSameKey() {
        service.connect(user.getId(), "RHB", "Aisyah", "1234567890",
                "Savings Account", BigDecimal.ONE);

        // Rebuild everything from disk with the SAME key file: the
        // fingerprint must be identical (and a connect of the same number
        // must be an exact duplicate again).
        AccountFingerprintKey reloadedKey = new AccountFingerprintKey(tempDir.toString());
        BankAccountFileStore reloadedAccounts = new BankAccountFileStore(tempDir.toString(), users);
        BankAccountService reloadedService = new BankAccountService(users, reloadedAccounts,
                transactions, detections, salaryDetections, reloadedKey);
        assertThatThrownBy(() -> reloadedService.connect(user.getId(), "RHB",
                "Aisyah", "1234567890", "Savings Account", BigDecimal.ONE))
                .isInstanceOf(DuplicateBankAccountException.class)
                .hasMessageContaining("Exact match");
    }

    // --- Disconnect / reconnect / remove ---

    @Test
    void disconnectRetainsRecordAndPersistedState() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", new BigDecimal("500"));

        BankAccount disconnected = service.disconnect(user.getId(), created.getId());
        assertThat(disconnected.isConnected()).isFalse();
        // Record retained in the store and on disk.
        assertThat(accounts.count()).isEqualTo(1);

        // Reload: disconnected state survives a restart.
        BankAccountFileStore reloaded = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(reloaded.findById(created.getId()).isConnected()).isFalse();

        // Idempotency conflict on a second disconnect.
        assertThatThrownBy(() -> service.disconnect(user.getId(), created.getId()))
                .isInstanceOf(CommitmentStateException.class)
                .hasMessageContaining("already disconnected");

        // Reconnect restores the same record (same id, same fingerprint).
        BankAccount reconnected = service.reconnect(user.getId(), created.getId());
        assertThat(reconnected.getId()).isEqualTo(created.getId());
        assertThat(reconnected.isConnected()).isTrue();
        assertThatThrownBy(() -> service.reconnect(user.getId(), created.getId()))
                .isInstanceOf(CommitmentStateException.class)
                .hasMessageContaining("already connected");
    }

    @Test
    void removeSucceedsWithNoReferences() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        service.remove(user.getId(), created.getId());
        assertThat(accounts.findById(created.getId())).isNull();

        // And persisted: a reload sees it gone, ids are not reused.
        BankAccountFileStore reloaded = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(reloaded.findById(created.getId())).isNull();
        BankAccount next = service.connect(user.getId(), "RHB", "Aisyah",
                "9876543210", "Savings Account", BigDecimal.ONE);
        assertThat(next.getId()).isNotEqualTo(created.getId());
    }

    @Test
    void removeBlockedByTransactions() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        transactions.save(new Transaction(accounts.findById(created.getId()),
                "Merchant", "Food", new BigDecimal("10"), Transaction.Type.EXPENSE,
                LocalDate.now()));
        assertThatThrownBy(() -> service.remove(user.getId(), created.getId()))
                .isInstanceOf(AccountInUseException.class)
                .hasMessageContaining("1 transaction");
    }

    @Test
    void removeBlockedBySalaryDetections() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        salaryDetections.save(new com.commitwise.salary.SalaryDetection(
                accounts.findById(created.getId()), "Acme Corp", new BigDecimal("4000"),
                com.commitwise.salary.SalaryDetection.PayFrequency.MONTHLY,
                LocalDate.now(), LocalDate.now().plusMonths(1), "", 100,
                new long[0], 0, "",
                com.commitwise.salary.SalaryDetection.Status.PENDING_CONFIRMATION,
                com.commitwise.salary.SalaryDetection.IncomeType.SALARY));
        assertThatThrownBy(() -> service.remove(user.getId(), created.getId()))
                .isInstanceOf(AccountInUseException.class)
                .hasMessageContaining("salary detection");
    }

    @Test
    void removeBlockedByCommitmentDetections() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        detections.save(new com.commitwise.detection.CommitmentDetection(
                accounts.findById(created.getId()), "Netflix",
                com.commitwise.detection.CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("55"), com.commitwise.commitment.Frequency.MONTHLY,
                LocalDate.now(), LocalDate.now().plusMonths(1), "", 100,
                new long[0], 0,
                com.commitwise.detection.CommitmentDetection.Status.PENDING_CONFIRMATION));
        assertThatThrownBy(() -> service.remove(user.getId(), created.getId()))
                .isInstanceOf(AccountInUseException.class)
                .hasMessageContaining("commitment detection");
    }

    // --- Ownership ---

    @Test
    void strangerCannotDisconnectOrRemoveOthersAccounts() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        assertThatThrownBy(() -> service.disconnect(stranger.getId(), created.getId()))
                .isInstanceOf(CommitmentNotFoundException.class);
        assertThatThrownBy(() -> service.remove(stranger.getId(), created.getId()))
                .isInstanceOf(CommitmentNotFoundException.class);
        // The owner's account is untouched.
        assertThat(accounts.findById(created.getId()).isConnected()).isTrue();
    }

    @Test
    void unknownAccountIdsAreNotFound() {
        assertThatThrownBy(() -> service.disconnect(user.getId(), 999L))
                .isInstanceOf(CommitmentNotFoundException.class);
        assertThatThrownBy(() -> service.remove(user.getId(), 999L))
                .isInstanceOf(CommitmentNotFoundException.class);
    }

    // --- Legacy persistence compatibility ---

    @Test
    void nineFieldRoundTripPreservesAllFields() {
        service.connect(user.getId(), "RHB", "Aisyah Rahman", "1234567890",
                "Savings Account", new BigDecimal("1234.56"));

        BankAccountFileStore reloaded = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount loaded = reloaded.findById(1L);
        assertThat(loaded.getAccountHolderName()).isEqualTo("Aisyah Rahman");
        assertThat(loaded.getAccountType()).isEqualTo("Savings Account");
        assertThat(loaded.getMaskedAccountNumber()).isEqualTo("**** 7890");
        assertThat(loaded.getAvailableBalance()).isEqualByComparingTo("1234.56");
        assertThat(loaded.isConnected()).isTrue();
        assertThat(loaded.getAccountFingerprint()).isNotBlank();
        // 9 fields on disk.
        assertThat(readDataFile("bank-accounts.txt").lines().findFirst().orElse("")
                .split("\\|")).hasSize(9);
    }

    @Test
    void legacySevenFieldLineLoadsHolderDefaulted() {
        String line = "1|" + user.getId() + "|Maybank|**** 1542|Savings Account|100.00|true";
        writeFile("bank-accounts.txt", line);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount loaded = store.findById(1L);
        assertThat(loaded.getMaskedAccountNumber()).isEqualTo("**** 1542");
        assertThat(loaded.getAccountHolderName()).isEqualTo(user.getDisplayName());
        assertThat(loaded.getAccountFingerprint()).isEmpty();
        assertThat(loaded.getAvailableBalance()).isEqualByComparingTo("100.00");
        assertThat(loaded.isConnected()).isTrue();
    }

    @Test
    void legacyFiveFieldLineLoadsAsBefore() {
        // A NON-demo bank (user 2) so the guarded demo migration never
        // fills a balance: legacy rows must load with null balance.
        AppUser stranger = users.save(new AppUser("stranger@example.com", "Someone Else"));
        String line = "2|" + stranger.getId() + "|RHB|**** 8830|Current Account";
        writeFile("bank-accounts.txt", line);

        BankAccountFileStore store = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount loaded = store.findById(2L);
        assertThat(loaded.getAvailableBalance()).isNull();
        assertThat(loaded.isConnected()).isFalse();
        assertThat(loaded.getAccountHolderName()).isEqualTo(stranger.getDisplayName());
    }

    // --- Key file safety ---

    @Test
    void corruptTooShortExistingKeyFileAbortsStartup() throws Exception {
        java.nio.file.Path keyDir = tempDir.resolve("bad-key");
        java.nio.file.Files.createDirectories(keyDir);
        java.nio.file.Files.write(keyDir.resolve("account-key.bin"), new byte[8]);
        String illegal = catchIllegalState(() -> new AccountFingerprintKey(keyDir.toString()));
        assertThat(illegal).contains("refusing to overwrite");
    }

    @Test
    void invalidEnvironmentOverrideAbortsStartup() {
        // Invalid Base64: must fail clearly, never generate a replacement key.
        String invalidBase64 = catchIllegalState(() -> AccountFingerprintKey.decodeOverride("not-base64!!"));
        assertThat(invalidBase64).contains("refusing to start");
        // Valid Base64 but too short: also refuses.
        String tooShort = catchIllegalState(() ->
                AccountFingerprintKey.decodeOverride(java.util.Base64.getEncoder().encodeToString(new byte[16])));
        assertThat(tooShort).contains("refusing to start");
    }

    @Test
    void keyFileIsCreatedOnceAndReused() {
        // First construction generates; second loads. Same key id.
        AccountFingerprintKey first = new AccountFingerprintKey(tempDir.toString());
        AccountFingerprintKey second = new AccountFingerprintKey(tempDir.toString());
        assertThat(first.keyId()).isEqualTo(second.keyId());
        assertThat(first.fingerprint(1L, "ABC123"))
                .isEqualTo(second.fingerprint(1L, "ABC123"));
    }

    private String catchIllegalState(Runnable runnable) {
        try {
            runnable.run();
            return "";
        } catch (IllegalStateException e) {
            return e.getMessage();
        }
    }

    private String readDataFile(String name) {
        try {
            return java.nio.file.Files.readString(tempDir.resolve(name));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void writeFile(String name, String content) {
        try {
            java.nio.file.Files.writeString(tempDir.resolve(name), content);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
