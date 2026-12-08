package com.commitwise.safetospend;

import com.commitwise.bank.BankAccount;
import com.commitwise.commitment.Commitment;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.exception.SafeToSpendConfigurationException.Reason;
import com.commitwise.salary.SalaryDetection;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Deterministic 30-day balance projection for the Safe to Spend engine.
 *
 * <p>Day 0 = today, Day 30 = today + 30 days; 31 daily snapshots are
 * computed, each recorded AFTER all events on that date have been applied
 * (salary and commitment on the same date both apply before the
 * snapshot). The model stores LocalDate, not intraday timestamps, so the
 * projection cannot determine whether salary arrives before or after a
 * same-day commitment payment: this is a daily-level forecast, not an
 * intraday cash-flow guarantee.</p>
 *
 * <p><b>Preconditions</b> (validated by the caller — Stage 3c's
 * SafeToSpendService — before construction; re-asserted defensively
 * here, and no date is ever fabricated): every commitment must have a
 * non-null nextDueDate not before today, every salary record passed in
 * must be engine-eligible with a strictly future payday, and at least one
 * connected account with a non-null balance must exist. Violations throw
 * {@link SafeToSpendConfigurationException} rather than silently skipping
 * records or producing an incomplete projection.</p>
 *
 * <p>Recurrence expansion is owned HERE and shared by everything: the
 * daily snapshots and the DSS commitment-window total C read the exact
 * same occurrence arrays — no other class recalculates commitment dates.
 * Sequential LocalDate advancement from each stored anchor, accepting
 * Java's month-end behaviour (e.g. Jan 31 -> Feb 28 -> Mar 28); no
 * original day-of-month is reconstructed. Plain arrays with counters
 * throughout; no Collections Framework classes.</p>
 */
public final class BalanceProjection {

    /** Forecast horizon: 30 days, 31 snapshots (Day 0 through Day 30). */
    public static final int HORIZON_DAYS = 30;
    public static final int SNAPSHOT_COUNT = HORIZON_DAYS + 1;

    private final LocalDate today;
    private final BigDecimal startingBalance;
    private final LocalDate[] eventDates;
    private final BigDecimal[] eventAmounts;
    private final String[] eventLabels;
    private final int eventCount;
    private final BigDecimal[] dailyBalances;

    private BalanceProjection(LocalDate today, BigDecimal startingBalance,
                              LocalDate[] eventDates, BigDecimal[] eventAmounts,
                              String[] eventLabels, int eventCount) {
        this.today = today;
        this.startingBalance = startingBalance;
        this.eventDates = eventDates;
        this.eventAmounts = eventAmounts;
        this.eventLabels = eventLabels;
        this.eventCount = eventCount;
        this.dailyBalances = new BigDecimal[SNAPSHOT_COUNT];
        computeDailyBalances();
    }

    /**
     * Builds the projection from the user's connected accounts, confirmed
     * commitments and engine-eligible salaries. Commitment occurrences are
     * generated through {@code max(today + 30, payday - 1 day)} so the DSS
     * commitment total C covers every occurrence before the payday even
     * when the payday is beyond the forecast horizon; only occurrences
     * within Day 0-30 affect the daily snapshots.
     *
     * @param today resolved once per request by the caller (Clock)
     * @param accounts the user's accounts; only connected ones contribute
     * @param commitments confirmed commitments with valid future anchors
     * @param salaries engine-eligible salary records (caller-filtered via
     *                  {@code SalaryDetection.isEngineEligible(today)})
     * @param nextPayday the earliest eligible payday driving the DSS
     *                   window; null when the caller has none (expansion
     *                   then covers exactly the 30-day horizon)
     */
    public static BalanceProjection of(LocalDate today, BankAccount[] accounts,
                                       Commitment[] commitments, SalaryDetection[] salaries,
                                       LocalDate nextPayday) {
        BigDecimal starting = aggregateBalance(accounts);
        // Commitments expand through the payday window (payday itself is
        // excluded from C), never shorter than the forecast horizon.
        LocalDate commitmentExpansionEnd = today.plusDays(HORIZON_DAYS);
        if (nextPayday != null) {
            LocalDate dayBeforePayday = nextPayday.minusDays(1);
            if (dayBeforePayday.isAfter(commitmentExpansionEnd)) {
                commitmentExpansionEnd = dayBeforePayday;
            }
        }
        EventBuilder events = new EventBuilder();
        expandCommitments(today, commitments, events, commitmentExpansionEnd);
        expandSalaries(today, salaries, events);
        return new BalanceProjection(today, starting,
                events.dates, events.amounts, events.labels, events.count);
    }

