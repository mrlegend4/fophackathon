package com.commitwise.bank;

import com.commitwise.exception.CommitmentNotFoundException;
import com.commitwise.exception.CommitmentStateException;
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
 * disconnect/reconnect, archival remove (historical records preserved,
 * new Connect possible), ownership, and persistence round trips. All
 * stores use isolated temp directories; the production data dir is
 * never touched.
 */
class BankAccountServiceTest {

    @TempDir
    Path tempDir;

    private AppUserFileStore users;
    private AppUser user;
    private AppUser stranger;
    private BankAccountFileStore accounts;
    private com.commitwise.transaction.TransactionFileStore transactions;
    private AccountFingerprintKey key;
    private BankAccountService service;

    @BeforeEach
    void setUp() {
        users = new AppUserFileStore(tempDir.toString());
        user = users.save(new AppUser("owner@example.com", "Aisyah Rahman"));
        stranger = users.save(new AppUser("stranger@example.com", "Someone Else"));
        accounts = new BankAccountFileStore(tempDir.toString(), users);
        transactions = new com.commitwise.transaction.TransactionFileStore(tempDir.toString(), accounts);
        key = new AccountFingerprintKey(tempDir.toString());
        service = new BankAccountService(users, accounts, key);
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

    // --- Non-bank financial providers (e-wallet, payment network) ---

    @Test
    void connectAcceptsEwalletAndPaymentNetworkProviders() {
        BankAccount tng = service.connect(user.getId(), "Touch 'n Go eWallet",
                "Aisyah Rahman", "9876543210", "eWallet Account", new BigDecimal("250"));
        assertThat(tng.getBankName()).isEqualTo("Touch 'n Go eWallet");
        assertThat(tng.getAccountType()).isEqualTo("eWallet Account");
        assertThat(tng.getMaskedAccountNumber()).isEqualTo("**** 3210");

        BankAccount duitnow = service.connect(user.getId(), "DuitNow",
                "Aisyah Rahman", "5432109876", "DuitNow Account", new BigDecimal("120"));
        assertThat(duitnow.getBankName()).isEqualTo("DuitNow");
        assertThat(duitnow.getAccountType()).isEqualTo("DuitNow Account");
    }

    @Test
    void multipleAccountsPerNonBankProviderAreSupported() {
        service.connect(user.getId(), "Touch 'n Go eWallet",
                "Aisyah Rahman", "9876543210", "eWallet Account", BigDecimal.TEN);
        BankAccount second = service.connect(user.getId(), "Touch 'n Go eWallet",
                "Aisyah Rahman", "9876543211", "eWallet Account", BigDecimal.TEN);
        // Distinct account numbers connect fine from the same provider.
        assertThat(second.getId()).isNotNull();
        assertThat(service.list(user.getId())).hasSize(2);
    }

    @Test
    void nonBankProviderLifecyclePersistsThroughFileStore() {
        BankAccount tng = service.connect(user.getId(), "Touch 'n Go eWallet",
                "Aisyah Rahman", "9876543210", "eWallet Account", BigDecimal.TEN);
        service.disconnect(user.getId(), tng.getId());
        BankAccount reconnected = service.reconnect(user.getId(), tng.getId());
        assertThat(reconnected.isConnected()).isTrue();
        // A fresh store over the same directory reloads the provider
        // account unchanged — persistence survives restart.
        BankAccountFileStore reloaded = new BankAccountFileStore(tempDir.toString(), users);
        BankAccount[] loaded = reloaded.findByUserId(user.getId());
        assertThat(loaded).hasSize(1);
        assertThat(loaded[0].getBankName()).isEqualTo("Touch 'n Go eWallet");
        assertThat(loaded[0].getAccountType()).isEqualTo("eWallet Account");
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
        BankAccountService rotatedService = new BankAccountService(users, accounts, rotatedKey);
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
        BankAccountService rotatedService = new BankAccountService(users, accounts, rotatedKey);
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
                reloadedKey);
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

    // --- Remove = archive (new semantics) ---

    @Test
    void removeSucceedsWithNoReferences() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        service.remove(user.getId(), created.getId());

        // Invisible to the user list but the record persists (archived).
        assertThat(service.list(user.getId())).isEmpty();
        assertThat(accounts.findById(created.getId())).isNotNull();
        assertThat(accounts.findById(created.getId()).isArchived()).isTrue();

        // Reloaded from disk: still archived, still resolvable by id
        // (historical references), still excluded from the list.
        BankAccountFileStore reloaded = new BankAccountFileStore(tempDir.toString(), users);
        assertThat(reloaded.findById(created.getId()).isArchived()).isTrue();
        assertThat(reloaded.findByUserId(user.getId())).isEmpty();
    }

