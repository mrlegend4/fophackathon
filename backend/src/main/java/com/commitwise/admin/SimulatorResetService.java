package com.commitwise.admin;

import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.FileStorageException;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.settings.UserSettingsFileStore;
import com.commitwise.transaction.TransactionFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Clears every financial record belonging to the simulator user while
 * preserving the simulator AppUser itself, all other users' records and
 * account-key.bin. Runs under the shared simulator lock, so it can never
 * race an in-progress simulator write; each store deletion compacts
 * arrays under that store's own lock and persists atomically
 * (temp-file + move).
 *
 * <p><b>Honest failure model.</b> The multi-file reset is NOT atomic: a
 * failure at any stage stops immediately, returns an error naming the
 * failed stage, and states plainly that earlier stages may already have
 * been cleared. The operation is safely repeatable — re-running the
 * reset completes the cleanup.</p>
 */
@Service
public class SimulatorResetService {

    private static final Logger log = LoggerFactory.getLogger(SimulatorResetService.class);

    private final SimulatorUserService simulatorUser;
    private final SimulatorLock simulatorLock;
    private final SalaryDetectionFileStore salaryDetections;
    private final CommitmentDetectionFileStore commitmentDetections;
    private final CommitmentFileStore commitments;
    private final TransactionFileStore transactions;
    private final BankAccountFileStore bankAccounts;
    private final UserSettingsFileStore settings;
    private final SimulatorInitMarker marker;

    public SimulatorResetService(
            SimulatorUserService simulatorUser,
            SimulatorLock simulatorLock,
            SalaryDetectionFileStore salaryDetections,
            CommitmentDetectionFileStore commitmentDetections,
            CommitmentFileStore commitments,
            TransactionFileStore transactions,
            BankAccountFileStore bankAccounts,
            UserSettingsFileStore settings,
            SimulatorInitMarker marker) {
        this.simulatorUser = simulatorUser;
        this.simulatorLock = simulatorLock;
        this.salaryDetections = salaryDetections;
        this.commitmentDetections = commitmentDetections;
        this.commitments = commitments;
        this.transactions = transactions;
        this.bankAccounts = bankAccounts;
        this.settings = settings;
        this.marker = marker;
    }

    /** Outcome: per-stage deletion counts, or the failed stage. */
    public record ResetResult(
            int salaryDetectionsDeleted,
            int commitmentDetectionsDeleted,
            int commitmentsDeleted,
            int transactionsDeleted,
            int bankAccountsDeleted,
            boolean settingsDeleted) {
    }

    /**
     * Deletes the simulator user's financial records in a fixed order
     * (references before their owners: detections → commitments →
     * transactions → accounts → settings). The simulator AppUser record
     * itself is never touched.
     */
    public ResetResult reset() {
        return simulatorLock.withLock(() -> resetInternal());
    }

    /**
     * Reset body WITHOUT acquiring the simulator lock: the caller must
     * already hold it (SimulatorAutoInitService recovery and the admin
     * reset compose deletion with other steps as one serialized
     * operation). The public reset paths keep their own locking;
     * behaviour is identical.
     */
    ResetResult resetInternal() {
        Long simUserId = simulatorUser.requireSimulatorUserId();
        int salaryDeleted;
        int commitmentDetectionsDeleted;
        int commitmentsDeleted;
        int transactionsDeleted;
        int accountsDeleted;
        boolean settingsDeleted;

        try {
            salaryDeleted = salaryDetections.deleteAllByUserId(simUserId);
        } catch (RuntimeException e) {
            return fail("salary-detections", e);
        }
        try {
            commitmentDetectionsDeleted = commitmentDetections.deleteAllByUserId(simUserId);
        } catch (RuntimeException e) {
            return fail("commitment-detections", e);
        }
        try {
            commitmentsDeleted = commitments.deleteAllByUserId(simUserId);
        } catch (RuntimeException e) {
            return fail("commitments", e);
        }
        try {
            transactionsDeleted = transactions.deleteAllByUserId(simUserId);
        } catch (RuntimeException e) {
            return fail("transactions", e);
        }
        try {
            accountsDeleted = bankAccounts.deleteAllByUserId(simUserId);
        } catch (RuntimeException e) {
            return fail("bank-accounts", e);
        }
        try {
            settingsDeleted = settings.deleteByUserId(simUserId);
        } catch (RuntimeException e) {
            return fail("user-settings", e);
        }

        log.info("Simulator reset for user {}: {} salary detections, "
                        + "{} commitment detections, {} commitments, "
                        + "{} transactions, {} accounts, settings {}",
                simUserId, salaryDeleted, commitmentDetectionsDeleted,
                commitmentsDeleted, transactionsDeleted, accountsDeleted,
                settingsDeleted ? "cleared" : "absent");
        return new ResetResult(salaryDeleted, commitmentDetectionsDeleted,
                commitmentsDeleted, transactionsDeleted, accountsDeleted,
                settingsDeleted);
    }

    /**
     * Deletion-only admin reset: clears the simulator user's records
     * under the simulator lock and — only after every deletion stage
     * succeeded — persists the EMPTY initialization marker so
     * auto-init will never rebuild data over the deliberately emptied
     * simulator. No preset is applied; the simulator stays empty until
     * an administrator explicitly applies a scenario. The marker write
     * failure is honest: the reset result is reported as failed even
     * though the deletions happened (re-running the reset re-clears and
     * re-writes the marker).
     */
    public ResetResult resetAndMarkEmpty() {
        return simulatorLock.withLock(() -> {
            ResetResult cleared = resetInternal();
            try {
                marker.writeEmpty();
            } catch (RuntimeException e) {
                log.error("Simulator reset for the simulator user cleared the "
                        + "records but writing the EMPTY marker failed: {}",
                        e.getMessage());
                throw new FileStorageException(
                        "Simulator reset cleared the records but could not "
                        + "persist the empty-state marker. Re-run the reset to "
                        + "retry; other users' records were not touched.",
                        "simulator-init-marker", e);
            }
            log.info("Simulator reset completed: the simulator dataset is "
                    + "intentionally empty (marker EMPTY v{})",
                    SimulatorInitMarker.DATASET_VERSION);
            return cleared;
        });
    }

    /**
     * Stage failure: stop immediately and report honestly — earlier
     * stages may already have been cleared because cross-file
     * atomicity is unavailable. Re-running the reset completes the
     * cleanup.
     */
    private ResetResult fail(String stage, RuntimeException cause) {
        log.error("Simulator reset failed at stage {}: {}", stage, cause.getMessage());
        throw new FileStorageException(
                "Simulator reset failed at stage '" + stage
                + "'. Earlier stages may already have been cleared; "
                + "re-run the reset to complete the cleanup. "
                + "Other users' records were not touched.",
                stage, cause);
    }
}
