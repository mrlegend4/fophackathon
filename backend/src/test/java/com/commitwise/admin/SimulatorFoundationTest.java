package com.commitwise.admin;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.bank.BankAccountService;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.commitment.CommitmentService;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.AdminNotAuthorizedException;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.salary.SalaryDetectionService;
import com.commitwise.settings.UserSettings;
import com.commitwise.settings.UserSettingsFileStore;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.transaction.TransactionService;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit-level tests for the simulator foundation: idempotent user
 * resolution (no duplicates, no id collisions, user 1 untouched), the
 * shared lock, transaction balance orchestration with compensation, and
 * user-scoped reset preservation. All data lives in an isolated temp
 * directory; production data is never touched.
 */
class SimulatorFoundationTest {

    @TempDir
    Path tempDir;

    private AppUserFileStore users;
    private BankAccountFileStore bankAccounts;
    private BankAccountService bankAccountService;
    private TransactionFileStore transactions;
    private TransactionService transactionService;
    private SimulatorUserService simulatorUser;
    private SimulatorLock simulatorLock;
    private SimulatorResetService resetService;
    private CommitmentFileStore commitments;
    private CommitmentDetectionFileStore commitmentDetections;
    private SalaryDetectionFileStore salaryDetections;
    private UserSettingsFileStore settings;

    private AppUser demoUser;

    @BeforeEach
    void setUp() {
        users = new AppUserFileStore(tempDir.toString());
        demoUser = users.save(new AppUser("demo@example.com", "Demo User"));
        bankAccounts = new BankAccountFileStore(tempDir.toString(), users);
        bankAccountService = new BankAccountService(users, bankAccounts,
                new com.commitwise.bank.AccountFingerprintKey(tempDir.toString()));
        transactions = new TransactionFileStore(tempDir.toString(), bankAccounts);
        commitmentDetections = new CommitmentDetectionFileStore(tempDir.toString(), bankAccounts);
        commitments = new CommitmentFileStore(tempDir.toString(), users, commitmentDetections);
        salaryDetections = new SalaryDetectionFileStore(tempDir.toString(), bankAccounts);
        settings = new UserSettingsFileStore(tempDir.toString());
        simulatorLock = new SimulatorLock();
        simulatorUser = new SimulatorUserService(users);
        transactionService = new TransactionService(
                transactions, bankAccounts, simulatorUser, simulatorLock);
        // Reset needs the preset service for reset-and-rebuild; construct
        // both with the two-phase wiring the production context uses.
        SalaryDetectionService salaryServiceForReset = new SalaryDetectionService(
                bankAccounts, transactions, salaryDetections,
                new com.commitwise.salary.IncomeAnalysisService(), null,
                new tools.jackson.databind.ObjectMapper());
        CommitmentService commitmentServiceForReset =
                new CommitmentService(commitmentDetections, commitments);
        SimulatorInitMarker markerForReset = new SimulatorInitMarker(tempDir.toString());
        ScenarioPresetService presetServiceForReset = new ScenarioPresetService(
                simulatorUser, simulatorLock, null, bankAccountService,
                transactionService, salaryServiceForReset, salaryDetections,
                commitmentServiceForReset, commitmentDetections, settings,
                java.time.Clock.systemDefaultZone());
        resetService = new SimulatorResetService(
                simulatorUser, simulatorLock, salaryDetections, commitmentDetections,
                commitments, transactions, bankAccounts, settings,
                presetServiceForReset, markerForReset);
    }

    // ---- Simulator user resolution ----

    @Test
    void repeatedResolutionReturnsSameId() {
        Long first = simulatorUser.requireSimulatorUserId();
        Long second = simulatorUser.requireSimulatorUserId();
        assertThat(first).isEqualTo(second);
    }

    @Test
    void noDuplicateSimulatorUsersCreated() {
        simulatorUser.requireSimulatorUserId();
        simulatorUser.requireSimulatorUserId();
        int count = 0;
        for (AppUser u : new AppUser[] {}) {
            count++; // never reached; placeholder for readability
        }
        // Count users with the simulator email via the store file.
        assertThat(users.count()).isEqualTo(2); // demo + exactly one simulator user
    }

    @Test
    void simulatorUserNeverCollidesWithExistingIds() {
        Long simId = simulatorUser.requireSimulatorUserId();
        assertThat(simId).isNotEqualTo(demoUser.getId());
        assertThat(users.findById(simId)).isNotNull();
    }

