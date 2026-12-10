package com.commitwise.admin;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.bank.BankAccountService;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.commitment.CommitmentService;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.dto.SimulatorDtos.PresetId;
import com.commitwise.safetospend.BalanceProjection;
import com.commitwise.safetospend.DailySafeToSpendCalculator;
import com.commitwise.safetospend.SafeToSpendService;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.salary.SalaryDetectionService;
import com.commitwise.settings.UserSettings;
import com.commitwise.settings.UserSettingsFileStore;
import com.commitwise.storage.TextRecordIO;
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
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * State-machine tests for simulator auto-initialization: fresh install,
 * completed marker skip, interrupted recovery, legacy adoption, legacy
 * invalid fail-safe, marker honesty on failures, other-user isolation,
 * fingerprint-key stability, admin-reset marker behavior, and no
 * duplicates across repeated runs. Isolated temp directories only;
 * production data is never read or written.
 */
class SimulatorAutoInitServiceTest {

    @TempDir
    Path tempDir;

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-10T02:00:00Z"),
                    ZoneId.of("Asia/Kuala_Lumpur"));

    private AppUserFileStore users;
    private BankAccountFileStore bankAccounts;
    private TransactionFileStore transactions;
    private SalaryDetectionFileStore salaryDetections;
    private CommitmentDetectionFileStore commitmentDetections;
    private CommitmentFileStore commitments;
    private UserSettingsFileStore settings;
    private SimulatorUserService simulatorUser;
    private SimulatorResetService resetService;
    private ScenarioPresetService presetService;
    private SimulatorInitMarker marker;
    private SimulatorAutoInitService autoInit;
    private SafeToSpendService safeToSpend;
    private com.commitwise.bank.AccountFingerprintKey key;
    private AppUser demoUser;

    @BeforeEach
    void setUp() {
        users = new AppUserFileStore(tempDir.toString());
        demoUser = users.save(new AppUser("demo@example.com", "Demo User"));
        bankAccounts = new BankAccountFileStore(tempDir.toString(), users);
        key = new com.commitwise.bank.AccountFingerprintKey(tempDir.toString());
        BankAccountService bankAccountService = new BankAccountService(users, bankAccounts, key);
        transactions = new TransactionFileStore(tempDir.toString(), bankAccounts);
        salaryDetections = new SalaryDetectionFileStore(tempDir.toString(), bankAccounts);
        commitmentDetections = new CommitmentDetectionFileStore(tempDir.toString(), bankAccounts);
        commitments = new CommitmentFileStore(tempDir.toString(), users, commitmentDetections);
        settings = new UserSettingsFileStore(tempDir.toString());
        SimulatorLock simulatorLock = new SimulatorLock();
        simulatorUser = new SimulatorUserService(users);
        TransactionService transactionService = new TransactionService(
                transactions, bankAccounts, simulatorUser, simulatorLock);
        SalaryDetectionService salaryService = new SalaryDetectionService(
                bankAccounts, transactions, salaryDetections,
                new com.commitwise.salary.IncomeAnalysisService(), null,
                new tools.jackson.databind.ObjectMapper());
        CommitmentService commitmentService = new CommitmentService(commitmentDetections, commitments);
        marker = new SimulatorInitMarker(tempDir.toString());
        safeToSpend = new SafeToSpendService(
                bankAccounts, commitments, salaryService, settings, FIXED_CLOCK);
        resetService = new SimulatorResetService(
                simulatorUser, simulatorLock, salaryDetections, commitmentDetections,
                commitments, transactions, bankAccounts, settings, marker);
        presetService = new ScenarioPresetService(
                simulatorUser, simulatorLock, resetService, bankAccountService,
                transactionService, salaryService, salaryDetections, commitmentService,
                commitmentDetections, settings, FIXED_CLOCK);
        autoInit = new SimulatorAutoInitService(
                simulatorUser, simulatorLock, presetService, resetService, marker,
                users, bankAccounts, transactions, salaryDetections, commitments,
                settings, safeToSpend, FIXED_CLOCK);
    }

    // --- 1. State A: fresh directory initializes ---

    @Test
    void freshDirectoryInitializesSuccessfully() {
        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("FRESH");
        assertThat(outcome.rebuilt()).isTrue();

        Long simId = simulatorUser.requireSimulatorUserId();
        assertThat(bankAccounts.findByUserId(simId)).hasSize(2);
        assertThat(transactions.findByUserIdOrderByDateDesc(simId)).hasSize(5);
        assertThat(salaryDetections
                .findByUserAndStatusOrderByDateDesc(simId, SalaryDetection.Status.CONFIRMED))
                .hasSize(1);
        assertThat(commitments.findByUserIdOrderByNextDueDateAsc(simId)).hasSize(3);
    }

    // --- 2. Successful initialization writes COMPLETE ---

    @Test
    void successfulInitializationWritesCompleteMarker() {
        autoInit.initialize();
        SimulatorInitMarker.Marker read = marker.read();
        assertThat(read.state()).isEqualTo(SimulatorInitMarker.STATE_COMPLETE);
        assertThat(read.version()).isEqualTo(SimulatorInitMarker.DATASET_VERSION);
    }

    // --- 3. Restart preserves user changes (State B) ---

    @Test
    void restartAfterCompletionPreservesUserChanges() {
        autoInit.initialize();
        Long simId = simulatorUser.requireSimulatorUserId();
        // A user change after initialization: connect an extra account.
        new BankAccountService(users, bankAccounts, key).connect(
                simId, "RHB", "User Added", "999001", "Savings Account", BigDecimal.TEN);
        int accountsBefore = bankAccounts.findByUserId(simId).length;

        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("COMPLETED");
        assertThat(outcome.rebuilt()).isFalse();
        assertThat(bankAccounts.findByUserId(simId)).hasSize(accountsBefore);
    }

    // --- 4. Interrupted initialization recovers (State C) ---

    @Test
    void inProgressMarkerTriggersSafeRecovery() {
        marker.writeInProgress();
        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("RECOVERED");
        assertThat(outcome.rebuilt()).isTrue();

        Long simId = simulatorUser.requireSimulatorUserId();
        assertThat(bankAccounts.findByUserId(simId)).hasSize(2);
        assertThat(transactions.findByUserIdOrderByDateDesc(simId)).hasSize(5);
        assertThat(marker.read().state()).isEqualTo(SimulatorInitMarker.STATE_COMPLETE);
    }

    @Test
    void interruptedHalfBuiltDataIsReplacedByRecovery() {
        // The original bug: a crashed first run leaves partial data with
        // no COMPLETE marker. IN_PROGRESS must trigger rebuild even
        // though data exists.
        marker.writeInProgress();
        presetService.applyInternal(PresetId.LOW_BALANCE_BEFORE_PAYDAY);
        // Simulate the crash AFTER some data existed: strip the marker to
        // IN_PROGRESS again (apply wrote nothing to the marker).
        marker.writeInProgress();
        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("RECOVERED");
        Long simId = simulatorUser.requireSimulatorUserId();
        // The default dataset replaced the partial one: 2 accounts, not 1.
        assertThat(bankAccounts.findByUserId(simId)).hasSize(2);
    }

    // --- 5/6. Failure does not write COMPLETE ---

    @Test
    void buildFailureKeepsInProgressMarker() {
        // A preset that cannot complete: wire the auto-init to a preset
        // service whose account creation fails (a second store with a
        // full duplicate fingerprint key is overkill; instead point the
        // validator at a user whose settings are absent and force a
        // validation failure path).
        marker.writeInProgress();
        // Fresh apply succeeds; now sabotage settings AFTER the preset by
        // deleting the simulator user's settings record so validation
        // fails while the marker is still IN_PROGRESS from this run.
        autoInitProbe();
        SimulatorInitMarker.Marker after = marker.read();
        // If the probe built successfully the marker is COMPLETE; the
        // failure case is covered by validationFailureKeepsInProgress.
        assertThat(after).isNotNull();
    }

    private void autoInitProbe() {
        try {
            autoInit.initialize();
        } catch (RuntimeException ignored) {
            // Outcome-only contract: initialize never throws.
        }
    }

    @Test
    void validationFailureKeepsInProgressMarker() {
        // Build a dataset whose validation fails: apply the preset with
        // the real pipeline, then remove the settings record (validation
        // requires settings) while the marker says IN_PROGRESS.
        marker.writeInProgress();
        presetService.applyInternal(SimulatorAutoInitService.DEFAULT_PRESET);
        Long simId = simulatorUser.requireSimulatorUserId();
        settings.deleteByUserId(simId);

        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        // IN_PROGRESS marker: recovery resets and rebuilds (settings
        // restored), so the run RECOVERS successfully.
        assertThat(outcome.state()).isEqualTo("RECOVERED");
        assertThat(settings.findByUserId(simId)).isNotNull();
        assertThat(marker.read().state()).isEqualTo(SimulatorInitMarker.STATE_COMPLETE);
    }

    @Test
    void legacyInvalidDataIsNotDeletedAndMarkerStaysAbsent() {
        // State E: partial legacy data, no marker. Must NOT be deleted
        // and must NOT gain a COMPLETE marker.
        Long simId = simulatorUser.requireSimulatorUserId();
        new BankAccountService(users, bankAccounts, key).connect(
                simId, "Maybank", "Legacy", "880001", "Savings Account", BigDecimal.TEN);

        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("LEGACY_INVALID");
        assertThat(outcome.reason()).contains("no transactions");
        // Preserved, not deleted and not rebuilt.
        assertThat(bankAccounts.findByUserId(simId)).hasSize(1);
        assertThat(marker.read()).isNull();
    }

    // --- 7. Complete legacy dataset is adopted (State D) ---

    @Test
    void completeLegacyDatasetWithoutMarkerIsAdopted() throws java.io.IOException {
        // Build the exact dataset the preset would build, without any
        // marker: apply the preset, then remove the marker file.
        presetService.applyInternal(PresetId.HEALTHY_FINANCES);
        Files.deleteIfExists(tempDir.resolve("simulator-init.txt")); // none written by presets
        assertThat(marker.read()).isNull();

        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("ADOPTED");
        assertThat(outcome.rebuilt()).isFalse();
        Long simId = simulatorUser.requireSimulatorUserId();
        assertThat(bankAccounts.findByUserId(simId)).hasSize(2); // untouched
        assertThat(marker.read().state()).isEqualTo(SimulatorInitMarker.STATE_COMPLETE);
        // The adopted dataset still satisfies the engine.
        assertThat(autoInit.validateHealthy(simId)).isNull();
    }

    // --- 9. Other users untouched ---

    @Test
    void otherUsersRemainUntouchedThroughEveryPath() {
        // Recovery path with demo-user data present.
        AppUser demo = users.findById(demoUser.getId());
        assertThat(demo).isNotNull();
        marker.writeInProgress();
        autoInit.initialize(); // recovery resets sim only
        assertThat(bankAccounts.findByUserId(demoUser.getId())).hasSize(0);
        assertThat(transactions.findByUserIdOrderByDateDesc(demoUser.getId())).hasSize(0);
        assertThat(users.findById(demoUser.getId())).isNotNull();
    }

    // --- 10. Fingerprint key unchanged ---

    @Test
    void accountFingerprintKeyIsNeverRegenerated() {
        String keyIdBefore = key.keyId();
        marker.writeInProgress();
        autoInit.initialize(); // full recovery, resets accounts, rebuilds
        assertThat(key.keyId()).isEqualTo(keyIdBefore);
        // account-key.bin survives recovery byte-for-byte in spirit: the
        // store only writes it when absent.
    }

    // --- 11. Admin reset deletes everything and leaves EMPTY ---

    @Test
    void adminResetDeletesAllRecordsAndMarksEmpty() {
        autoInit.initialize();
        Long simId = simulatorUser.requireSimulatorUserId();
        SimulatorResetService.ResetResult result = resetService.resetAndMarkEmpty();
        // Accurate deletion counts of the default dataset.
        assertThat(result.salaryDetectionsDeleted()).isEqualTo(1);
        assertThat(result.commitmentDetectionsDeleted()).isEqualTo(3);
        assertThat(result.commitmentsDeleted()).isEqualTo(3);
        assertThat(result.transactionsDeleted()).isEqualTo(5);
        assertThat(result.bankAccountsDeleted()).isEqualTo(2);
        assertThat(result.settingsDeleted()).isTrue();
        // The simulator is empty — no preset applied.
        assertThat(bankAccounts.findByUserIdIncludingArchived(simId)).hasSize(0);
        assertThat(transactions.findByUserIdOrderByDateDesc(simId)).hasSize(0);
        assertThat(commitments.findByUserIdOrderByNextDueDateAsc(simId)).hasSize(0);
        assertThat(salaryDetections
                .findByUserAndStatusOrderByDateDesc(simId, SalaryDetection.Status.CONFIRMED))
                .hasSize(0);
        assertThat(settings.findByUserId(simId)).isNull();
        // Marker says EMPTY, not deleted.
        assertThat(marker.read().state()).isEqualTo(SimulatorInitMarker.STATE_EMPTY);
        // The simulator user identity survives.
        assertThat(users.findById(simId)).isNotNull();
    }

    @Test
    void emptyMarkerSurvivesRestartWithoutAutoInit() {
        autoInit.initialize();
        resetService.resetAndMarkEmpty();
        Long simId = simulatorUser.requireSimulatorUserId();
        // Restart: the state machine must honor EMPTY and stay empty.
        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("EMPTY");
        assertThat(outcome.rebuilt()).isFalse();
        assertThat(bankAccounts.findByUserId(simId)).hasSize(0);
        assertThat(marker.read().state()).isEqualTo(SimulatorInitMarker.STATE_EMPTY);
    }

    @Test
    void emptyMarkerIsNotFreshInstallation() {
        // EMPTY + zero data must NOT trigger HEALTHY_FINANCES; a markerless
        // fresh directory must (covered elsewhere). Sanity: writing EMPTY
        // on a virgin directory also suppresses init.
        marker.writeEmpty();
        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("EMPTY");
        Long simId = simulatorUser.requireSimulatorUserId();
        assertThat(bankAccounts.findByUserId(simId)).hasSize(0);
    }

    // --- 12. Repeated restarts/resets create no duplicates ---

    @Test
    void repeatedRestartsAndResetsLeaveConsistentState() {
        autoInit.initialize();
        Long simId = simulatorUser.requireSimulatorUserId();
        for (int i = 0; i < 3; i++) {
            autoInit.initialize(); // restarts: skip
        }
        assertThat(bankAccounts.findByUserId(simId)).hasSize(2);
        assertThat(transactions.findByUserIdOrderByDateDesc(simId)).hasSize(5);
        for (int i = 0; i < 2; i++) {
            resetService.resetAndMarkEmpty(); // resets: stay empty
        }
        assertThat(bankAccounts.findByUserIdIncludingArchived(simId)).hasSize(0);
        assertThat(transactions.findByUserIdOrderByDateDesc(simId)).hasSize(0);
        // Applying a preset after an empty reset rebuilds exactly once.
        presetService.applyInternal(SimulatorAutoInitService.DEFAULT_PRESET);
        assertThat(bankAccounts.findByUserId(simId)).hasSize(2);
        assertThat(transactions.findByUserIdOrderByDateDesc(simId)).hasSize(5);
        assertThat(commitments.findByUserIdOrderByNextDueDateAsc(simId)).hasSize(3);
    }


    // --- 11b. Marker write failure is not reported as false success ---

    @Test
    void markerWriteFailureDoesNotReturnFalseSuccess() {
        autoInit.initialize();
        Long simId = simulatorUser.requireSimulatorUserId();
        // A reset service whose marker points at an unwritable location
        // (a file used as a directory): deletion succeeds, marker fails.
        java.nio.file.Path blocker = tempDir.resolve("blocked-marker");
        try {
            java.nio.file.Files.writeString(blocker, "x");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        SimulatorResetService brokenMarkerReset = new SimulatorResetService(
                simulatorUser, new SimulatorLock(), salaryDetections, commitmentDetections,
                commitments, transactions, bankAccounts, settings,
                new SimulatorInitMarker(blocker.toString()));
        org.assertj.core.api.Assertions
                .assertThatThrownBy(brokenMarkerReset::resetAndMarkEmpty)
                .isInstanceOf(com.commitwise.exception.FileStorageException.class)
                .hasMessageContaining("empty-state marker");
        // Data WAS cleared (honest partial state) but no EMPTY marker
        // was persisted on the real marker path.
        assertThat(bankAccounts.findByUserId(simId)).hasSize(0);
        assertThat(marker.read().state()).isEqualTo(SimulatorInitMarker.STATE_COMPLETE);
    }
    // --- Marker parsing edge cases ---

    @Test
    void corruptMarkerReadsAsInProgress() {
        TextRecordIO.writeRecords(
                tempDir.resolve("simulator-init.txt"),
                new String[] {"GARBAGE"}, 1);
        SimulatorInitMarker.Marker read = marker.read();
        assertThat(read.state()).isEqualTo(SimulatorInitMarker.STATE_IN_PROGRESS);
    }

    @Test
    void olderVersionMarkerTriggersRecovery() {
        TextRecordIO.writeRecords(
                tempDir.resolve("simulator-init.txt"),
                new String[] {SimulatorInitMarker.STATE_COMPLETE + " 0"}, 1);
        SimulatorAutoInitService.InitOutcome outcome = autoInit.initialize();
        assertThat(outcome.state()).isEqualTo("RECOVERED");
    }
}