    /** Compatibility form without a payday: expansion covers exactly the
     *  30-day horizon (C then cannot see beyond it; the engine always
     *  passes the payday). */
    public static BalanceProjection of(LocalDate today, BankAccount[] accounts,
                                       Commitment[] commitments, SalaryDetection[] salaries) {
        return of(today, accounts, commitments, salaries, null);
    }

    private static void expandCommitments(LocalDate today, Commitment[] commitments,
                                          EventBuilder events, LocalDate expansionEnd) {
        for (int i = 0; i < commitments.length; i++) {
            Commitment commitment = commitments[i];
            LocalDate anchor = commitment.nextDueDate();
            if (anchor == null) {
                throw new SafeToSpendConfigurationException(Reason.COMMITMENT_SCHEDULE_STALE,
                        "Commitment " + commitment.getMerchant() + " has no next due date.");
            }
            if (anchor.isBefore(today)) {
                throw new SafeToSpendConfigurationException(Reason.COMMITMENT_SCHEDULE_STALE,
                        "Commitment " + commitment.getMerchant() + " has an overdue next due "
                        + "date (" + anchor + "); the payment status is unknown.");
            }
            LocalDate occurrence = anchor;
            while (!occurrence.isAfter(expansionEnd)) {
                events.add(occurrence, commitment.getAmount().negate(),
                        commitment.getMerchant());
                occurrence = advanceCommitment(occurrence, commitment.getFrequency());
            }
        }
    }

    private static void expandSalaries(LocalDate today, SalaryDetection[] salaries,
                                       EventBuilder events) {
        for (int i = 0; i < salaries.length; i++) {
            SalaryDetection salary = salaries[i];
            LocalDate anchor = salary.getNextPayday();
            // Defensive precondition: the caller filters with
            // isEngineEligible(today); this re-assertion guarantees no
            // fabricated or past date ever enters the projection.
            if (anchor == null || !anchor.isAfter(today)) {
                throw new SafeToSpendConfigurationException(Reason.PAYDAY_STALE,
                        "Salary " + salary.getEmployer() + " has no eligible future payday.");
            }
            LocalDate occurrence = anchor;
            while (!occurrence.isAfter(today.plusDays(HORIZON_DAYS))) {
                events.add(occurrence, salary.getAmount(), salary.getEmployer());
                occurrence = advanceSalary(occurrence, salary.getPayFrequency());
            }
        }
    }

    /**
     * Mutable event-array holder: plain parallel arrays with an explicit
     * counter. Capacity is checked BEFORE every insertion and the arrays
     * grow by doubling when full — events are never silently dropped and
     * an incomplete projection is never returned.
     */
    private static final class EventBuilder {
        private LocalDate[] dates = new LocalDate[32];
        private BigDecimal[] amounts = new BigDecimal[32];
        private String[] labels = new String[32];
        private int count = 0;

        void add(LocalDate date, BigDecimal amount, String label) {
            if (count == dates.length) {
                int grown = dates.length * 2;
                LocalDate[] newDates = new LocalDate[grown];
                BigDecimal[] newAmounts = new BigDecimal[grown];
                String[] newLabels = new String[grown];
                System.arraycopy(dates, 0, newDates, 0, count);
                System.arraycopy(amounts, 0, newAmounts, 0, count);
                System.arraycopy(labels, 0, newLabels, 0, count);
                dates = newDates;
                amounts = newAmounts;
                labels = newLabels;
            }
            dates[count] = date;
            amounts[count] = amount;
            labels[count] = label;
            count++;
        }
    }