    @Test
    void demoUserRemainsUnchanged() {
        Long simId = simulatorUser.requireSimulatorUserId();
        AppUser demo = users.findById(demoUser.getId());
        assertThat(demo.getEmail()).isEqualTo("demo@example.com");
        assertThat(demo.getDisplayName()).isEqualTo("Demo User");
        assertThat(simId).isNotEqualTo(demoUser.getId());
    }

    // ---- Admin key guard ----

    @Test
    void adminKeyGuardFailsClosedWhenUnconfigured() throws Exception {
        // A data dir whose parent contains no .env and no env var (the
        // test JVM does not export one) -> the guard must fail closed.
        Path isolated = Files.createTempDirectory("cw-no-env");
        try {
            AdminKeyGuard guard = new AdminKeyGuard(isolated.toString());
            assertThat(guard.isConfigured()).isFalse();
            assertThatThrownBy(() -> guard.requireAdmin("anything"))
                    .isInstanceOf(com.commitwise.exception.AdminKeyNotConfiguredException.class);
        } finally {
            deleteDir(isolated);
        }
    }

    @Test
    void adminKeyGuardRejectsWrongAndMissingKeys() throws Exception {
        // A data dir with a .env in its parent directory carrying a key.
        Path parent = Files.createTempDirectory("cw-key-test");
        Path dataDir = Files.createDirectories(parent.resolve("data"));
        Files.writeString(parent.resolve(".env"), "COMMITWISE_ADMIN_KEY=test-secret-key");
        try {
            AdminKeyGuard guard = new AdminKeyGuard(dataDir.toString());
            // The process env var (if the developer machine sets one) takes
            // precedence; this test asserts the file-based path only when
            // the env var is absent.
            String envKey = System.getenv("COMMITWISE_ADMIN_KEY");
            String effectiveKey = envKey != null && !envKey.isBlank() ? envKey : "test-secret-key";
            assertThat(guard.isConfigured()).isTrue();
            assertThatThrownBy(() -> guard.requireAdmin(null))
                    .isInstanceOf(AdminNotAuthorizedException.class);
            assertThatThrownBy(() -> guard.requireAdmin("wrong"))
                    .isInstanceOf(AdminNotAuthorizedException.class);
            guard.requireAdmin(effectiveKey); // correct key passes
        } finally {
            deleteDir(parent);
        }
    }

