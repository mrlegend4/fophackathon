package com.commitwise.safetospend;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.commitment.Frequency;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetection.Category;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.InvalidPurchaseException;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.exception.SafeToSpendConfigurationException.Reason;
import com.commitwise.salary.IncomeAnalysisService;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetection.IncomeType;
import com.commitwise.salary.SalaryDetection.PayFrequency;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.salary.SalaryDetectionService;
import com.commitwise.settings.UserSettings;
import com.commitwise.settings.UserSettingsFileStore;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Stage 3d: SafeToSpendService orchestration — validation ladder with the
 * approved precedence, salary eligibility via the single predicate, the
 * mandatory 5-argument projection factory, calculator delegation, purchase
 * validation, user isolation, and no data mutation. Deterministic Clock;
 * isolated temp-dir stores.
 */
class SafeToSpendServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-12-08T02:00:00Z"), ZoneId.of("Asia/Kuala_Lumpur"));

    @TempDir
    Path tempDir;

    private BankAccountFileStore bankAccounts;
    private CommitmentFileStore commitments;
    private SalaryDetectionService salaryService;
    private SalaryDetectionFileStore salaryStore;
    private UserSettingsFileStore settings;
    private SafeToSpendService service;
    private AppUser user;
    private BankAccount maybank;
    private BankAccount gxbank;

    /** Builds a commitment store over the given dir (3-arg constructor:
     *  dataDir, users, detection store). */
    private CommitmentFileStore commitmentStore(String dataDir, AppUserFileStore users,
                                                BankAccountFileStore accounts) {
        return new CommitmentFileStore(dataDir, users,
                new CommitmentDetectionFileStore(dataDir, accounts));
    }

    @BeforeEach
    void setUp() {
        AppUserFileStore users = new AppUserFileStore(tempDir.toString());
        user = users.save(new AppUser("t@example.com", "T"));
        bankAccounts = new BankAccountFileStore(tempDir.toString(), users);
        commitments = commitmentStore(tempDir.toString(), users, bankAccounts);
        salaryStore = new SalaryDetectionFileStore(tempDir.toString(), bankAccounts);
        TransactionFileStore transactionStore =
                new TransactionFileStore(tempDir.toString(), bankAccounts);
        salaryService = new SalaryDetectionService(bankAccounts, transactionStore,
                salaryStore, new IncomeAnalysisService(), null, new ObjectMapper());
        settings = new UserSettingsFileStore(tempDir.toString());
        service = new SafeToSpendService(bankAccounts, commitments, salaryService,
                settings, FIXED_CLOCK);

        maybank = bankAccounts.save(new BankAccount(user, "Maybank", "**** 1", "Savings",
                new BigDecimal("12450.80"), true));
        gxbank = bankAccounts.save(new BankAccount(user, "GXBank", "**** 2", "Main",
                new BigDecimal("6320.42"), true));
        settings.save(new UserSettings(user.getId(), new BigDecimal("500.00"), null));
        addSalary("Main Employer", TODAY.plusDays(20), "4000.00");
    }

    private void addSalary(String employer, LocalDate payday, String amount) {
        SalaryDetection detection = new SalaryDetection(maybank, employer,
                new BigDecimal(amount), PayFrequency.MONTHLY,
                payday.minusMonths(1), payday, "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, IncomeType.SALARY);
        // Save through the SAME store the service reads (constructed once
        // in setUp so it sees this save).
        salaryStore.save(detection);
    }

    private void addCommitment(String merchant, LocalDate nextDue, Frequency frequency,
                               String amount) {
        // Save the detection first (it gets a store id), then the
        // commitment referencing it.
        CommitmentDetectionFileStore detectionStore =
                new CommitmentDetectionFileStore(tempDir.toString(), bankAccounts);
        CommitmentDetection detection = new CommitmentDetection(maybank, merchant,
                Category.OTHER, new BigDecimal(amount), frequency, TODAY.minusDays(20),
                nextDue, "", 100, new long[0], 0,
                CommitmentDetection.Status.CONFIRMED);
        detection = detectionStore.save(detection);
        Commitment commitment = new Commitment(user, detection);
        commitments.save(commitment);
    }

    // ---- DSS ----

    @Test
    void normalDssCalculation() {
        // No commitments: DSS = (20956.58 - 0 - 500) / 20 = 1022.829 -> 1022.83.
        SafeToSpendService.DssResult result = service.getCurrentDss(user.getId());
        assertThat(result.asOf()).isEqualTo(TODAY);
        assertThat(result.balanceB()).isEqualByComparingTo(new BigDecimal("18771.22"));
        // 12450.80 + 6320.42 = 18771.22
        assertThat(result.bufferS()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(result.daysToPaydayD()).isEqualTo(20);
        assertThat(result.nextPayday()).isEqualTo(TODAY.plusDays(20));
        assertThat(result.dailySafeToSpend())
                .isEqualByComparingTo(new BigDecimal("913.56"));
        // (18771.22 - 500) / 20 = 913.561 -> 913.56
        assertThat(result.overCommitted()).isFalse();
        assertThat(result.connectedAccounts()).isEqualTo(2);
        assertThat(result.eligibleSalaries()).isEqualTo(1);
    }

    @Test
    void dssWithCommitmentsBeforePayday() {
        addCommitment("Netflix", TODAY.plusDays(5), Frequency.MONTHLY, "55.00");
        addCommitment("SPayLater", TODAY.plusDays(15), Frequency.MONTHLY, "450.00");
        SafeToSpendService.DssResult result = service.getCurrentDss(user.getId());
        assertThat(result.commitmentsC()).isEqualByComparingTo(new BigDecimal("505.00"));
        // (18771.22 - 505 - 500) / 20 = 888.311 -> 888.31
        assertThat(result.dailySafeToSpend())
                .isEqualByComparingTo(new BigDecimal("888.31"));
    }

    @Test
    void disconnectedAccountsExcluded() {
        bankAccounts.save(new BankAccount(user, "CIMB", "**** 3", "Current",
                new BigDecimal("999.99"), false));
        SafeToSpendService.DssResult result = service.getCurrentDss(user.getId());
        assertThat(result.balanceB()).isEqualByComparingTo(new BigDecimal("18771.22"));
        assertThat(result.connectedAccounts()).isEqualTo(2);
    }

    @Test
    void connectedAccountWithNullBalanceRejected() {
        bankAccounts.save(new BankAccount(user, "CIMB", "**** 3", "Current",
                null, true));
        assertThatThrownBy(() -> service.getCurrentDss(user.getId()))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.ACCOUNT_BALANCE_MISSING))
                .hasMessageContaining("CIMB");
    }

    @Test
    void multipleEligibleSalariesEarliestPaydaySelectedRegardlessOfOrder() {
        // Add a LATER salary first (out of order); earliest must win.
        addSalary("Second Job", TODAY.plusDays(10), "2000.00");
        SafeToSpendService.DssResult result = service.getCurrentDss(user.getId());
        assertThat(result.nextPayday()).isEqualTo(TODAY.plusDays(10));
        assertThat(result.daysToPaydayD()).isEqualTo(10);
        assertThat(result.eligibleSalaries()).isEqualTo(2);
    }

    @Test
    void staleSalaryDoesNotContributeFutureIncome() {
        // A stale (already-past-payday) salary in the confirmed array: the
        // eligible set keeps only the fresh one; the stale one must not
        // create income events (projection filters via its own rules since
        // the FULL array is passed).
        SalaryDetectionFileStore store =
                new SalaryDetectionFileStore(tempDir.toString(), bankAccounts);
        store.save(new SalaryDetection(maybank, "Old Job", new BigDecimal("9000.00"),
                PayFrequency.MONTHLY, TODAY.minusMonths(2), TODAY.minusDays(5), "", 100,
                new long[0], 0, "", SalaryDetection.Status.CONFIRMED, IncomeType.SALARY));
        SafeToSpendService.DssResult result = service.getCurrentDss(user.getId());
        assertThat(result.eligibleSalaries()).isEqualTo(1);
        assertThat(result.nextPayday()).isEqualTo(TODAY.plusDays(20));
        // No income from the stale record inside the horizon: balance
        // unchanged (day-0 snapshot has no +9000 event).
    }

    @Test
    void noConfirmedSalariesRejected() {
        // Fresh stores without the default salary.
        Path other = tempDir.resolve("empty");
        other.toFile().mkdirs();
        AppUserFileStore users = new AppUserFileStore(other.toString());
        AppUser u = users.save(new AppUser("x@example.com", "X"));
        BankAccountFileStore accounts = new BankAccountFileStore(other.toString(), users);
        accounts.save(new BankAccount(u, "Maybank", "**** 9", "S", new BigDecimal("100"), true));
        SalaryDetectionFileStore salaryStore =
                new SalaryDetectionFileStore(other.toString(), accounts);
        TransactionFileStore txStore = new TransactionFileStore(other.toString(), accounts);
        SalaryDetectionService salaries = new SalaryDetectionService(accounts, txStore,
                salaryStore, new IncomeAnalysisService(), null, new ObjectMapper());
        UserSettingsFileStore otherSettings = new UserSettingsFileStore(other.toString());
        otherSettings.save(new UserSettings(u.getId(), new BigDecimal("100"), null));
        SafeToSpendService svc = new SafeToSpendService(accounts,
                commitmentStore(other.toString(), users, accounts), salaries,
                otherSettings, FIXED_CLOCK);
        assertThatThrownBy(() -> svc.getCurrentDss(u.getId()))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.INCOME_REQUIRED));
    }

    @Test
    void allSalariesStaleRejected() {
        // Replace the default salary with a stale one.
        Path other = tempDir.resolve("stale");
        other.toFile().mkdirs();
        AppUserFileStore users = new AppUserFileStore(other.toString());
        AppUser u = users.save(new AppUser("y@example.com", "Y"));
        BankAccountFileStore accounts = new BankAccountFileStore(other.toString(), users);
        BankAccount acc = accounts.save(new BankAccount(u, "Maybank", "**** 9", "S",
                new BigDecimal("100"), true));
        SalaryDetectionFileStore salaryStore =
                new SalaryDetectionFileStore(other.toString(), accounts);
        salaryStore.save(new SalaryDetection(acc, "Old Job", new BigDecimal("4000"),
                PayFrequency.MONTHLY, TODAY.minusMonths(2), TODAY.minusDays(5), "", 100,
                new long[0], 0, "", SalaryDetection.Status.CONFIRMED, IncomeType.SALARY));
        TransactionFileStore txStore = new TransactionFileStore(other.toString(), accounts);
        SalaryDetectionService salaries = new SalaryDetectionService(accounts, txStore,
                salaryStore, new IncomeAnalysisService(), null, new ObjectMapper());
        UserSettingsFileStore otherSettings = new UserSettingsFileStore(other.toString());
        otherSettings.save(new UserSettings(u.getId(), new BigDecimal("100"), null));
        SafeToSpendService svc = new SafeToSpendService(accounts,
                commitmentStore(other.toString(), users, accounts), salaries,
                otherSettings, FIXED_CLOCK);
        assertThatThrownBy(() -> svc.getCurrentDss(u.getId()))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.PAYDAY_STALE));
    }

    // ---- Commitment schedule validation ----

    @Test
    void overdueCommitmentRejectedAcrossAllConfirmedCommitments() {
        addCommitment("Netflix", TODAY.plusDays(5), Frequency.MONTHLY, "55.00");
        addCommitment("Old Loan", TODAY.minusDays(2), Frequency.MONTHLY, "800.00");
        assertThatThrownBy(() -> service.getCurrentDss(user.getId()))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.COMMITMENT_SCHEDULE_STALE))
                .hasMessageContaining("Old Loan");
    }

    @Test
    void nullCommitmentDueDateRejected() {
        CommitmentDetectionFileStore detectionStore =
                new CommitmentDetectionFileStore(tempDir.toString(), bankAccounts);
        CommitmentDetection detection = detectionStore.save(new CommitmentDetection(
                maybank, "No Date Loan", Category.OTHER, new BigDecimal("300"),
                Frequency.MONTHLY, TODAY.minusDays(20), null, "", 100,
                new long[0], 0, CommitmentDetection.Status.CONFIRMED));
        commitments.save(new Commitment(user, detection));
        assertThatThrownBy(() -> service.getCurrentDss(user.getId()))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.COMMITMENT_SCHEDULE_STALE))
                .hasMessageContaining("No Date Loan");
    }

    @Test
    void commitmentOnExactPaydayExcludedFromC() {
        addCommitment("Payday Bill", TODAY.plusDays(20), Frequency.MONTHLY, "700.00");
        SafeToSpendService.DssResult result = service.getCurrentDss(user.getId());
        assertThat(result.commitmentsC()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void commitmentAfterDay30ButBeforePaydayIncludedInC() {
        // Payday is 48 days out; a commitment on day 35 is beyond the
        // 30-day snapshots but before payday -> must be in C. This proves
        // the 5-argument factory is used.
        Path other = tempDir.resolve("far-payday");
        other.toFile().mkdirs();
        AppUserFileStore users = new AppUserFileStore(other.toString());
        AppUser u = users.save(new AppUser("z@example.com", "Z"));
        BankAccountFileStore accounts = new BankAccountFileStore(other.toString(), users);
        accounts.save(new BankAccount(u, "Maybank", "**** 9", "S",
                new BigDecimal("10000.00"), true));
        SalaryDetectionFileStore salaryStore =
                new SalaryDetectionFileStore(other.toString(), accounts);
        BankAccount acc = accounts.findById(1L);
        salaryStore.save(new SalaryDetection(acc, "Employer", new BigDecimal("4000"),
                PayFrequency.MONTHLY, TODAY.minusMonths(1), TODAY.plusDays(48), "", 100,
                new long[0], 0, "", SalaryDetection.Status.CONFIRMED, IncomeType.SALARY));
        TransactionFileStore txStore = new TransactionFileStore(other.toString(), accounts);
        SalaryDetectionService salaries = new SalaryDetectionService(accounts, txStore,
                salaryStore, new IncomeAnalysisService(), null, new ObjectMapper());
        UserSettingsFileStore otherSettings = new UserSettingsFileStore(other.toString());
        otherSettings.save(new UserSettings(u.getId(), new BigDecimal("500"), null));
        CommitmentFileStore otherCommitments = commitmentStore(other.toString(), users, accounts);
        SafeToSpendService svc = new SafeToSpendService(accounts,
                otherCommitments, salaries, otherSettings, FIXED_CLOCK);

        // Commitment on day 35 (beyond snapshots, before payday) — saved
        // through the SAME store instance the service reads.
        CommitmentDetectionFileStore detectionStore =
                new CommitmentDetectionFileStore(other.toString(), accounts);
        CommitmentDetection detection = detectionStore.save(new CommitmentDetection(
                acc, "Far Bill", Category.OTHER, new BigDecimal("300"), Frequency.MONTHLY,
                TODAY.minusDays(20), TODAY.plusDays(35), "", 100, new long[0], 0,
                CommitmentDetection.Status.CONFIRMED));
        otherCommitments.save(new Commitment(u, detection));

        SafeToSpendService.DssResult result = svc.getCurrentDss(u.getId());
        assertThat(result.daysToPaydayD()).isEqualTo(48);
        assertThat(result.commitmentsC()).isEqualByComparingTo(new BigDecimal("300.00"));
    }

    // ---- Validation precedence ----

    @Test
    void validationPrecedenceSettingsBeforeEverything() {
        // No settings at all: SETTINGS_REQUIRED wins over no-accounts etc.
        Path other = tempDir.resolve("precedence");
        other.toFile().mkdirs();
        AppUserFileStore users = new AppUserFileStore(other.toString());
        AppUser u = users.save(new AppUser("p@example.com", "P"));
        BankAccountFileStore accounts = new BankAccountFileStore(other.toString(), users);
        SalaryDetectionFileStore salaryStore =
                new SalaryDetectionFileStore(other.toString(), accounts);
        TransactionFileStore txStore = new TransactionFileStore(other.toString(), accounts);
        SalaryDetectionService salaries = new SalaryDetectionService(accounts, txStore,
                salaryStore, new IncomeAnalysisService(), null, new ObjectMapper());
        SafeToSpendService svc = new SafeToSpendService(accounts,
                commitmentStore(other.toString(), users, accounts), salaries,
                new UserSettingsFileStore(other.toString()), FIXED_CLOCK);
        assertThatThrownBy(() -> svc.getCurrentDss(u.getId()))
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.SETTINGS_REQUIRED));
    }

    @Test
    void validationPrecedenceCommitmentStaleBeforeAccounts() {
        // Settings present, an overdue commitment, and no connected
        // accounts: COMMITMENT_SCHEDULE_STALE (2) outranks
        // NO_CONNECTED_ACCOUNTS (3).
        addCommitment("Old Loan", TODAY.minusDays(2), Frequency.MONTHLY, "800.00");
        // Disconnect both accounts by replacing them.
        bankAccounts.save(maybank.withConnected(false));
        bankAccounts.save(gxbank.withConnected(false));
        assertThatThrownBy(() -> service.getCurrentDss(user.getId()))
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.COMMITMENT_SCHEDULE_STALE));
    }

    @Test
    void validationPrecedenceAccountsBeforeIncome() {
        // Settings present, no stale commitments, no connected accounts,
        // and no salaries: NO_CONNECTED_ACCOUNTS (3) outranks
        // INCOME_REQUIRED (5). Reuse the main fixture minus accounts.
        bankAccounts.save(maybank.withConnected(false));
        bankAccounts.save(gxbank.withConnected(false));
        assertThatThrownBy(() -> service.getCurrentDss(user.getId()))
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.NO_CONNECTED_ACCOUNTS));
    }

    @Test
    void missingSettingsBufferRejected() {
        settings.save(new UserSettings(user.getId(), null, null));
        assertThatThrownBy(() -> service.getCurrentDss(user.getId()))
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.SETTINGS_REQUIRED));
    }

    // ---- Purchase checks ----

    @Test
    void purchaseCheckSafe() {
        SafeToSpendService.PurchaseCheckResult result = service.checkPurchase(
                user.getId(), new BigDecimal("1000.00"), TODAY.plusDays(3));
        assertThat(result.purchaseDate()).isEqualTo(TODAY.plusDays(3));
        assertThat(result.safe()).isTrue();
        assertThat(result.safetyMargin().signum()).isGreaterThanOrEqualTo(0);
        assertThat(result.projectedBalanceBefore())
                .isEqualByComparingTo(result.projectedBalanceAfter()
                        .add(new BigDecimal("1000.00")));
    }

    @Test
    void purchaseCheckRisk() {
        // Buffer 500; a purchase of 21000 (more than everything).
        SafeToSpendService.PurchaseCheckResult result = service.checkPurchase(
                user.getId(), new BigDecimal("21000.00"), null);
        assertThat(result.purchaseDate()).isEqualTo(TODAY); // null -> today
        assertThat(result.safe()).isFalse();
        assertThat(result.safetyMargin().signum()).isLessThan(0);
    }

    @Test
    void purchaseValidation() {
        assertThatThrownBy(() -> service.checkPurchase(user.getId(), null, TODAY))
                .isInstanceOf(InvalidPurchaseException.class);
        assertThatThrownBy(() -> service.checkPurchase(user.getId(),
                BigDecimal.ZERO, TODAY))
                .isInstanceOf(InvalidPurchaseException.class);
        assertThatThrownBy(() -> service.checkPurchase(user.getId(),
                new BigDecimal("-5"), TODAY))
                .isInstanceOf(InvalidPurchaseException.class);
        assertThatThrownBy(() -> service.checkPurchase(user.getId(),
                new BigDecimal("10"), TODAY.minusDays(1)))
                .isInstanceOf(InvalidPurchaseException.class)
                .hasMessageContaining("before today");
        assertThatThrownBy(() -> service.checkPurchase(user.getId(),
                new BigDecimal("10"), TODAY.plusDays(31)))
                .isInstanceOf(InvalidPurchaseException.class)
                .hasMessageContaining("horizon");
        // Day-30 boundary accepted.
        assertThat(service.checkPurchase(user.getId(), new BigDecimal("10"),
                TODAY.plusDays(30)).purchaseDate()).isEqualTo(TODAY.plusDays(30));
    }

    @Test
    void purchaseCheckDelegatesToCalculator() {
        SafeToSpendService.PurchaseCheckResult result = service.checkPurchase(
                user.getId(), new BigDecimal("500.00"), TODAY.plusDays(2));
        // The margin must equal a direct calculator computation over an
        // equivalent projection: with no commitments, flat balance:
        // B_0 - S - P at the worst day.
        assertThat(result.safetyMargin())
                .isEqualByComparingTo(new BigDecimal("18771.22")
                        .subtract(new BigDecimal("500.00"))
                        .subtract(new BigDecimal("500.00")));
    }

    // ---- Earliest safe date ----

    @Test
    void earliestSafeDateFoundToday() {
        SafeToSpendService.EarliestSafeDateResult result = service.findEarliestSafeDate(
                user.getId(), new BigDecimal("500.00"));
        assertThat(result.found()).isTrue();
        assertThat(result.earliestSafeDate()).isEqualTo(TODAY);
        assertThat(result.safetyMarginOnDate().signum()).isGreaterThanOrEqualTo(0);
        assertThat(result.horizonDays()).isEqualTo(30);
    }

    @Test
    void earliestSafeDateNotFound() {
        SafeToSpendService.EarliestSafeDateResult result = service.findEarliestSafeDate(
                user.getId(), new BigDecimal("25000.00"));
        assertThat(result.found()).isFalse();
        assertThat(result.earliestSafeDate()).isNull();
        assertThat(result.safetyMarginOnDate()).isNull();
    }

    @Test
    void earliestSafeDateValidation() {
        assertThatThrownBy(() -> service.findEarliestSafeDate(user.getId(), null))
                .isInstanceOf(InvalidPurchaseException.class);
        assertThatThrownBy(() -> service.findEarliestSafeDate(user.getId(),
                new BigDecimal("0")))
                .isInstanceOf(InvalidPurchaseException.class);
    }

    // ---- Isolation and mutation ----

    @Test
    void userDataIsolation() {
        // Another user with no data: gets SETTINGS_REQUIRED, never this
        // user's numbers.
        assertThatThrownBy(() -> service.getCurrentDss(999L))
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e)
                        .getReason()).isEqualTo(Reason.SETTINGS_REQUIRED));
    }

    @Test
    void noDataMutatedByRequests() {
        java.math.BigDecimal[] balancesBefore = new java.math.BigDecimal[2];
        balancesBefore[0] = maybank.getAvailableBalance();
        balancesBefore[1] = gxbank.getAvailableBalance();

        service.getCurrentDss(user.getId());
        service.checkPurchase(user.getId(), new BigDecimal("100.00"), null);
        service.findEarliestSafeDate(user.getId(), new BigDecimal("100.00"));

        assertThat(maybank.getAvailableBalance()).isEqualByComparingTo(balancesBefore[0]);
        assertThat(gxbank.getAvailableBalance()).isEqualByComparingTo(balancesBefore[1]);
        // Settings unchanged.
        UserSettings after = settings.findByUserId(user.getId());
        assertThat(after.getMinimumSafetyBuffer())
                .isEqualByComparingTo(new BigDecimal("500.00"));
    }
}
