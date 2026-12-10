package com.commitwise.admin;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.dto.SimulatorDtos.PresetId;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.safetospend.SafeToSpendService;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.settings.UserSettings;
import com.commitwise.settings.UserSettingsFileStore;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Reliable automatic initialization of the Simulator User's demo dataset
 * for the ephemeral Render Free filesystem. A dedicated marker file
 * (see {@link SimulatorInitMarker}) distinguishes five states:
 *
 * <ul>
 *   <li><b>A Fresh</b> - no simulator data, no marker: initialize
 *       HEALTHY_FINANCES, validate, mark COMPLETE.</li>
 *   <li><b>B Completed</b> - marker COMPLETE at the current version:
 *       skip; user changes since initialization are never
 *       overwritten.</li>
 *   <li><b>B-empty Deliberately empty</b> - marker EMPTY: an
 *       administrator cleared the simulator via Reset Simulator; skip
 *       and leave it empty. Distinct from a fresh installation.</li>
 *   <li><b>C Interrupted</b> - marker IN_PROGRESS or corrupt, or a
 *       different dataset version: reset the SIMULATOR user's records
 *       and rebuild the canonical dataset, then validate and mark
 *       COMPLETE. Never touches other users.</li>
 *   <li><b>D Legacy, complete</b> - no marker but existing simulator
 *       data that fully validates: adopt it - write COMPLETE without
 *       resetting anything.</li>
 *   <li><b>E Legacy, incomplete/ambiguous</b> - no marker, data that
 *       fails validation: DO NOT delete or rebuild. Log the exact
 *       validation failure and direct the administrator to Reset
 *       Simulator. Fail safe.</li>
 * </ul>
 *
 * <p>Every state decision and its reason is logged. Initialization runs
 * on {@link org.springframework.boot.context.event.ApplicationReadyEvent}
 * once per boot - a page refresh never triggers it. A failed build or
 * failed recovery leaves the marker at IN_PROGRESS, so the next boot
 * retries recovery; COMPLETE is written only after the validated
 * dataset is fully persisted.</p>
 */
@Service
public class SimulatorAutoInitService {

    private static final Logger log = LoggerFactory.getLogger(SimulatorAutoInitService.class);

    private final SimulatorUserService simulatorUser;
    private final SimulatorLock simulatorLock;
    private final ScenarioPresetService presetService;
    private final SimulatorResetService resetService;
    private final SimulatorInitMarker marker;
    private final AppUserFileStore users;
    private final BankAccountFileStore bankAccounts;
    private final TransactionFileStore transactions;
    private final SalaryDetectionFileStore salaryDetections;
    private final CommitmentFileStore commitments;
    private final UserSettingsFileStore settings;
    private final SafeToSpendService safeToSpend;
    private final Clock clock;

    public SimulatorAutoInitService(
            SimulatorUserService simulatorUser,
            SimulatorLock simulatorLock,
            ScenarioPresetService presetService,
            SimulatorResetService resetService,
            SimulatorInitMarker marker,
            AppUserFileStore users,
            BankAccountFileStore bankAccounts,
            TransactionFileStore transactions,
            SalaryDetectionFileStore salaryDetections,
            CommitmentFileStore commitments,
            UserSettingsFileStore settings,
            SafeToSpendService safeToSpend,
            Clock clock) {
        this.simulatorUser = simulatorUser;
        this.simulatorLock = simulatorLock;
        this.presetService = presetService;
        this.resetService = resetService;
        this.marker = marker;
        this.users = users;
        this.bankAccounts = bankAccounts;
        this.transactions = transactions;
        this.salaryDetections = salaryDetections;
        this.commitments = commitments;
        this.settings = settings;
        this.safeToSpend = safeToSpend;
        this.clock = clock;
    }

    /**
     * The default dataset applied on a fresh start and rebuilt on
     * recovery. Healthy Finances: two accounts, salary with a future
     * payday, three commitments - every main feature has genuine data
     * through the normal read APIs.
     */
    public static final PresetId DEFAULT_PRESET = PresetId.HEALTHY_FINANCES;

    @EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void onApplicationReady() {
        initialize();
    }

    /** Outcome of one initialization decision, for logs and tests. */
    public record InitOutcome(String state, String reason, boolean rebuilt) {
    }

