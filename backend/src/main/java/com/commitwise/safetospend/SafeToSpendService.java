package com.commitwise.safetospend;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.exception.InvalidPurchaseException;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.exception.SafeToSpendConfigurationException.Reason;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetectionService;
import com.commitwise.settings.UserSettings;
import com.commitwise.settings.UserSettingsFileStore;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Safe to Spend engine orchestration: resolves today once per request,
 * loads user-scoped data, runs the validation ladder, selects the earliest
 * eligible salary payday, and builds ONE BalanceProjection per request
 * (via the mandatory 5-argument factory) shared by all three formulas.
 * All formula arithmetic is delegated to the calculators — the service
 * never duplicates them. Read-only by design: no persisted or projected
 * data is ever mutated, including during purchase simulations.
 */
@Service
public class SafeToSpendService {

    private final BankAccountFileStore bankAccounts;
    private final CommitmentFileStore commitments;
    private final SalaryDetectionService salaryService;
    private final UserSettingsFileStore userSettings;
    private final Clock clock;

    public SafeToSpendService(
            BankAccountFileStore bankAccounts,
            CommitmentFileStore commitments,
            SalaryDetectionService salaryService,
            UserSettingsFileStore userSettings,
            Clock clock) {
        this.bankAccounts = bankAccounts;
        this.commitments = commitments;
        this.salaryService = salaryService;
        this.userSettings = userSettings;
        this.clock = clock;
    }

    // --- Result records (service-layer; mapped to API DTOs in a later stage) ---

    public record DssResult(
            LocalDate asOf,
            BigDecimal balanceB,
            BigDecimal commitmentsC,
            BigDecimal bufferS,
            long daysToPaydayD,
            LocalDate nextPayday,
            BigDecimal expectedIncomeOnNextPayday,
            BigDecimal dailySafeToSpend,
            boolean overCommitted,
            int connectedAccounts,
            int eligibleSalaries) {
    }

    public record PurchaseCheckResult(
            LocalDate asOf,
            BigDecimal amount,
            LocalDate purchaseDate,
            BigDecimal projectedBalanceBefore,
            BigDecimal projectedBalanceAfter,
            BigDecimal safetyMargin,
            boolean safe) {
    }

    public record EarliestSafeDateResult(
            LocalDate asOf,
            BigDecimal amount,
            boolean found,
            LocalDate earliestSafeDate,
            BigDecimal safetyMarginOnDate,
            int horizonDays) {
    }

    // --- Public API ---

    /** Formula 1: the current Daily Safe to Spend for the user. */
    public DssResult getCurrentDss(Long userId) {
        EngineContext ctx = buildContext(userId);
        BigDecimal balanceB = ctx.projection.startingBalance();
        BigDecimal commitmentsC = ctx.projection.commitmentTotalBefore(ctx.nextPayday);
        BigDecimal bufferS = ctx.settings.getMinimumSafetyBuffer();
        long daysToPaydayD = ChronoUnit.DAYS.between(ctx.today, ctx.nextPayday);
        BigDecimal dss = DailySafeToSpendCalculator.dss(balanceB, commitmentsC,
                bufferS, daysToPaydayD);
        boolean overCommitted = DailySafeToSpendCalculator.overCommitted(
                balanceB, commitmentsC, bufferS);
        return new DssResult(ctx.today, balanceB, commitmentsC, bufferS,
                daysToPaydayD, ctx.nextPayday, expectedIncomeOnPayday(ctx),
                dss, overCommitted,
                ctx.connectedAccountCount, ctx.eligibleSalaryCount);
    }

    /**
     * Sum of eligible salary amounts whose payday equals the engine's
     * chosen next payday — the income expected on that date. Derived
     * from the SAME eligibility-filtered array the engine selected the
     * payday from; presentation-only data for the Today page, never an
     * input to any formula. Null when the payday is null (defensive;
     * the context never has a null payday).
     */
    private BigDecimal expectedIncomeOnPayday(EngineContext ctx) {
        if (ctx.nextPayday == null) {
            return null;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < ctx.eligibleSalaryCount; i++) {
            if (ctx.eligibleSalaries[i].getNextPayday().equals(ctx.nextPayday)) {
                total = total.add(ctx.eligibleSalaries[i].getAmount());
            }
        }
        return total;
    }

