package com.commitwise.admin;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountService;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.CommitmentService;
import com.commitwise.commitment.Frequency;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.InvalidCommitmentException;
import com.commitwise.exception.FileStorageException;
import com.commitwise.salary.IncomeAnalysisService;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.salary.SalaryDetectionService;
import com.commitwise.settings.UserSettings;
import com.commitwise.settings.UserSettingsFileStore;
import com.commitwise.transaction.TransactionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

/**
 * Applies one of the five server-owned scenario presets to the Simulator
 * User. The client only names the preset --- every record definition
 * (accounts, transactions, salary sources, commitments, settings) lives
 * here, in Java, and all dates derive from the SAME injectable Clock the
 * financial engine uses, resolved once per application, so scenarios
 * stay valid relative to the actual current day.
 *
 * <p><b>Workflow.</b> Under the shared {@link SimulatorLock}: resolve
 * the simulator user server-side, reset existing simulator financial
 * data (lock-free internal variant --- the caller already holds the
 * lock), then build the scenario stage by stage: accounts (existing
 * {@link BankAccountService.connect} pipeline: validation, fingerprint,
 * masking), transactions (existing {@link TransactionService}:
 * validation-first balance updates with compensation and paired
 * transfer legs), salary detections + confirmations (the public model
 * constructors + the service-level confirm validations shared with the
 * normal API), commitment detections + confirmations (existing
 * {@link CommitmentService.confirm} business rules verbatim), and user
 * settings for the resolved user id.</p>
 *
 * <p><b>Honest failure model.</b> No cross-file atomicity exists. A
 * stage failure stops immediately, preserves the exact completed-stage
 * counts, names the failed stage and prescribes Reset + reapply as the
 * recovery --- never a silent rollback or a fake success. The
 * reset-first design makes presets idempotent: applying the same or
 * another preset always starts from an empty simulator dataset, and the
 * Simulator User identity is preserved by the reset itself.</p>
 *
 * <p>Plain arrays and separate counters throughout --- no Collections
 * Framework, no streams.</p>
 */
@Service
public class ScenarioPresetService {

    private static final Logger log = LoggerFactory.getLogger(ScenarioPresetService.class);

    private final SimulatorUserService simulatorUser;
    private final SimulatorLock simulatorLock;
    private final SimulatorResetService resetService;
    private final BankAccountService bankAccountService;
    private final TransactionService transactionService;
    private final SalaryDetectionService salaryService;
    private final SalaryDetectionFileStore salaryStore;
    private final CommitmentService commitmentService;
    private final CommitmentDetectionFileStore commitmentDetectionStore;
    private final UserSettingsFileStore settings;
    private final Clock clock;

    public ScenarioPresetService(
            SimulatorUserService simulatorUser,
            SimulatorLock simulatorLock,
            SimulatorResetService resetService,
            BankAccountService bankAccountService,
            TransactionService transactionService,
            SalaryDetectionService salaryService,
            SalaryDetectionFileStore salaryStore,
            CommitmentService commitmentService,
            CommitmentDetectionFileStore commitmentDetectionStore,
            UserSettingsFileStore settings,
            Clock clock) {
        this.simulatorUser = simulatorUser;
        this.simulatorLock = simulatorLock;
        this.resetService = resetService;
        this.bankAccountService = bankAccountService;
        this.transactionService = transactionService;
        this.salaryService = salaryService;
        this.salaryStore = salaryStore;
        this.commitmentService = commitmentService;
        this.commitmentDetectionStore = commitmentDetectionStore;
        this.settings = settings;
        this.clock = clock;
    }

    // --- Result (mapped to PresetResultDto by the controller) ---

    public record PresetResult(
            boolean success,
            String failedStage,
            int accountsCreated,
            int transactionsCreated,
            int salaryDetectionsCreated,
            int salaryRecordsConfirmed,
            int commitmentRecordsConfirmed,
            boolean settingsSaved,
            String message) {
    }