    private static void deleteDir(Path dir) {
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder())
                    .forEach(p -> p.toFile().delete());
        } catch (java.io.IOException e) {
            // best-effort cleanup of temp dirs
        }
    }

    // ---- Transaction orchestration ----

    private BankAccount simAccount(String bank, String number, String balance) {
        Long simId = simulatorUser.requireSimulatorUserId();
        return bankAccountService.connect(simId, bank, "Sim Holder", number,
                "Savings Account", new BigDecimal(balance));
    }

    @Test
    void incomeUpdatesBalanceAndPersistsTransaction() {
        BankAccount account = simAccount("Maybank", "111111", "1000.00");
        var result = transactionService.createIncome(account.getId(),
                "Acme Payroll", "Income", new BigDecimal("500"), LocalDate.now());
        assertThat(result.transaction().getType()).isEqualTo(Transaction.Type.INCOME);
        assertThat(result.newBalance()).isEqualByComparingTo("1500.00");
        assertThat(bankAccounts.findById(account.getId()).getAvailableBalance())
                .isEqualByComparingTo("1500.00");
        assertThat(transactions.findByUserIdOrderByDateDesc(
                simulatorUser.requireSimulatorUserId())).hasSize(1);
    }

    @Test
    void expenseUpdatesBalanceAndPersistsTransaction() {
        BankAccount account = simAccount("CIMB", "222222", "1000.00");
        var result = transactionService.createExpense(account.getId(),
                "Netflix", "Subscriptions", new BigDecimal("55"), LocalDate.now());
        assertThat(result.newBalance()).isEqualByComparingTo("945.00");
        assertThat(bankAccounts.findById(account.getId()).getAvailableBalance())
                .isEqualByComparingTo("945.00");
    }

    @Test
    void insufficientBalanceRejectsBeforeAnyWrite() {
        BankAccount account = simAccount("Maybank", "333333", "100.00");
        assertThatThrownBy(() -> transactionService.createExpense(account.getId(),
                "Big Purchase", "Shopping", new BigDecimal("200"), LocalDate.now()))
                .isInstanceOf(com.commitwise.exception.InvalidTransactionException.class);
        // No write happened: balance unchanged, no transaction stored.
        assertThat(bankAccounts.findById(account.getId()).getAvailableBalance())
                .isEqualByComparingTo("100.00");
        assertThat(transactions.findByUserIdOrderByDateDesc(
                simulatorUser.requireSimulatorUserId())).isEmpty();
    }

    @Test
    void foreignAccountRejects() {
        // Demo user's account, not the simulator user's.
        BankAccount foreign = bankAccountService.connect(demoUser.getId(),
                "GXBank", "999999", "Current Account",
                "Savings Account", new BigDecimal("5000"));
        assertThatThrownBy(() -> transactionService.createIncome(foreign.getId(),
                "Hack", "Income", new BigDecimal("1"), LocalDate.now()))
                .isInstanceOf(com.commitwise.exception.InvalidTransactionException.class)
                .hasMessageContaining("does not belong to the simulator user");
    }

    @Test
    void disconnectedAccountRejects() {
        BankAccount account = simAccount("Maybank", "444444", "1000.00");
        bankAccountService.disconnect(simulatorUser.requireSimulatorUserId(), account.getId());
        assertThatThrownBy(() -> transactionService.createIncome(account.getId(),
                "Pay", "Income", new BigDecimal("1"), LocalDate.now()))
                .isInstanceOf(com.commitwise.exception.InvalidTransactionException.class)
                .hasMessageContaining("not connected");
    }

    @Test
    void zeroAndNegativeAmountsReject() {
        BankAccount account = simAccount("Maybank", "555555", "1000.00");
        assertThatThrownBy(() -> transactionService.createIncome(account.getId(),
                "X", "Income", BigDecimal.ZERO, LocalDate.now()))
                .isInstanceOf(com.commitwise.exception.InvalidTransactionException.class);
        assertThatThrownBy(() -> transactionService.createExpense(account.getId(),
                "X", "Income", new BigDecimal("-5"), LocalDate.now()))
                .isInstanceOf(com.commitwise.exception.InvalidTransactionException.class);
    }

    @Test
    void transferCreatesTwoTraceablePairedRecords() {
        BankAccount source = simAccount("Maybank", "666666", "1000.00");
        BankAccount destination = simAccount("CIMB", "777777", "500.00");
        var result = transactionService.createTransfer(source.getId(), destination.getId(),
                new BigDecimal("300"), LocalDate.now());
        assertThat(result.outgoing().getTransferRef())
                .isEqualTo(result.incoming().getTransferRef())
                .isNotBlank();
        assertThat(result.sourceBalance()).isEqualByComparingTo("700.00");
        assertThat(result.destinationBalance()).isEqualByComparingTo("800.00");
        assertThat(bankAccounts.findById(source.getId()).getAvailableBalance())
                .isEqualByComparingTo("700.00");
        assertThat(bankAccounts.findById(destination.getId()).getAvailableBalance())
                .isEqualByComparingTo("800.00");
        Transaction[] simTxs = transactions.findByUserIdOrderByDateDesc(
                simulatorUser.requireSimulatorUserId());
        assertThat(simTxs).hasSize(2);
        for (int i = 0; i < simTxs.length; i++) {
            assertThat(simTxs[i].getType()).isEqualTo(Transaction.Type.TRANSFER);
            assertThat(simTxs[i].getTransferRef()).isEqualTo(result.outgoing().getTransferRef());
        }
    }

    @Test
    void sameAccountTransferRejects() {
        BankAccount account = simAccount("Maybank", "888888", "1000.00");
        assertThatThrownBy(() -> transactionService.createTransfer(account.getId(),
                account.getId(), new BigDecimal("100"), LocalDate.now()))
                .isInstanceOf(com.commitwise.exception.InvalidTransactionException.class)
                .hasMessageContaining("must differ");
    }

    @Test
    void transferPersistsAndReloadsAfterRestart() {
        BankAccount source = simAccount("Maybank", "121212", "1000.00");
        BankAccount destination = simAccount("CIMB", "131313", "500.00");
        var result = transactionService.createTransfer(source.getId(), destination.getId(),
                new BigDecimal("300"), LocalDate.now());
        // Fresh stores over the same directory: the 8-field transfer legs
        // reload, the 7-field records stay compatible.
        TransactionFileStore reloaded = new TransactionFileStore(tempDir.toString(), bankAccounts);
        Transaction[] txs = reloaded.findByUserIdOrderByDateDesc(
                simulatorUser.requireSimulatorUserId());
        assertThat(txs).hasSize(2);
        assertThat(txs[0].getTransferRef()).isEqualTo(result.outgoing().getTransferRef());
        assertThat(txs[1].getTransferRef()).isEqualTo(result.outgoing().getTransferRef());
        // A non-transfer record still round-trips with null transferRef.
        transactionService.createIncome(source.getId(), "Salary", "Income",
                new BigDecimal("100"), LocalDate.now());
        TransactionFileStore reloaded2 = new TransactionFileStore(tempDir.toString(), bankAccounts);
        Transaction[] all = reloaded2.findByUserIdOrderByDateDesc(
                simulatorUser.requireSimulatorUserId());
        assertThat(all).hasSize(3);
        int withRef = 0;
        int withoutRef = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i].getTransferRef() != null) {
                withRef++;
            } else {
                withoutRef++;
            }
        }
        assertThat(withRef).isEqualTo(2);
        assertThat(withoutRef).isEqualTo(1);
    }

    // ---- Reset ----

    @Test
    void resetClearsSimulatorDataAndPreservesEverythingElse() {
        Long simId = simulatorUser.requireSimulatorUserId();
        BankAccount simAccount = simAccount("Maybank", "141414", "1000.00");
        transactionService.createIncome(simAccount.getId(), "Pay", "Income",
                new BigDecimal("100"), LocalDate.now());
        // Demo user's records.
        BankAccount demoAccount = bankAccountService.connect(demoUser.getId(),
                "GXBank", "151515", "Savings Account",
                "Savings Account", new BigDecimal("5000"));
        transactions.save(new Transaction(demoAccount, "Demo Tx", "Demo",
                new BigDecimal("10"), Transaction.Type.EXPENSE, LocalDate.now()));
        settings.save(new UserSettings(demoUser.getId(),
                new BigDecimal("400")));
        settings.save(new UserSettings(simId,
                new BigDecimal("100")));

        var result = resetService.reset();
        assertThat(result.transactionsDeleted()).isEqualTo(1);
        assertThat(result.bankAccountsDeleted()).isEqualTo(1);
        assertThat(result.settingsDeleted()).isTrue();

        // Simulator cleared.
        assertThat(bankAccounts.findByUserId(simId)).isEmpty();
        assertThat(transactions.findByUserIdOrderByDateDesc(simId)).isEmpty();
        assertThat(settings.findByUserId(simId)).isNull();
        // Simulator AppUser survives.
        assertThat(users.findById(simId)).isNotNull();
        // Demo user fully preserved.
        assertThat(users.findById(demoUser.getId()).getEmail()).isEqualTo("demo@example.com");
        assertThat(bankAccounts.findByUserId(demoUser.getId())).hasSize(1);
        assertThat(transactions.findByUserIdOrderByDateDesc(demoUser.getId())).hasSize(1);
        assertThat(settings.findByUserId(demoUser.getId()).getMinimumSafetyBuffer())
                .isEqualByComparingTo("400");
        // account-key.bin untouched by construction (reset never touches it);
        // assert the file still exists.
        assertThat(Files.exists(tempDir.resolve("account-key.bin"))).isTrue();
    }

    @Test
    void resetIsIdempotent() {
        Long simId = simulatorUser.requireSimulatorUserId();
        simAccount("Maybank", "161616", "1000.00");
        resetService.reset();
        var second = resetService.reset();
        assertThat(second.transactionsDeleted()).isZero();
        assertThat(second.bankAccountsDeleted()).isZero();
        assertThat(second.settingsDeleted()).isFalse();
        assertThat(users.findById(simId)).isNotNull();
    }

    @Test
    void simulatorLockSerializesOperations() {
        // The lock is a single object shared by reset and transactions;
        // verify nesting works and operations run to completion.
        BankAccount account = simAccount("Maybank", "171717", "1000.00");
        simulatorLock.withLockVoid(() -> {
            transactionService.createIncome(account.getId(), "Nested", "Income",
                    new BigDecimal("10"), LocalDate.now());
        });
        assertThat(bankAccounts.findById(account.getId()).getAvailableBalance())
                .isEqualByComparingTo("1010.00");
    }
}