    /**
     * Runs the state machine under the simulator lock. Returns the
     * decision outcome; never throws (startup must survive a bad data
     * directory) - failures are logged and reflected in the outcome.
     */
    public InitOutcome initialize() {
        return simulatorLock.withLock(() -> {
            Long simUserId = simulatorUser.requireSimulatorUserId();
            SimulatorInitMarker.Marker current = marker.read();
            boolean hasData = hasAnySimulatorData(simUserId);

            // State B: completed at the current version.
            if (current != null
                    && SimulatorInitMarker.STATE_COMPLETE.equals(current.state())
                    && current.version() == SimulatorInitMarker.DATASET_VERSION) {
                log.info("Simulator dataset marker COMPLETE (v{}); skipping "
                        + "auto-initialization for user {}", current.version(), simUserId);
                return new InitOutcome("COMPLETED", "marker complete", false);
            }

            // State B-empty: an administrator deliberately cleared the
            // simulator and it must STAY empty. Distinct from a fresh
            // installation (which has no marker at all).
            if (current != null
                    && SimulatorInitMarker.STATE_EMPTY.equals(current.state())) {
                log.info("Simulator dataset marker EMPTY (v{}); the simulator "
                        + "was deliberately cleared by an administrator — "
                        + "leaving it empty", current.version());
                return new InitOutcome("EMPTY", "marker empty", false);
            }

            // State C: interrupted (IN_PROGRESS, corrupt) or a different
            // dataset version - recover by rebuilding the canonical set.
            if (current != null) {
                String reason = SimulatorInitMarker.STATE_IN_PROGRESS.equals(current.state())
                        ? "initialization previously started but did not finish "
                            + "(marker IN_PROGRESS)"
                        : current.version() != SimulatorInitMarker.DATASET_VERSION
                            ? "marker version " + current.version()
                                + " predates dataset version "
                                + SimulatorInitMarker.DATASET_VERSION
                            : "marker state unrecognized as complete or empty";
                log.info("Simulator initialization recovery for user {}: {}",
                        simUserId, reason);
                return recover(simUserId, reason);
            }

            // No marker: fresh (A) or legacy (D/E).
            if (!hasData) {
                log.info("Simulator dataset missing for user {}; applying default "
                        + "preset {}", simUserId, DEFAULT_PRESET);
                return buildDefault("FRESH", "no simulator data and no marker", simUserId);
            }

            // State D / E: existing legacy data without a marker.
            String validationFailure = validateHealthy(simUserId);
            if (validationFailure == null) {
                log.info("Simulator dataset for user {} predates the marker but "
                        + "validates completely; adopting it (marker written, no reset)",
                        simUserId);
                marker.writeComplete();
                return new InitOutcome("ADOPTED",
                        "legacy dataset valid; marker established", false);
            }
            log.warn("Simulator dataset for user {} is incomplete or ambiguous "
                            + "({}); leaving it untouched. An administrator can recover "
                            + "with Reset Simulator.",
                    simUserId, validationFailure);
            return new InitOutcome("LEGACY_INVALID", validationFailure, false);
        });
    }

    /**
     * Recovery (State C): reset the simulator user's records and rebuild
     * the canonical dataset. A failure leaves the marker at IN_PROGRESS
     * so the next boot retries; COMPLETE is written only after a
     * validated rebuild.
     */
    private InitOutcome recover(Long simUserId, String reason) {
        try {
            resetService.resetInternal();
        } catch (RuntimeException e) {
            log.error("Simulator recovery for user {} failed during reset: {} "
                    + "Marker stays IN_PROGRESS; the next start retries.",
                    simUserId, e.getMessage());
            return new InitOutcome("RECOVERY_FAILED",
                    "reset failed: " + e.getMessage(), false);
        }
        return buildDefault("RECOVERED", reason, simUserId);
    }

    /**
     * Builds the default dataset: IN_PROGRESS first, then the preset,
     * then validation, then COMPLETE. Any failure keeps IN_PROGRESS.
     */
    private InitOutcome buildDefault(String state, String reason, Long simUserId) {
        marker.writeInProgress();
        ScenarioPresetService.PresetResult result = presetService.applyInternal(DEFAULT_PRESET);
        if (!result.success()) {
            log.error("Simulator initialization failed at stage '{}' for user {}: {} "
                    + "Marker stays IN_PROGRESS; the next start recovers.",
                    result.failedStage(), simUserId, result.message());
            return new InitOutcome(state + "_FAILED",
                    "stage " + result.failedStage() + " failed", false);
        }
        String validationFailure = validateHealthy(simUserId);
        if (validationFailure != null) {
            log.error("Simulator initialization built but failed validation ({}) for "
                    + "user {}. Marker stays IN_PROGRESS; the next start recovers.",
                    validationFailure, simUserId);
            return new InitOutcome(state + "_INVALID",
                    "validation failed: " + validationFailure, false);
        }
        marker.writeComplete();
        log.info("Simulator dataset for user {} initialized and validated; marker "
                + "COMPLETE (v{})", simUserId, SimulatorInitMarker.DATASET_VERSION);
        return new InitOutcome(state, reason, true);
    }