    /** Applies the named preset; invalid names are rejected upfront. */
    public PresetResult apply(String presetName) {
        if (presetName == null || presetName.isBlank()) {
            throw new InvalidCommitmentException("preset must not be blank");
        }
        String normalized = presetName.trim().toUpperCase().replace('-', '_').replace(' ', '_');
        for (com.commitwise.dto.SimulatorDtos.PresetId id :
                com.commitwise.dto.SimulatorDtos.PresetId.values()) {
            if (id.name().equals(normalized)) {
                return apply(id);
            }
        }
        throw new InvalidCommitmentException(
                "Unknown preset '" + presetName + "'");
    }

    public PresetResult apply(com.commitwise.dto.SimulatorDtos.PresetId preset) {
        return simulatorLock.withLock(() -> applyInternal(preset));
    }

    /**
     * Preset application WITHOUT acquiring the simulator lock: the
     * caller must already hold it (SimulatorResetService composes
     * reset-then-rebuild as one serialized operation). Behaviour is
     * otherwise identical to {@link #apply}.
     */
    PresetResult applyInternal(com.commitwise.dto.SimulatorDtos.PresetId preset) {
        Long simUserId = simulatorUser.requireSimulatorUserId();
        LocalDate today = LocalDate.now(clock);
        try {
            // Reset-first: presets always start from an empty
            // simulator dataset (identity preserved).
            resetService.resetInternal();
            return build(preset, simUserId, today);
        } catch (PresetFailure failure) {
            return failure.result;
        }
    }

    // --- Scenario construction: fixed server-owned definitions ---

    private PresetResult build(com.commitwise.dto.SimulatorDtos.PresetId preset,
                               Long simUserId, LocalDate today) {
        StageCounts counts = new StageCounts();

        try {
            switch (preset) {
                case HEALTHY_FINANCES -> buildHealthy(simUserId, today, counts);
                case LOW_BALANCE_BEFORE_PAYDAY -> buildLowBalance(simUserId, today, counts);
                case MULTIPLE_INCOME_SOURCES -> buildMultiIncome(simUserId, today, counts);
                case COMMITMENT_PRESSURE -> buildCommitmentPressure(simUserId, today, counts);
                case CLUSTERED_REPAYMENT_DATES -> buildClustered(simUserId, today, counts);
            }
        } catch (PresetFailure failure) {
            return failure.result;
        }

        log.info("Preset {} applied for simulator user {}: {} accounts, {} transactions, "
                        + "{} salary detections, {} confirmed salaries, {} commitments",
                preset, simUserId, counts.accounts, counts.transactions,
                counts.salaryDetections, counts.salaryConfirmed, counts.commitments);
        return new PresetResult(true, null, counts.accounts, counts.transactions,
                counts.salaryDetections, counts.salaryConfirmed, counts.commitments,
                counts.settingsSaved,
                "Preset applied. The simulator user's previous financial data was "
                + "replaced; the simulator user identity and all other users' "
                + "records were untouched.");
    }

    // --- Scenario: Healthy Finances ---
    // Two connected accounts with comfortable balances, one confirmed
    // monthly salary (future payday), three modest confirmed commitments,
    // a month of history and a healthy buffer --- Today shows a positive
    // DSS, Money a clear surplus, Check a working purchase evaluation.