    @Test
    void removeWithHistoricalTransactionsSucceedsAndPreservesReferences() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        com.commitwise.transaction.Transaction tx = transactions.save(
                new com.commitwise.transaction.Transaction(
                        accounts.findById(created.getId()),
                        "Merchant", "Food", new BigDecimal("10"),
                        com.commitwise.transaction.Transaction.Type.EXPENSE,
                        LocalDate.now()));
        long txId = tx.getId();
        long accountId = created.getId();

        service.remove(user.getId(), accountId);

        // 1. Removal succeeds even with historical transactions.
        // 2. The account disappears from the normal list.
        assertThat(service.list(user.getId())).isEmpty();
        // 3. Historical transactions still reference the original account
        //    id — nothing was deleted or rewritten. The archived account
        //    still resolves by id, so the transaction store keeps serving it.
        BankAccount archived = accounts.findById(accountId);
        com.commitwise.transaction.Transaction[] visible =
                transactions.findByAccountsOrderByDateDesc(
                        new BankAccount[] { archived }, 1);
        assertThat(visible).hasSize(1);
        assertThat(visible[0].getId()).isEqualTo(txId);
        assertThat(visible[0].getBankAccount().getId()).isEqualTo(accountId);
        // Reload from disk: same story after a restart.
        BankAccountFileStore reloadedAccounts = new BankAccountFileStore(tempDir.toString(), users);
        com.commitwise.transaction.TransactionFileStore reloadedTx =
                new com.commitwise.transaction.TransactionFileStore(tempDir.toString(), reloadedAccounts);
        assertThat(reloadedTx.count()).isEqualTo(1);
        com.commitwise.transaction.Transaction[] afterRestart =
                reloadedTx.findByAccountsOrderByDateDesc(
                        new BankAccount[] { reloadedAccounts.findById(accountId) }, 1);
        assertThat(afterRestart).hasSize(1);
        assertThat(afterRestart[0].getBankAccount().getId()).isEqualTo(accountId);
    }

    @Test
    void archivedAccountsCannotBeReconnected() {
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        service.remove(user.getId(), created.getId());

        // Disconnect and reconnect both reject the archived record (404).
        assertThatThrownBy(() -> service.reconnect(user.getId(), created.getId()))
                .isInstanceOf(CommitmentNotFoundException.class);
        assertThatThrownBy(() -> service.disconnect(user.getId(), created.getId()))
                .isInstanceOf(CommitmentNotFoundException.class);
        // Double-remove also behaves like not-found.
        assertThatThrownBy(() -> service.remove(user.getId(), created.getId()))
                .isInstanceOf(CommitmentNotFoundException.class);
    }

    @Test
    void removedAccountCanBeReconnectedThroughNewConnectWithNewId() {
        BankAccount original = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", new BigDecimal("100"));
        long originalId = original.getId();
        service.remove(user.getId(), originalId);

        // The archived record must NOT block the same account number.
        BankAccount fresh = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", new BigDecimal("250"));

        // New record, new id, no inherited balance or history.
        assertThat(fresh.getId()).isNotEqualTo(originalId);
        assertThat(fresh.getAvailableBalance()).isEqualByComparingTo("250");
        assertThat(fresh.isConnected()).isTrue();
        assertThat(service.list(user.getId())).hasSize(1);
        assertThat(service.list(user.getId())[0].getId()).isEqualTo(fresh.getId());
        // The archived original still exists for historical references.
        assertThat(accounts.findById(originalId).isArchived()).isTrue();
    }

    @Test
    void activeDuplicateDetectionStillWorks() {
        // Active duplicate detection unchanged: an exact match between
        // the submitted number and an ACTIVE account's fingerprint is
        // still rejected.
        service.connect(user.getId(), "RHB", "Aisyah", "1234567890",
                "Savings Account", BigDecimal.ONE);
        assertThatThrownBy(() -> service.connect(user.getId(), "rhb", "Aisyah",
                "123 4567 890", "Current Account", BigDecimal.TEN))
                .isInstanceOf(DuplicateBankAccountException.class)
                .hasMessageContaining("Exact match");
    }

    @Test
    void removeDisconnectsFromEngineButHistoricalRemain() {
        // Archived accounts are excluded from the user's list — the same
        // array SafeToSpendService reads (findByUserId) — so the engine
        // no longer sees the account at all.
        BankAccount created = service.connect(user.getId(), "RHB", "Aisyah",
                "1234567890", "Savings Account", BigDecimal.ONE);
        service.remove(user.getId(), created.getId());
        BankAccount[] visible = accounts.findByUserId(user.getId());
        assertThat(visible).isEmpty(); // not in counts or balances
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
        // 10 fields on disk (the current format, archived defaults false).
        assertThat(readDataFile("bank-accounts.txt").lines().findFirst().orElse("")
                .split("\\|", -1)).hasSize(10);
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