    /**
     * Full validation of the canonical dataset's prerequisites. Returns
     * null when everything holds, otherwise the first failed check's
     * reason (logged verbatim and surfaced to tests). The final check
     * runs the actual Safe to Spend engine - its validation ladder
     * subsumes balance and salary-eligibility prerequisites. Plain
     * arrays only.
     */
    String validateHealthy(Long simUserId) {
        // User record resolves.
        AppUser user = users.findById(simUserId);
        if (user == null) {
            return "simulator user record missing";
        }
        // Connected accounts with balances.
        BankAccount[] accounts = bankAccounts.findByUserId(simUserId);
        if (accounts.length == 0) {
            return "no bank accounts";
        }
        int connected = 0;
        for (int i = 0; i < accounts.length; i++) {
            if (accounts[i].isConnected()) {
                connected++;
                if (accounts[i].getAvailableBalance() == null) {
                    return "connected account " + accounts[i].getMaskedAccountNumber()
                            + " has no balance";
                }
            }
        }
        if (connected == 0) {
            return "no connected bank accounts";
        }
        // Transactions referencing the user's accounts.
        Transaction[] txs = transactions.findByUserIdOrderByDateDesc(simUserId);
        if (txs.length == 0) {
            return "no transactions";
        }
        for (int i = 0; i < txs.length; i++) {
            if (!txs[i].getBankAccount().getUser().getId().equals(simUserId)) {
                return "transaction " + txs[i].getId()
                        + " references another user's account";
            }
        }
        // Confirmed engine-eligible salary.
        SalaryDetection[] confirmedSalaries =
                salaryDetections.findConfirmedSalariesByUser(simUserId);
        LocalDate today = LocalDate.now(clock);
        boolean eligible = false;
        for (int i = 0; i < confirmedSalaries.length; i++) {
            if (confirmedSalaries[i].isEngineEligible(today)) {
                eligible = true;
                break;
            }
        }
        if (!eligible) {
            return confirmedSalaries.length == 0
                    ? "no confirmed salary record"
                    : "confirmed salaries exist but none is engine-eligible (payday stale)";
        }
        // Active commitments.
        if (commitments.findByUserIdOrderByNextDueDateAsc(simUserId).length == 0) {
            return "no active commitments";
        }
        // User settings.
        UserSettings userSettings = settings.findByUserId(simUserId);
        if (userSettings == null || userSettings.getMinimumSafetyBuffer() == null) {
            return "no user settings";
        }
        // The engine itself must calculate.
        try {
            if (safeToSpend.getCurrentDss(simUserId) == null) {
                return "Safe to Spend returned no result";
            }
        } catch (SafeToSpendConfigurationException e) {
            return "Safe to Spend configuration error: " + e.getReason();
        }
        return null;
    }

    /**
     * True when the simulator user holds any financial record: an
     * active or archived account, any transaction, or any salary
     * detection (pending or confirmed). A user record alone does not
     * count - the data is what auto-init restores.
     */
    private boolean hasAnySimulatorData(Long simUserId) {
        BankAccount[] accounts =
                bankAccounts.findByUserIdIncludingArchived(simUserId);
        if (accounts.length > 0) {
            return true;
        }
        Transaction[] txs = transactions.findByUserIdOrderByDateDesc(simUserId);
        if (txs.length > 0) {
            return true;
        }
        SalaryDetection[] pending = salaryDetections.findByUserAndStatusOrderByDateDesc(
                simUserId, SalaryDetection.Status.PENDING_CONFIRMATION);
        if (pending.length > 0) {
            return true;
        }
        SalaryDetection[] confirmed = salaryDetections.findByUserAndStatusOrderByDateDesc(
                simUserId, SalaryDetection.Status.CONFIRMED);
        return confirmed.length > 0;
    }
}