    private void buildHealthy(Long simUserId, LocalDate today, StageCounts counts) {
        BankAccount primary = stage("accounts", counts, () ->
                bankAccountService.connect(simUserId, "Maybank", "Sim One",
                        "410001", "Savings Account", new BigDecimal("4800.00")));
        BankAccount savings = stage("accounts", counts, () ->
                bankAccountService.connect(simUserId, "CIMB", "Sim One",
                        "410002", "Current Account", new BigDecimal("2200.00")));

        // History: monthly salary credits + living expenses (past 30 days).
        stageTx("transactions", counts, () -> transactionService.createIncome(
                primary.getId(), "Acme Payroll", "Salary", new BigDecimal("4200.00"),
                today.minusDays(28)));
        stageTx("transactions", counts, () -> transactionService.createIncome(
                primary.getId(), "Acme Payroll", "Salary", new BigDecimal("4200.00"),
                today.minusDays(14)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                primary.getId(), "Grocery Mart", "Food", new BigDecimal("310.00"),
                today.minusDays(21)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                primary.getId(), "TNB Electricity", "Utilities", new BigDecimal("185.00"),
                today.minusDays(10)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                savings.getId(), "Foodpanda", "Food", new BigDecimal("96.50"),
                today.minusDays(6)));

        // Confirmed salary: future payday strictly after today.
        createConfirmedSalary("salary", counts, simUserId, primary,
                "Acme Payroll", new BigDecimal("4200.00"),
                SalaryDetection.PayFrequency.MONTHLY,
                today.minusDays(14), today.plusDays(16),
                SalaryDetection.IncomeType.SALARY,
                "Simulated salary from the Healthy Finances preset.");

        // Modest confirmed commitments.
        createConfirmedCommitment("commitments", counts, simUserId, primary,
                "Netflix", CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("55.00"), Frequency.MONTHLY,
                today.minusDays(10), today.plusDays(20));
        createConfirmedCommitment("commitments", counts, simUserId, primary,
                "TNB Electricity", CommitmentDetection.Category.UTILITIES,
                new BigDecimal("185.00"), Frequency.MONTHLY,
                today.minusDays(10), today.plusDays(19));
        createConfirmedCommitment("commitments", counts, simUserId, primary,
                "Grocery Mart Plan", CommitmentDetection.Category.OTHER,
                new BigDecimal("120.00"), Frequency.MONTHLY,
                today.minusDays(21), today.plusDays(9));

        saveSettings("settings", counts, simUserId, "500.00");
    }

    // --- Scenario: Low Balance Before Payday ---
    // Small balances, one confirmed salary a week away, several
    // commitments due before payday, a normal buffer --- the engine's
    // genuine DSS lands near zero/negative. Nothing is fabricated: the
    // records produce the pressure through the standard formulas.