    /** Formula 2: the purchase safety margin and verdict. */
    public PurchaseCheckResult checkPurchase(Long userId, BigDecimal amount,
                                             LocalDate purchaseDate) {
        EngineContext ctx = buildContext(userId);
        validatePurchaseRequest(ctx.today, amount, purchaseDate);
        LocalDate date = purchaseDate == null ? ctx.today : purchaseDate;
        int purchaseDay = (int) ChronoUnit.DAYS.between(ctx.today, date);
        BigDecimal before = ctx.projection.balanceOnDay(purchaseDay);
        BigDecimal margin = PurchaseSafetyCalculator.safetyMargin(
                ctx.projection, ctx.settings.getMinimumSafetyBuffer(), amount, purchaseDay);
        return new PurchaseCheckResult(ctx.today, amount, date, before,
                before.subtract(amount), margin, margin.signum() >= 0);
    }

    /** Formula 3: the earliest safe purchase date within the horizon. */
    public EarliestSafeDateResult findEarliestSafeDate(Long userId, BigDecimal amount) {
        EngineContext ctx = buildContext(userId);
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidPurchaseException(
                    "Purchase amount must be positive (got " + amount + ")");
        }
        int day = PurchaseSafetyCalculator.earliestSafeDay(
                ctx.projection, ctx.settings.getMinimumSafetyBuffer(), amount);
        boolean found = day >= 0;
        BigDecimal marginOnDate = found
                ? PurchaseSafetyCalculator.safetyMargin(
                        ctx.projection, ctx.settings.getMinimumSafetyBuffer(), amount, day)
                : null;
        return new EarliestSafeDateResult(ctx.today, amount, found,
                found ? ctx.projection.dateOf(day) : null, marginOnDate,
                BalanceProjection.HORIZON_DAYS);
    }

    // --- Orchestration ---

    /** Per-request engine context: everything the calculators need,
     *  with one projection shared by all formulas. */
    private static final class EngineContext {
        final LocalDate today;
        final UserSettings settings;
        final BalanceProjection projection;
        final LocalDate nextPayday;
        final SalaryDetection[] eligibleSalaries;
        final int eligibleSalaryCount;
        final int connectedAccountCount;

        EngineContext(LocalDate today, UserSettings settings, BalanceProjection projection,
                      LocalDate nextPayday, SalaryDetection[] eligibleSalaries,
                      int eligibleSalaryCount, int connectedAccountCount) {
            this.today = today;
            this.settings = settings;
            this.projection = projection;
            this.nextPayday = nextPayday;
            this.eligibleSalaries = eligibleSalaries;
            this.eligibleSalaryCount = eligibleSalaryCount;
            this.connectedAccountCount = connectedAccountCount;
        }
    }

    private EngineContext buildContext(Long userId) {
        // 1. Today resolves exactly once per request.
        LocalDate today = LocalDate.now(clock);

        // 2. User-scoped data.
        UserSettings settings = userSettings.findByUserId(userId);
        BankAccount[] accounts = bankAccounts.findByUserId(userId);
        Commitment[] commitmentList = commitments.findByUserIdOrderByNextDueDateAsc(userId);
        SalaryDetection[] confirmedSalaries = salaryService.findConfirmedSalaries(userId);

        // 3. Validation ladder (approved precedence).
        // 3.1 Settings: the minimum safety buffer must be configured.
        if (settings == null || settings.getMinimumSafetyBuffer() == null) {
            throw new SafeToSpendConfigurationException(Reason.SETTINGS_REQUIRED,
                    "A minimum safety buffer must be configured before Safe to Spend "
                    + "can be calculated.");
        }

        // 3.2 Commitment schedules across ALL confirmed commitments,
        // including ones outside the 30-day horizon: null or overdue
        // anchors block — never silently advanced, never assumed paid.
        for (int i = 0; i < commitmentList.length; i++) {
            Commitment commitment = commitmentList[i];
            LocalDate due = commitment.nextDueDate();
            if (due == null) {
                throw new SafeToSpendConfigurationException(Reason.COMMITMENT_SCHEDULE_STALE,
                        "Commitment " + commitment.getMerchant()
                        + " has no next due date; update its schedule to continue.");
            }
            if (due.isBefore(today)) {
                throw new SafeToSpendConfigurationException(Reason.COMMITMENT_SCHEDULE_STALE,
                        "Commitment " + commitment.getMerchant() + " has an overdue next "
                        + "due date (" + due + "); the payment status is unknown. Update "
                        + "its schedule to continue.");
            }
        }

        // 3.3 Connected accounts.
        int connectedCount = 0;
        for (int i = 0; i < accounts.length; i++) {
            if (accounts[i].isConnected()) {
                connectedCount++;
                if (accounts[i].getAvailableBalance() == null) {
                    throw new SafeToSpendConfigurationException(Reason.ACCOUNT_BALANCE_MISSING,
                            "Connected account " + accounts[i].getBankName() + " "
                            + accounts[i].getMaskedAccountNumber()
                            + " has no available balance configured.");
                }
            }
        }
        if (connectedCount == 0) {
            throw new SafeToSpendConfigurationException(Reason.NO_CONNECTED_ACCOUNTS,
                    "No connected bank accounts for this user.");
        }

        // 3.4/3.5 Salary eligibility: filter the FULL confirmed array with
        // the single predicate (never duplicating its rules).
        SalaryDetection[] eligible = new SalaryDetection[confirmedSalaries.length];
        int eligibleCount = 0;
        for (int i = 0; i < confirmedSalaries.length; i++) {
            if (confirmedSalaries[i].isEngineEligible(today)) {
                eligible[eligibleCount++] = confirmedSalaries[i];
            }
        }
        if (confirmedSalaries.length == 0) {
            throw new SafeToSpendConfigurationException(Reason.INCOME_REQUIRED,
                    "No confirmed salary record exists for this user.");
        }
        if (eligibleCount == 0) {
            throw new SafeToSpendConfigurationException(Reason.PAYDAY_STALE,
                    "Confirmed salary records exist but none has an eligible future "
                    + "payday; re-run salary detection to refresh payday information.");
        }

        // 4. Earliest eligible payday.
        LocalDate nextPayday = null;
        for (int i = 0; i < eligibleCount; i++) {
            LocalDate payday = eligible[i].getNextPayday();
            if (nextPayday == null || payday.isBefore(nextPayday)) {
                nextPayday = payday;
            }
        }

        // 5. One projection per request. The FULL confirmed salary array is
        // passed — BalanceProjection retains responsibility for applying
        // its own eligibility rules to salary events. 5-argument factory:
        // commitment occurrences expand through the payday window.
        BalanceProjection projection = BalanceProjection.of(today, accounts, commitmentList,
                confirmedSalaries, nextPayday);

        return new EngineContext(today, settings, projection, nextPayday,
                eligible, eligibleCount, connectedCount);
    }

    private static void validatePurchaseRequest(LocalDate today, BigDecimal amount,
                                                LocalDate purchaseDate) {
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidPurchaseException(
                    "Purchase amount must be positive (got " + amount + ")");
        }
        if (purchaseDate == null) {
            return; // defaults to today
        }
        if (purchaseDate.isBefore(today)) {
            throw new InvalidPurchaseException(
                    "Purchase date " + purchaseDate + " is before today (" + today + ").");
        }
        if (purchaseDate.isAfter(today.plusDays(BalanceProjection.HORIZON_DAYS))) {
            throw new InvalidPurchaseException(
                    "Purchase date " + purchaseDate + " is beyond the forecast horizon of "
                    + BalanceProjection.HORIZON_DAYS + " days (latest "
                    + today.plusDays(BalanceProjection.HORIZON_DAYS) + ").");
        }
    }
}
