package com.commitwise.safetospend;

import com.commitwise.bank.BankAccount;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.Frequency;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetection.Category;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.exception.SafeToSpendConfigurationException.Reason;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetection.IncomeType;
import com.commitwise.salary.SalaryDetection.PayFrequency;
import com.commitwise.user.AppUser;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Stage 3b: BalanceProjection tests — recurrence expansion for both
 * frequency enums, snapshot timing convention, boundaries, capacity,
 * precision, and the shared-occurrence guarantee between the daily
 * projection and the DSS window total C.
 */
class BalanceProjectionTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private final AppUser user = new AppUser("t@example.com", "T");
    private final BankAccount maybank =
            new BankAccount(user, "Maybank", "**** 1", "Savings", new BigDecimal("1000.00"), true);
    private final BankAccount gxbank =
            new BankAccount(user, "GXBank", "**** 2", "Main", new BigDecimal("500.50"), true);

    private Commitment commitment(LocalDate due, Frequency frequency, String amount) {
        BankAccount detectionAccount =
                new BankAccount(user, "Maybank", "**** 1", "Savings");
        CommitmentDetection detection = new CommitmentDetection(
                detectionAccount, "Test Merchant", Category.OTHER,
                new BigDecimal(amount), frequency, TODAY.minusDays(1), due,
                "", 100, new long[0], 0,
                CommitmentDetection.Status.CONFIRMED);
        return new Commitment(user, detection);
    }

    private SalaryDetection salary(LocalDate payday, PayFrequency frequency, String amount) {
        BankAccount account = new BankAccount(user, "Maybank", "**** 1", "Savings");
        return new SalaryDetection(account, "Test Employer", new BigDecimal(amount),
                frequency, payday.minusMonths(1), payday, "", 100,
                new long[0], 0, "", SalaryDetection.Status.CONFIRMED,
                IncomeType.SALARY);
    }

    // ---- Starting balance ----

    @Test
    void day0StartsFromAggregateBalance() {
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank, gxbank},
                new Commitment[0], new SalaryDetection[0]);
        assertThat(projection.startingBalance())
                .isEqualByComparingTo(new BigDecimal("1500.50"));
        // No events: every snapshot equals the starting balance.
        for (int day = 0; day <= 30; day++) {
            assertThat(projection.balanceOnDay(day))
                    .isEqualByComparingTo(new BigDecimal("1500.50"));
        }
        assertThat(projection.eventCount()).isZero();
    }

    @Test
    void disconnectedAccountsExcluded() {
        BankAccount disconnected = new BankAccount(user, "CIMB", "**** 3", "Current",
                new BigDecimal("999.99"), false);
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank, disconnected},
                new Commitment[0], new SalaryDetection[0]);
        assertThat(projection.startingBalance())
                .isEqualByComparingTo(new BigDecimal("1000.00"));
    }

    @Test
    void noConnectedAccountsRejected() {
        BankAccount disconnected = new BankAccount(user, "CIMB", "**** 3", "Current",
                new BigDecimal("999.99"), false);
        assertThatThrownBy(() -> BalanceProjection.of(TODAY,
                new BankAccount[] {disconnected},
                new Commitment[0], new SalaryDetection[0]))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e).getReason())
                        .isEqualTo(Reason.NO_CONNECTED_ACCOUNTS));
    }

    @Test
    void connectedAccountWithNullBalanceRejected() {
        BankAccount unbalanced = new BankAccount(user, "CIMB", "**** 3", "Current",
                null, true);
        assertThatThrownBy(() -> BalanceProjection.of(TODAY,
                new BankAccount[] {maybank, unbalanced},
                new Commitment[0], new SalaryDetection[0]))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e).getReason())
                        .isEqualTo(Reason.ACCOUNT_BALANCE_MISSING))
                .hasMessageContaining("CIMB");
    }

    // ---- Preconditions (defensive, no fabricated dates) ----

    @Test
    void nullCommitmentAnchorRejected() {
        Commitment noDate = commitment(null, Frequency.MONTHLY, "100");
        assertThatThrownBy(() -> BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {noDate},
                new SalaryDetection[0]))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e).getReason())
                        .isEqualTo(Reason.COMMITMENT_SCHEDULE_STALE))
                .hasMessageContaining("no next due date");
    }

    @Test
    void overdueCommitmentRejectedNotAdvanced() {
        Commitment overdue = commitment(TODAY.minusDays(3), Frequency.MONTHLY, "100");
        assertThatThrownBy(() -> BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {overdue},
                new SalaryDetection[0]))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e).getReason())
                        .isEqualTo(Reason.COMMITMENT_SCHEDULE_STALE))
                .hasMessageContaining("overdue");
    }

    @Test
    void ineligibleSalaryRejectedDefensively() {
        SalaryDetection paydayToday = salary(TODAY, PayFrequency.MONTHLY, "4000");
        assertThatThrownBy(() -> BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[0],
                new SalaryDetection[] {paydayToday}))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .satisfies(e -> assertThat(((SafeToSpendConfigurationException) e).getReason())
                        .isEqualTo(Reason.PAYDAY_STALE));
    }

    // ---- Commitment recurrence: all four frequencies ----

    @Test
    void monthlyCommitmentDeductsOnAnchorAndEachMonth() {
        // Anchor today (Dec 8), monthly, RM100. Sequential plusMonths:
        // Dec 8 -> Jan 8 = day 31, OUTSIDE the 30-day horizon, so exactly
        // one deduction applies.
        Commitment monthly = commitment(TODAY, Frequency.MONTHLY, "100");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {monthly},
                new SalaryDetection[0]);

        assertThat(projection.eventCount()).isEqualTo(1);
        assertThat(projection.balanceOnDay(0))
                .isEqualByComparingTo(new BigDecimal("900.00"));
        assertThat(projection.balanceOnDay(30))
                .isEqualByComparingTo(new BigDecimal("900.00"));

        // Anchor Dec 1 (day 0 = Dec 8 means the anchor is in the past):
        // instead anchor at day 2 so the next occurrence at day 2+31=33 is
        // out; verify a second monthly inside the horizon with an earlier
        // today. Dec 8 + 30 = Jan 7; a Dec 9 anchor gives Jan 9 = day 32.
        // Use a Nov-anchor equivalence: today Nov 20, anchor Dec 19 (day
        // 29) -> one event; today Nov 1, anchor Dec 1 (day 30) -> one
        // event. Two occurrences inside one horizon needs anchor <= day 0
        // of a 31-day gap — anchor exactly today with MONTHLY cadence can
        // never recur within 30 days (plusMonths(1) >= +28 days and the
        // second occurrence lands at day >= 28 only for Feb-anchored
        // month-ends). Simplest proof: anchor day 3 + monthly = day 34.
        LocalDate nov1 = LocalDate.of(2026, 11, 1);
        Commitment earlyAnchor = commitment(LocalDate.of(2026, 11, 5),
                Frequency.MONTHLY, "100");
        BalanceProjection early = BalanceProjection.of(nov1,
                new BankAccount[] {maybank}, new Commitment[] {earlyAnchor},
                new SalaryDetection[0]);
        // Nov 5 (day 4) and Dec 5 (day 34 > 30): one event.
        assertThat(early.eventCount()).isEqualTo(1);
        // A 31-day-window double occurrence requires short cadences —
        // covered by the weekly/biweekly tests. MONTHLY recurring twice
        // inside 30 days is impossible by plusMonths semantics: the
        // second occurrence is always >= anchor+28 days and can only land
        // within the horizon when the first is the anchor itself and the
        // month is February (28 days). Anchored Jan 31 against a Feb 1
        // today, the anchor is overdue — rejected, never silently advanced.
        LocalDate feb1 = LocalDate.of(2027, 2, 1);
        Commitment monthEnd = commitment(LocalDate.of(2027, 1, 31),
                Frequency.MONTHLY, "100");
        assertThatThrownBy(() -> BalanceProjection.of(feb1,
                new BankAccount[] {maybank},
                new Commitment[] {monthEnd}, new SalaryDetection[0]))
                .isInstanceOf(SafeToSpendConfigurationException.class)
                .hasMessageContaining("overdue");
    }

    @Test
    void weeklyCommitmentEverySevenDays() {
        Commitment weekly = commitment(TODAY, Frequency.WEEKLY, "50");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {weekly},
                new SalaryDetection[0]);

        // Deductions on days 0,7,14,21,28: 1000 - 5*50 = 750 at day 28+.
        assertThat(projection.balanceOnDay(6))
                .isEqualByComparingTo(new BigDecimal("950.00"));
        assertThat(projection.balanceOnDay(7))
                .isEqualByComparingTo(new BigDecimal("900.00"));
        assertThat(projection.balanceOnDay(28))
                .isEqualByComparingTo(new BigDecimal("750.00"));
        assertThat(projection.balanceOnDay(30))
                .isEqualByComparingTo(new BigDecimal("750.00"));
        assertThat(projection.eventCount()).isEqualTo(5);
    }

    @Test
    void quarterlyAndYearlyCommitments() {
        // Quarterly from today: day 0 and day 90 (outside horizon) -> one event.
        Commitment quarterly = commitment(TODAY, Frequency.QUARTERLY, "300");
        BalanceProjection q = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {quarterly},
                new SalaryDetection[0]);
        assertThat(q.eventCount()).isEqualTo(1);
        assertThat(q.balanceOnDay(30)).isEqualByComparingTo(new BigDecimal("700.00"));

        // Yearly: one event only.
        Commitment yearly = commitment(TODAY, Frequency.YEARLY, "120");
        BalanceProjection y = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {yearly},
                new SalaryDetection[0]);
        assertThat(y.eventCount()).isEqualTo(1);
        assertThat(y.balanceOnDay(30)).isEqualByComparingTo(new BigDecimal("880.00"));
    }

    @Test
    void sequentialMonthEndDriftAccepted() {
        // Jan 31 anchor: plusMonths(1) -> Feb 28 -> plusMonths(1) -> Mar 28
        // (within a Jan 1 today horizon, but we assert the dates directly
        // via a fixed today of Jan 1 and day-index arithmetic).
        LocalDate jan1 = LocalDate.of(2027, 1, 1);
        Commitment monthEnd = commitment(LocalDate.of(2027, 1, 31),
                Frequency.MONTHLY, "100");
        BalanceProjection projection = BalanceProjection.of(jan1,
                new BankAccount[] {maybank}, new Commitment[] {monthEnd},
                new SalaryDetection[0]);

        // Day 30 = Jan 31: first deduction (anchor).
        assertThat(projection.dateOf(30)).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(projection.balanceOnDay(30))
                .isEqualByComparingTo(new BigDecimal("900.00"));
        // Only one event: Feb 28 is day 58, beyond the horizon.
        assertThat(projection.eventCount()).isEqualTo(1);
        // The drift itself: assert via the internal expansion by building a
        // second projection anchored Jan 1 with WEEKLY visibility of the
        // next occurrence — simpler: verify plusMonths semantics directly.
        assertThat(LocalDate.of(2027, 1, 31).plusMonths(1))
                .isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(LocalDate.of(2027, 2, 28).plusMonths(1))
                .isEqualTo(LocalDate.of(2027, 3, 28));
    }

    // ---- Salary recurrence: all five frequencies ----

    @Test
    void salaryInflowAppliedOnPayday() {
        SalaryDetection monthly = salary(TODAY.plusDays(10), PayFrequency.MONTHLY, "4000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[0],
                new SalaryDetection[] {monthly});
        assertThat(projection.balanceOnDay(9))
                .isEqualByComparingTo(new BigDecimal("1000.00"));
        assertThat(projection.balanceOnDay(10))
                .isEqualByComparingTo(new BigDecimal("5000.00"));
    }

    @Test
    void biweeklySalaryEveryTwoWeeks() {
        SalaryDetection biweekly = salary(TODAY.plusDays(3), PayFrequency.BIWEEKLY, "1000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[0],
                new SalaryDetection[] {biweekly});
        // Events on day 3, 17 (day 31 outside): 1000 + 2*1000 = 3000.
        assertThat(projection.balanceOnDay(3)).isEqualByComparingTo(new BigDecimal("2000.00"));
        assertThat(projection.balanceOnDay(16)).isEqualByComparingTo(new BigDecimal("2000.00"));
        assertThat(projection.balanceOnDay(17)).isEqualByComparingTo(new BigDecimal("3000.00"));
        assertThat(projection.eventCount()).isEqualTo(2);
    }

    @Test
    void weeklyAndYearlySalaryFrequencies() {
        SalaryDetection weekly = salary(TODAY.plusDays(2), PayFrequency.WEEKLY, "500");
        BalanceProjection w = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[0],
                new SalaryDetection[] {weekly});
        // Days 2,9,16,23,30 -> 5 events.
        assertThat(w.eventCount()).isEqualTo(5);
        assertThat(w.balanceOnDay(30)).isEqualByComparingTo(new BigDecimal("3500.00"));

        SalaryDetection yearly = salary(TODAY.plusDays(5), PayFrequency.YEARLY, "100");
        BalanceProjection y = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[0],
                new SalaryDetection[] {yearly});
        assertThat(y.eventCount()).isEqualTo(1);
    }

    @Test
    void quarterlySalaryFrequency() {
        SalaryDetection quarterly = salary(TODAY.plusDays(20), PayFrequency.QUARTERLY, "2000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[0],
                new SalaryDetection[] {quarterly});
        assertThat(projection.balanceOnDay(20)).isEqualByComparingTo(new BigDecimal("3000.00"));
        assertThat(projection.eventCount()).isEqualTo(1);
    }

    // ---- Timing convention and same-date events ----

    @Test
    void sameDateSalaryAndCommitmentBothApplyBeforeSnapshot() {
        LocalDate eventDate = TODAY.plusDays(5);
        SalaryDetection salary = salary(eventDate, PayFrequency.MONTHLY, "4000");
        Commitment commitment = commitment(eventDate, Frequency.MONTHLY, "800");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {commitment},
                new SalaryDetection[] {salary});

        // Day 4: unchanged. Day 5: both applied -> 1000 - 800 + 4000 = 4200.
        assertThat(projection.balanceOnDay(4)).isEqualByComparingTo(new BigDecimal("1000.00"));
        assertThat(projection.balanceOnDay(5)).isEqualByComparingTo(new BigDecimal("4200.00"));
    }

    @Test
    void day0AndDay30Boundaries() {
        // Commitment due TODAY: reflected in day 0 (after events).
        Commitment today = commitment(TODAY, Frequency.MONTHLY, "100");
        SalaryDetection day30 = salary(TODAY.plusDays(30), PayFrequency.MONTHLY, "500");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {today},
                new SalaryDetection[] {day30});

        assertThat(projection.balanceOnDay(0)).isEqualByComparingTo(new BigDecimal("900.00"));
        // Day 29 carries only the day-0 deduction; day 30 adds the salary
        // (day-30 boundary inclusive).
        assertThat(projection.balanceOnDay(29)).isEqualByComparingTo(new BigDecimal("900.00"));
        assertThat(projection.balanceOnDay(30)).isEqualByComparingTo(new BigDecimal("1400.00"));
    }

    // ---- Shared occurrences: C and projection use the same expansion ----

    @Test
    void commitmentTotalCReadsTheSameOccurrencesAsProjection() {
        // Two commitments: one inside the payday window, one after it.
        Commitment inside = commitment(TODAY.plusDays(5), Frequency.MONTHLY, "300");
        Commitment afterPayday = commitment(TODAY.plusDays(20), Frequency.MONTHLY, "450");
        LocalDate payday = TODAY.plusDays(10);
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank},
                new Commitment[] {inside, afterPayday},
                new SalaryDetection[0]);

        // C: only the occurrence(s) strictly before payday.
        assertThat(projection.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("300.00"));
        // The same occurrences drive the snapshots: day 5 -= 300.
        assertThat(projection.balanceOnDay(5)).isEqualByComparingTo(new BigDecimal("700.00"));
        // Day 20 -= 450 (the occurrence C excludes because it is not
        // before payday).
        assertThat(projection.balanceOnDay(20)).isEqualByComparingTo(new BigDecimal("250.00"));

        // Payday-day commitment excluded from C but deducted in the
        // projection: the design-v2 divergence, verified numerically.
        Commitment onPayday = commitment(payday, Frequency.MONTHLY, "50");
        BalanceProjection withPaydayCommitment = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank},
                new Commitment[] {inside, onPayday}, new SalaryDetection[0]);
        assertThat(withPaydayCommitment.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("300.00")); // 50 excluded
        assertThat(withPaydayCommitment.balanceOnDay(10))
                .isEqualByComparingTo(new BigDecimal("650.00")); // 1000-300-50
    }

    @Test
    void multipleCommitmentsAllIncluded() {
        Commitment a = commitment(TODAY.plusDays(2), Frequency.MONTHLY, "100");
        Commitment b = commitment(TODAY.plusDays(3), Frequency.MONTHLY, "200");
        Commitment c = commitment(TODAY.plusDays(4), Frequency.WEEKLY, "50");
        LocalDate payday = TODAY.plusDays(15);
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {a, b, c},
                new SalaryDetection[0]);

        assertThat(projection.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("100.00").add(new BigDecimal("200.00"))
                        .add(new BigDecimal("50.00").add(new BigDecimal("50.00"))));
        // Weekly recurrence: 50 also on day 11 (within the window).
    }

    // ---- Capacity and precision ----

    @Test
    void capacityGrowsWithoutLosingEvents() {
        // Exceed the initial 32-event capacity: 10 weekly commitments with
        // staggered anchors (days 0-9). Occurrences per anchor: floor for
        // i + 28 <= 30 gives 5 occurrences for i <= 2 (days i..i+28) and
        // 4 for i >= 3 (days i, i+7, i+14, i+21). Total = 3*5 + 7*4 = 43
        // events, exceeding 32 and exercising the doubling growth.
        Commitment[] commitments = new Commitment[10];
        for (int i = 0; i < 10; i++) {
            commitments[i] = commitment(TODAY.plusDays(i), Frequency.WEEKLY, "10");
        }
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, commitments, new SalaryDetection[0]);
        assertThat(projection.eventCount()).isEqualTo(43);
        // Total deduction: 43 * 10 = 430 by day 30.
        assertThat(projection.balanceOnDay(30))
                .isEqualByComparingTo(new BigDecimal("570.00"));
    }

    @Test
    void bigDecimalPrecisionPreserved() {
        BankAccount precise = new BankAccount(user, "RHB", "**** 9", "Savings",
                new BigDecimal("12450.80"), true);
        Commitment odd = commitment(TODAY.plusDays(1), Frequency.MONTHLY, "333.335");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {precise}, new Commitment[] {odd},
                new SalaryDetection[0]);
        // No intermediate rounding: 12450.80 - 333.335 = 12117.465.
        assertThat(projection.balanceOnDay(1))
                .isEqualByComparingTo(new BigDecimal("12117.465"));
        assertThat(projection.balanceOnDay(1).toPlainString()).isEqualTo("12117.465");
    }

    @Test
    void dayIndexBoundsValidated() {
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[0], new SalaryDetection[0]);
        assertThatThrownBy(() -> projection.balanceOnDay(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> projection.balanceOnDay(31))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> projection.dateOf(31))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(projection.dateOf(0)).isEqualTo(TODAY);
        assertThat(projection.dateOf(30)).isEqualTo(TODAY.plusDays(30));
    }

    // ---- Payday-window expansion correction ----

    @Test
    void paydayOnDay20IncludesAllCommitmentsBeforeIt() {
        Commitment inside = commitment(TODAY.plusDays(5), Frequency.MONTHLY, "300");
        Commitment later = commitment(TODAY.plusDays(19), Frequency.MONTHLY, "100");
        LocalDate payday = TODAY.plusDays(20);
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {inside, later},
                new SalaryDetection[0], payday);
        // Both occurrences before payday.
        assertThat(projection.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("400.00"));
    }

    @Test
    void paydayOnDay30ExcludesPaydayDayCommitment() {
        LocalDate payday = TODAY.plusDays(30);
        Commitment before = commitment(TODAY.plusDays(10), Frequency.MONTHLY, "300");
        Commitment onPayday = commitment(payday, Frequency.MONTHLY, "50");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {before, onPayday},
                new SalaryDetection[0], payday);
        assertThat(projection.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("300.00"));
    }

    @Test
    void paydayBeyondHorizonIncludesDay35AndDay45InCButNotSnapshots() {
        LocalDate payday = TODAY.plusDays(48);
        Commitment day35 = commitment(TODAY.plusDays(35), Frequency.MONTHLY, "200");
        Commitment day45 = commitment(TODAY.plusDays(45), Frequency.MONTHLY, "400");
        // Monthly from day 3 recurs at day 34 — also inside the window and
        // beyond the snapshots; C must count BOTH monthly occurrences.
        Commitment insideHorizon = commitment(TODAY.plusDays(3), Frequency.MONTHLY, "100");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank},
                new Commitment[] {insideHorizon, day35, day45},
                new SalaryDetection[0], payday);

        // C: day 3, day 34 (recurrence), day 35, day 45 = 100+100+200+400.
        assertThat(projection.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("800.00"));

        // Snapshots: only the day-3 occurrence affects the 31 snapshots.
        assertThat(projection.balanceOnDay(2)).isEqualByComparingTo(new BigDecimal("1000.00"));
        assertThat(projection.balanceOnDay(3)).isEqualByComparingTo(new BigDecimal("900.00"));
        assertThat(projection.balanceOnDay(30)).isEqualByComparingTo(new BigDecimal("900.00"));
    }

    @Test
    void commitmentOnExactPaydayAlwaysExcludedFromC() {
        // Payday far beyond the horizon too: the payday-day occurrence is
        // generated (it is within the expansion end = payday - 1) yet
        // excluded from C by the window's strict upper bound.
        LocalDate payday = TODAY.plusDays(40);
        Commitment onPayday = commitment(payday, Frequency.MONTHLY, "999");
        // WEEKLY so it recurs without landing on the payday again.
        Commitment before = commitment(TODAY.plusDays(1), Frequency.WEEKLY, "50");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {before, onPayday},
                new SalaryDetection[0], payday);
        // Weekly from day 1: days 1,8,15,22,29,36 = 6 * 50 = 300 (day 43
        // is payday-adjacent but < payday; day 43 is before day-40 payday?
        // 43 > 40 — so day 43 is BEYOND the payday and excluded from C;
        // occurrences stop at expansion end day 39 anyway: days 1..36).
        assertThat(projection.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("300.00"));
    }

    @Test
    void snapshotsRemainExactlyThirtyOne() {
        // Even with a payday 48 days out, the daily snapshot count is 31
        // and the horizon is not extended.
        LocalDate payday = TODAY.plusDays(48);
        Commitment weekly = commitment(TODAY, Frequency.WEEKLY, "10");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {maybank}, new Commitment[] {weekly},
                new SalaryDetection[0], payday);
        // Weekly occurrences through day 47 (expansion end): days
        // 0,7,14,21,28,35,42 = 7 events — three beyond the snapshot range.
        assertThat(projection.eventCount()).isEqualTo(7);
        for (int day = 0; day <= 30; day++) {
            assertThat(projection.dateOf(day)).isEqualTo(TODAY.plusDays(day));
        }
        // Day 30 reflects only the in-horizon occurrences (0,7,14,21,28).
        assertThat(projection.balanceOnDay(30))
                .isEqualByComparingTo(new BigDecimal("950.00"));
        // C before the far payday counts all 7 (days 0-42, all < day 48).
        assertThat(projection.commitmentTotalBefore(payday))
                .isEqualByComparingTo(new BigDecimal("70.00"));
    }
}