    private void buildLowBalance(Long simUserId, LocalDate today, StageCounts counts) {
        BankAccount account = stage("accounts", counts, () ->
                bankAccountService.connect(simUserId, "Maybank", "Sim Tight",
                        "420001", "Savings Account", new BigDecimal("610.00")));

        stageTx("transactions", counts, () -> transactionService.createIncome(
                account.getId(), "Acme Payroll", "Salary", new BigDecimal("3200.00"),
                today.minusDays(15)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                account.getId(), "Rent Transfer", "Loans", new BigDecimal("2400.00"),
                today.minusDays(13)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                account.getId(), "Grocery Mart", "Food", new BigDecimal("180.00"),
                today.minusDays(9)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                account.getId(), "Fuel Stop", "Transport", new BigDecimal("60.00"),
                today.minusDays(5)));

        createConfirmedSalary("salary", counts, simUserId, account,
                "Acme Payroll", new BigDecimal("3200.00"),
                SalaryDetection.PayFrequency.MONTHLY,
                today.minusDays(15), today.plusDays(7),
                SalaryDetection.IncomeType.SALARY,
                "Simulated salary from the Low Balance preset.");

        // Commitments clustered before payday (days 2..6) --- they land
        // inside the engine's [today, payday) window.
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "Netflix", CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("55.00"), Frequency.MONTHLY,
                today.minusDays(10), today.plusDays(2));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "TNB Electricity", CommitmentDetection.Category.UTILITIES,
                new BigDecimal("180.00"), Frequency.MONTHLY,
                today.minusDays(10), today.plusDays(4));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "UniFi Broadband", CommitmentDetection.Category.UTILITIES,
                new BigDecimal("139.00"), Frequency.MONTHLY,
                today.minusDays(9), today.plusDays(5));

        saveSettings("settings", counts, simUserId, "300.00");
    }

    // --- Scenario: Multiple Income Sources ---
    // One confirmed SALARY (engine-eligible), a confirmed FREELANCE
    // record and a confirmed OTHER rental record --- the Income view shows
    // three distinguishable sources while Safe to Spend counts only the
    // salary, exactly per isEngineEligible.

    private void buildMultiIncome(Long simUserId, LocalDate today, StageCounts counts) {
        BankAccount primary = stage("accounts", counts, () ->
                bankAccountService.connect(simUserId, "Maybank", "Sim Multi",
                        "430001", "Savings Account", new BigDecimal("3000.00")));
        BankAccount side = stage("accounts", counts, () ->
                bankAccountService.connect(simUserId, "GXBank", "Sim Multi",
                        "430002", "Savings Account", new BigDecimal("1200.00")));

        stageTx("transactions", counts, () -> transactionService.createIncome(
                primary.getId(), "Acme Payroll", "Salary", new BigDecimal("3800.00"),
                today.minusDays(10)));
        stageTx("transactions", counts, () -> transactionService.createIncome(
                side.getId(), "Upwork Client", "Freelance", new BigDecimal("1450.00"),
                today.minusDays(17)));
        stageTx("transactions", counts, () -> transactionService.createIncome(
                side.getId(), "Rental Unit 12", "Rental", new BigDecimal("900.00"),
                today.minusDays(24)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                primary.getId(), "Grocery Mart", "Food", new BigDecimal("240.00"),
                today.minusDays(8)));
        // A transfer between the two accounts (Money excludes it).
        stageTx("transactions", counts, () -> transactionService.createTransfer(
                side.getId(), primary.getId(), new BigDecimal("500.00"),
                today.minusDays(6)));

        createConfirmedSalary("salary", counts, simUserId, primary,
                "Acme Payroll", new BigDecimal("3800.00"),
                SalaryDetection.PayFrequency.MONTHLY,
                today.minusDays(10), today.plusDays(20),
                SalaryDetection.IncomeType.SALARY,
                "Simulated salary from the Multiple Income preset.");
        createConfirmedSalary("salary", counts, simUserId, side,
                "Upwork Client", new BigDecimal("1450.00"),
                SalaryDetection.PayFrequency.MONTHLY,
                today.minusDays(17), today.plusDays(13),
                SalaryDetection.IncomeType.FREELANCE,
                "Simulated recurring freelance income (variable --- never "
                + "engine-eligible).");
        createConfirmedSalary("salary", counts, simUserId, side,
                "Rental Unit 12", new BigDecimal("900.00"),
                SalaryDetection.PayFrequency.MONTHLY,
                today.minusDays(24), today.plusDays(6),
                SalaryDetection.IncomeType.OTHER,
                "Simulated rental income (variable --- never engine-eligible).");

        createConfirmedCommitment("commitments", counts, simUserId, primary,
                "Netflix", CommitmentDetection.Category.SUBSCRIPTIONS,
                new BigDecimal("55.00"), Frequency.MONTHLY,
                today.minusDays(9), today.plusDays(21));

        saveSettings("settings", counts, simUserId, "400.00");
    }

    // --- Scenario: Commitment Pressure ---
    // Comfortable balance but five confirmed recurring obligations of
    // realistic sizes spread before payday --- the engine's C term takes a
    // real bite out of DSS and the Check purchase safety margins.

    private void buildCommitmentPressure(Long simUserId, LocalDate today, StageCounts counts) {
        BankAccount account = stage("accounts", counts, () ->
                bankAccountService.connect(simUserId, "CIMB", "Sim Pressure",
                        "440001", "Current Account", new BigDecimal("5600.00")));

        stageTx("transactions", counts, () -> transactionService.createIncome(
                account.getId(), "Acme Payroll", "Salary", new BigDecimal("4600.00"),
                today.minusDays(12)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                account.getId(), "Grocery Mart", "Food", new BigDecimal("280.00"),
                today.minusDays(11)));

        createConfirmedSalary("salary", counts, simUserId, account,
                "Acme Payroll", new BigDecimal("4600.00"),
                SalaryDetection.PayFrequency.MONTHLY,
                today.minusDays(12), today.plusDays(18),
                SalaryDetection.IncomeType.SALARY,
                "Simulated salary from the Commitment Pressure preset.");

        createConfirmedCommitment("commitments", counts, simUserId, account,
                "Car Loan Repayment", CommitmentDetection.Category.LOANS,
                new BigDecimal("950.00"), Frequency.MONTHLY,
                today.minusDays(12), today.plusDays(8));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "SPayLater", CommitmentDetection.Category.BNPL,
                new BigDecimal("480.00"), Frequency.MONTHLY,
                today.minusDays(12), today.plusDays(11));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "TNB Electricity", CommitmentDetection.Category.UTILITIES,
                new BigDecimal("190.00"), Frequency.MONTHLY,
                today.minusDays(12), today.plusDays(6));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "UniFi Broadband", CommitmentDetection.Category.UTILITIES,
                new BigDecimal("139.00"), Frequency.MONTHLY,
                today.minusDays(12), today.plusDays(13));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "Insurance Plan", CommitmentDetection.Category.INSURANCE,
                new BigDecimal("260.00"), Frequency.MONTHLY,
                today.minusDays(12), today.plusDays(4));

        saveSettings("settings", counts, simUserId, "350.00");
    }

    // --- Scenario: Clustered Repayment Dates ---
    // Four confirmed obligations due within the same few days, right
    // before payday --- a genuine cash-flow squeeze. This preset creates
    // the DATA only; no collision detection exists or is implied.

    private void buildClustered(Long simUserId, LocalDate today, StageCounts counts) {
        BankAccount account = stage("accounts", counts, () ->
                bankAccountService.connect(simUserId, "Maybank", "Sim Cluster",
                        "450001", "Savings Account", new BigDecimal("3800.00")));

        stageTx("transactions", counts, () -> transactionService.createIncome(
                account.getId(), "Acme Payroll", "Salary", new BigDecimal("4000.00"),
                today.minusDays(16)));
        stageTx("transactions", counts, () -> transactionService.createExpense(
                account.getId(), "Grocery Mart", "Food", new BigDecimal("220.00"),
                today.minusDays(7)));

        createConfirmedSalary("salary", counts, simUserId, account,
                "Acme Payroll", new BigDecimal("4000.00"),
                SalaryDetection.PayFrequency.MONTHLY,
                today.minusDays(16), today.plusDays(9),
                SalaryDetection.IncomeType.SALARY,
                "Simulated salary from the Clustered Repayment preset.");

        // All four due days 5-8 --- tightly clustered before the payday.
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "Car Loan Repayment", CommitmentDetection.Category.LOANS,
                new BigDecimal("850.00"), Frequency.MONTHLY,
                today.minusDays(16), today.plusDays(5));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "SPayLater", CommitmentDetection.Category.BNPL,
                new BigDecimal("450.00"), Frequency.MONTHLY,
                today.minusDays(16), today.plusDays(6));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "Maybank Card Bill", CommitmentDetection.Category.CREDIT_CARDS,
                new BigDecimal("620.00"), Frequency.MONTHLY,
                today.minusDays(16), today.plusDays(7));
        createConfirmedCommitment("commitments", counts, simUserId, account,
                "Insurance Plan", CommitmentDetection.Category.INSURANCE,
                new BigDecimal("310.00"), Frequency.MONTHLY,
                today.minusDays(16), today.plusDays(8));

        saveSettings("settings", counts, simUserId, "400.00");
    }

    // --- Shared stage helpers (counting + honest failure) ---

    /** Mutable per-stage counters --- plain fields, no collections. */
    private static final class StageCounts {
        int accounts;
        int transactions;
        int salaryDetections;
        int salaryConfirmed;
        int commitments;
        boolean settingsSaved;
    }

    /** Named-stage failure carrying the completed counts. */
    private static final class PresetFailure extends RuntimeException {
        final PresetResult result;

        PresetFailure(PresetResult result) {
            super(result.message());
            this.result = result;
        }
    }

    private interface StageOperation<T> {
        T run();
    }

    private <T> T stage(String stageName, StageCounts counts, StageOperation<T> operation) {
        try {
            T value = operation.run();
            if (value != null) {
                counts.accounts++;
            }
            return value;
        } catch (RuntimeException e) {
            throw presetFailure(stageName, counts, e);
        }
    }

    private void stageTx(String stageName, StageCounts counts, StageOperation<?> operation) {
        try {
            operation.run();
            counts.transactions++;
        } catch (RuntimeException e) {
            throw presetFailure(stageName, counts, e);
        }
    }

    private PresetFailure presetFailure(String stageName, StageCounts counts, Exception cause) {
        log.error("Preset stage '{}' failed: {}", stageName, cause.getMessage());
        return new PresetFailure(new PresetResult(
                false, stageName, counts.accounts, counts.transactions,
                counts.salaryDetections, counts.salaryConfirmed, counts.commitments,
                counts.settingsSaved,
                "Preset failed at stage '" + stageName + "': "
                + (cause.getMessage() == null ? "unexpected error" : cause.getMessage())
                + ". Completed stages so far are counted above. There is no "
                + "automatic rollback: run Reset Simulator, then apply the "
                + "preset again. Other users' records were not touched."));
    }

    /**
     * Creates a PENDING salary detection and confirms it through the
     * service-level validation chain shared with the normal API
     * (duplicate employer, MAX-3 SALARY). FREELANCE/OTHER records pass
     * the same confirm path (only the MAX-3 cap is SALARY-scoped).
     */
    private void createConfirmedSalary(String stageName, StageCounts counts,
                                       Long simUserId, BankAccount account,
                                       String employer, BigDecimal amount,
                                       SalaryDetection.PayFrequency frequency,
                                       LocalDate lastReceived, LocalDate nextPayday,
                                       SalaryDetection.IncomeType incomeType,
                                       String explanation) {
        try {
            SalaryDetection detection = salaryStore.save(new SalaryDetection(
                    account, employer, amount, frequency,
                    lastReceived, nextPayday, explanation, 100,
                    new long[0], 0, "",
                    SalaryDetection.Status.PENDING_CONFIRMATION,
                    incomeType));
            counts.salaryDetections++;
            salaryService.confirm(simUserId, detection);
            counts.salaryConfirmed++;
        } catch (RuntimeException e) {
            throw presetFailure(stageName, counts, e);
        }
    }

    /**
     * Creates a PENDING commitment detection and confirms it through the
     * existing CommitmentService.confirm --- the identical business rules
     * the normal confirmation API applies (status, duplicate merchant).
     */
    private void createConfirmedCommitment(String stageName, StageCounts counts,
                                           Long simUserId, BankAccount account,
                                           String merchant,
                                           CommitmentDetection.Category category,
                                           BigDecimal amount, Frequency frequency,
                                           LocalDate lastDetected, LocalDate nextDue) {
        try {
            CommitmentDetection detection = commitmentDetectionStore.save(
                    new CommitmentDetection(
                            account, merchant, category, amount, frequency,
                            lastDetected, nextDue,
                            "Simulated recurring obligation from a scenario preset.",
                            100, new long[0], 0,
                            CommitmentDetection.Status.PENDING_CONFIRMATION));
            Commitment commitment = commitmentService.confirm(simUserId, detection.getId());
            if (commitment != null) {
                counts.commitments++;
            }
        } catch (RuntimeException e) {
            throw presetFailure(stageName, counts, e);
        }
    }

    private void saveSettings(String stageName, StageCounts counts, Long simUserId,
                              String buffer) {
        try {
            settings.save(new UserSettings(simUserId,
                    new BigDecimal(buffer)));
            counts.settingsSaved = true;
        } catch (RuntimeException e) {
            throw presetFailure(stageName, counts, e);
        }
    }
}