    /** Commitment cadence: the exact Frequency enum values. */
    private static LocalDate advanceCommitment(LocalDate date,
                                               com.commitwise.commitment.Frequency frequency) {
        return switch (frequency) {
            case WEEKLY -> date.plusWeeks(1);
            case MONTHLY -> date.plusMonths(1);
            case QUARTERLY -> date.plusMonths(3);
            case YEARLY -> date.plusYears(1);
        };
    }

    /** Salary cadence: the exact PayFrequency enum values, including
     *  BIWEEKLY (which commitment frequencies lack). */
    private static LocalDate advanceSalary(LocalDate date,
                                           SalaryDetection.PayFrequency frequency) {
        return switch (frequency) {
            case WEEKLY -> date.plusWeeks(1);
            case BIWEEKLY -> date.plusWeeks(2);
            case MONTHLY -> date.plusMonths(1);
            case QUARTERLY -> date.plusMonths(3);
            case YEARLY -> date.plusYears(1);
        };
    }

    private static BigDecimal aggregateBalance(BankAccount[] accounts) {
        BigDecimal total = BigDecimal.ZERO;
        boolean anyConnected = false;
        for (int i = 0; i < accounts.length; i++) {
            BankAccount account = accounts[i];
            if (!account.isConnected()) {
                continue; // disconnected accounts never contribute
            }
            BigDecimal balance = account.getAvailableBalance();
            if (balance == null) {
                throw new SafeToSpendConfigurationException(Reason.ACCOUNT_BALANCE_MISSING,
                        "Connected account " + account.getBankName() + " "
                        + account.getMaskedAccountNumber()
                        + " has no available balance configured.");
            }
            anyConnected = true;
            total = total.add(balance);
        }
        if (!anyConnected) {
            throw new SafeToSpendConfigurationException(Reason.NO_CONNECTED_ACCOUNTS,
                    "No connected bank accounts for this user.");
        }
        return total;
    }

    /** B_k: snapshot AFTER the day's events. Day 0 includes today's
     *  events; each day accumulates onto the previous snapshot. */
    private void computeDailyBalances() {
        BigDecimal running = startingBalance.add(sumEventsOn(today));
        dailyBalances[0] = running;
        for (int day = 1; day < SNAPSHOT_COUNT; day++) {
            running = running.add(sumEventsOn(today.plusDays(day)));
            dailyBalances[day] = running;
        }
    }

    private BigDecimal sumEventsOn(LocalDate date) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < eventCount; i++) {
            if (eventDates[i].equals(date)) {
                sum = sum.add(eventAmounts[i]);
            }
        }
        return sum;
    }

    /** The projected balance on day index (0..30), snapshot after events. */
    public BigDecimal balanceOnDay(int day) {
        requireDayIndex(day);
        return dailyBalances[day];
    }

    /** The aggregate starting balance (Day 0 before events). */
    public BigDecimal startingBalance() {
        return startingBalance;
    }

    /** The date of the given day index. */
    public LocalDate dateOf(int day) {
        requireDayIndex(day);
        return today.plusDays(day);
    }

    /**
     * The DSS commitment total C: the sum of commitment occurrences due
     * within the payday window {@code today <= date < nextPayday} (the
     * payday itself excluded), read from the SAME occurrence arrays the
     * daily snapshots use. No independent recurrence recalculation.
     */
    public BigDecimal commitmentTotalBefore(LocalDate nextPayday) {
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < eventCount; i++) {
            if (eventAmounts[i].signum() < 0
                    && !eventDates[i].isBefore(today)
                    && eventDates[i].isBefore(nextPayday)) {
                total = total.add(eventAmounts[i].negate());
            }
        }
        return total;
    }

    /** Number of generated events (commitment + salary occurrences). */
    public int eventCount() {
        return eventCount;
    }

    private static void requireDayIndex(int day) {
        if (day < 0 || day >= SNAPSHOT_COUNT) {
            throw new IllegalArgumentException(
                    "day index must be 0.." + HORIZON_DAYS + " (got " + day + ")");
        }
    }
}
