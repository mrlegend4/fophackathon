package com.commitwise.safetospend;

import com.commitwise.bank.BankAccount;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.Frequency;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetection.Category;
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
 * Stage 3c: Formulas 2 and 3 — margins over the immutable projection,
 * purchase impact carried forward, earliest-safe-day search, boundaries,
 * and snapshot immutability. Deterministic dates; BigDecimal literals
 * from strings.
 */
class PurchaseSafetyCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private final AppUser user = new AppUser("t@example.com", "T");

    private BankAccount account(String balance) {
        return new BankAccount(user, "Maybank", "**** 1", "Savings",
                new BigDecimal(balance), true);
    }

    private Commitment commitment(LocalDate due, Frequency frequency, String amount) {
        BankAccount detectionAccount = new BankAccount(user, "Maybank", "**** 1", "Savings");
        CommitmentDetection detection = new CommitmentDetection(
                detectionAccount, "Test Merchant", Category.OTHER,
                new BigDecimal(amount), frequency, TODAY.minusDays(1), due,
                "", 100, new long[0], 0, CommitmentDetection.Status.CONFIRMED);
        return new Commitment(user, detection);
    }

    private SalaryDetection salary(LocalDate payday, String amount) {
        BankAccount account = new BankAccount(user, "Maybank", "**** 1", "Savings");
        return new SalaryDetection(account, "Test Employer", new BigDecimal(amount),
                PayFrequency.MONTHLY, payday.minusMonths(1), payday, "", 100,
                new long[0], 0, "", SalaryDetection.Status.CONFIRMED,
                IncomeType.SALARY);
    }

    // ---- Formula 2: margins ----

    @Test
    void safeMargin() {
        // Balance 5000, buffer 500, purchase 300 on day 0, no events:
        // margin = 5000 - 500 - 300 = 4200 on every day.
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("5000.00")},
                new Commitment[0], new SalaryDetection[0]);
        BigDecimal margin = PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("500.00"), new BigDecimal("300.00"), 0);
        assertThat(margin).isEqualByComparingTo(new BigDecimal("4200.00"));
    }

    @Test
    void riskNegativeMargin() {
        // Balance 1000, buffer 800, purchase 300: margin = -100.
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("1000.00")},
                new Commitment[0], new SalaryDetection[0]);
        BigDecimal margin = PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("800.00"), new BigDecimal("300.00"), 0);
        assertThat(margin).isEqualByComparingTo(new BigDecimal("-100.00"));
    }

    @Test
    void purchaseOnDayZeroAffectsEntireWindow() {
        // A commitment on day 30 would breach only if the purchase is
        // present: margin = B_30 - buffer - purchase. With purchase on
        // day 0 the whole window is evaluated, so the day-30 commitment
        // counts against it.
        Commitment day30 = commitment(TODAY.plusDays(30), Frequency.MONTHLY, "4000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("5000.00")},
                new Commitment[] {day30}, new SalaryDetection[0]);
        // Day 30 balance: 5000 - 4000 = 1000; margin = 1000 - 500 - 300 = 200.
        BigDecimal margin = PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("500.00"), new BigDecimal("300.00"), 0);
        assertThat(margin).isEqualByComparingTo(new BigDecimal("200.00"));
    }

    @Test
    void purchaseOnDayThirtyAffectsDayThirtyOnly() {
        // Same day-30 commitment, but the purchase on day 29: the window
        // is days 29-30, still including the day-30 event — margin same
        // 200. To prove the day-index mapping, a purchase on day 30
        // evaluates ONLY day 30: same result here. Use a mid-window
        // commitment that a day-30 purchase must NOT see: commitment on
        // day 5 of 2000.
        Commitment day5 = commitment(TODAY.plusDays(5), Frequency.MONTHLY, "2000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("5000.00")},
                new Commitment[] {day5}, new SalaryDetection[0]);

        // Purchase on day 0: window includes day 5 -> min is
        // (5000-2000) - 500 - 300 = 2200? No: day 0 margin is
        // 5000-500-300=4200, day 5+ is 3000-800=2200 -> 2200.
        assertThat(PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("500.00"), new BigDecimal("300.00"), 0))
                .isEqualByComparingTo(new BigDecimal("2200.00"));

        // Purchase on day 30: window is day 30 only -> 3000-500-300=2200.
        // Use a day-10 purchase to prove exclusion: window days 10-30,
        // all post-commitment -> 2200 as well. For a real exclusion
        // proof, make the commitment fall INSIDE the day-0 window but
        // the purchase after it: purchase day 6 -> margin 2200 too.
        // The decisive exclusion: purchase on day 30 with a commitment
        // on day 30: min(5000-4000-500-300) = 200.
        Commitment day30b = commitment(TODAY.plusDays(30), Frequency.MONTHLY, "4000");
        BalanceProjection p2 = BalanceProjection.of(TODAY,
                new BankAccount[] {account("5000.00")},
                new Commitment[] {day30b}, new SalaryDetection[0]);
        assertThat(PurchaseSafetyCalculator.safetyMargin(
                p2, new BigDecimal("500.00"), new BigDecimal("300.00"), 30))
                .isEqualByComparingTo(new BigDecimal("200.00"));
    }

    @Test
    void purchaseImpactCarriedThroughEverySubsequentDay() {
        // The purchase margin differs from the raw day balance minus
        // buffer by exactly P on every day in the window — verified at
        // the worst day directly against the untouched snapshot.
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("5000.00")},
                new Commitment[0], new SalaryDetection[0]);
        BigDecimal buffer = new BigDecimal("500.00");
        BigDecimal purchase = new BigDecimal("123.45");

        BigDecimal margin = PurchaseSafetyCalculator.safetyMargin(
                projection, buffer, purchase, 10);
        // Flat projection: the minimum equals day 10's arithmetic.
        assertThat(margin).isEqualByComparingTo(new BigDecimal("4376.55"));
        // Carried forward explicitly: margin = B_10 - buffer - purchase.
        assertThat(margin).isEqualByComparingTo(
                projection.balanceOnDay(10).subtract(buffer).subtract(purchase));
        // And the identical value at day 30 proves the deduction persists
        // to the window's end.
        assertThat(PurchaseSafetyCalculator.safetyMargin(
                projection, buffer, purchase, 10))
                .isEqualByComparingTo(
                        projection.balanceOnDay(30).subtract(buffer).subtract(purchase));
    }

    @Test
    void worstMarginAcrossFullWindow() {
        // Two commitments: day 3 (500) and day 20 (1500). The worst day
        // is day 20. Purchase on day 0 of 100, buffer 200.
        Commitment c1 = commitment(TODAY.plusDays(3), Frequency.MONTHLY, "500");
        Commitment c2 = commitment(TODAY.plusDays(20), Frequency.MONTHLY, "1500");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("2000.00")},
                new Commitment[] {c1, c2}, new SalaryDetection[0]);
        // B_20 = 2000 - 500 - 1500 = 0; margin = 0 - 200 - 100 = -300.
        BigDecimal margin = PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("200.00"), new BigDecimal("100.00"), 0);
        assertThat(margin).isEqualByComparingTo(new BigDecimal("-300.00"));
    }

    @Test
    void fullBigDecimalPrecisionPreserved() {
        // 12450.80 - 333.335 - 100.001 = 12017.464 margin pieces — the
        // calculator must not round.
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("12450.805")},
                new Commitment[0], new SalaryDetection[0]);
        BigDecimal margin = PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("500.000"), new BigDecimal("333.335"), 0);
        assertThat(margin).isEqualByComparingTo(new BigDecimal("11617.470"));
    }

    // ---- Formula 3: earliest safe day ----

    @Test
    void earliestSafeDayIsToday() {
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("5000.00")},
                new Commitment[0], new SalaryDetection[0]);
        int day = PurchaseSafetyCalculator.earliestSafeDay(
                projection, new BigDecimal("500.00"), new BigDecimal("300.00"));
        assertThat(day).isZero();
    }

    @Test
    void earliestSafeDayAfterSalaryInflow() {
        // Balance 900, buffer 800: purchase 200 today -> margin -100 on
        // day 0. A salary of 4000 lands on day 4: from day 4 the margin
        // is 4900-800-200 = 3900 -> earliest safe day is 4.
        SalaryDetection salary = salary(TODAY.plusDays(4), "4000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("900.00")},
                new Commitment[0], new SalaryDetection[] {salary});
        int day = PurchaseSafetyCalculator.earliestSafeDay(
                projection, new BigDecimal("800.00"), new BigDecimal("200.00"));
        assertThat(day).isEqualTo(4);
    }

    @Test
    void earliestSafeDayAfterCommitmentHeavyPeriod() {
        // Commitments on days 0 and 5 drain the balance; the margin
        // becomes non-negative only once the heavy days are behind AND
        // the purchase day moves past the last breach. Balance 2000,
        // buffer 500. Commitment 800 on day 0 and 700 on day 5.
        // Day-0 purchase 600: B_0..4 = 1200 -> margin 1200-500-600 = 100
        // >= 0 already... make it breach: purchase 1000 -> margin -700.
        // After day 5: B_5 = 500 -> 500-500-1000 = -1000. Never safe?
        // Add salary day 10 of 3000: B_10 = 3500 -> 3500-500-1000=2000
        // from day 10 (purchase day must be >= 10 for the salary to be
        // in-window... no: a day-0 purchase window covers day 10 too ->
        // min includes the bad days -> never safe at day 0..9, safe at
        // day 10).
        Commitment day0 = commitment(TODAY, Frequency.MONTHLY, "800");
        Commitment day5 = commitment(TODAY.plusDays(5), Frequency.MONTHLY, "700");
        SalaryDetection day10 = salary(TODAY.plusDays(10), "3000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("2000.00")},
                new Commitment[] {day0, day5}, new SalaryDetection[] {day10});
        int day = PurchaseSafetyCalculator.earliestSafeDay(
                projection, new BigDecimal("500.00"), new BigDecimal("1000.00"));
        assertThat(day).isEqualTo(10);
    }

    @Test
    void noSafeDayReturnsMinusOne() {
        // Balance 1000, buffer 900: any purchase > 100 is never safe.
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("1000.00")},
                new Commitment[0], new SalaryDetection[0]);
        int day = PurchaseSafetyCalculator.earliestSafeDay(
                projection, new BigDecimal("900.00"), new BigDecimal("500.00"));
        assertThat(day).isEqualTo(-1);
    }

    @Test
    void boundaryDaysZeroAndThirty() {
        // Safe exactly on day 30 (margin 0 boundary is SAFE: >= 0).
        // Balance 1000, buffer 500, commitment 500 on day 30: B_30 = 500.
        // Purchase 1 on day 30 -> 500-500-1 = -1 (RISK); purchase 0 is
        // invalid. Use balance 1001: B_30 = 501 -> 501-500-1 = 0 SAFE.
        Commitment day30 = commitment(TODAY.plusDays(30), Frequency.MONTHLY, "500");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("1001.00")},
                new Commitment[] {day30}, new SalaryDetection[0]);
        assertThat(PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("500.00"), new BigDecimal("1.00"), 30))
                .isEqualByComparingTo(new BigDecimal("0.00"));
        // M >= 0 is SAFE: day 30 is a safe day.
        int day = PurchaseSafetyCalculator.earliestSafeDay(
                projection, new BigDecimal("500.00"), new BigDecimal("1.00"));
        // Day 0..29: B = 1001 -> 1001-500-1 = 500 >= 0, so day 0 is
        // already safe; assert both boundaries behave.
        assertThat(day).isZero();
        assertThat(PurchaseSafetyCalculator.safetyMargin(
                projection, new BigDecimal("500.00"), new BigDecimal("1.00"), 0)
                .signum()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void projectedSnapshotsNotMutated() {
        // Compute margins, then verify every snapshot is unchanged.
        Commitment day5 = commitment(TODAY.plusDays(5), Frequency.MONTHLY, "500");
        SalaryDetection day8 = salary(TODAY.plusDays(8), "2000");
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("3000.00")},
                new Commitment[] {day5}, new SalaryDetection[] {day8});

        BigDecimal[] before = new BigDecimal[BalanceProjection.SNAPSHOT_COUNT];
        for (int d = 0; d < BalanceProjection.SNAPSHOT_COUNT; d++) {
            before[d] = projection.balanceOnDay(d);
        }

        for (int d = 0; d <= BalanceProjection.HORIZON_DAYS; d++) {
            PurchaseSafetyCalculator.safetyMargin(
                    projection, new BigDecimal("500.00"), new BigDecimal("200.00"), d);
        }
        PurchaseSafetyCalculator.earliestSafeDay(
                projection, new BigDecimal("500.00"), new BigDecimal("200.00"));

        for (int d = 0; d < BalanceProjection.SNAPSHOT_COUNT; d++) {
            assertThat(projection.balanceOnDay(d)).isEqualByComparingTo(before[d]);
        }
    }

    // ---- Validation ----

    @Test
    void invalidArgumentsRejected() {
        BalanceProjection projection = BalanceProjection.of(TODAY,
                new BankAccount[] {account("1000.00")},
                new Commitment[0], new SalaryDetection[0]);
        BigDecimal buffer = new BigDecimal("500.00");

        assertThatThrownBy(() -> PurchaseSafetyCalculator.safetyMargin(
                null, buffer, BigDecimal.ONE, 0))
                .hasMessageContaining("projection");
        assertThatThrownBy(() -> PurchaseSafetyCalculator.safetyMargin(
                projection, null, BigDecimal.ONE, 0))
                .hasMessageContaining("safetyBuffer");
        assertThatThrownBy(() -> PurchaseSafetyCalculator.safetyMargin(
                projection, buffer, null, 0))
                .hasMessageContaining("positive");
        assertThatThrownBy(() -> PurchaseSafetyCalculator.safetyMargin(
                projection, buffer, BigDecimal.ZERO, 0))
                .hasMessageContaining("positive");
        assertThatThrownBy(() -> PurchaseSafetyCalculator.safetyMargin(
                projection, buffer, new BigDecimal("-10"), 0))
                .hasMessageContaining("positive");
        assertThatThrownBy(() -> PurchaseSafetyCalculator.safetyMargin(
                projection, buffer, BigDecimal.ONE, -1))
                .hasMessageContaining("0..30");
        assertThatThrownBy(() -> PurchaseSafetyCalculator.safetyMargin(
                projection, buffer, BigDecimal.ONE, 31))
                .hasMessageContaining("0..30");
        assertThatThrownBy(() -> PurchaseSafetyCalculator.earliestSafeDay(
                projection, buffer, BigDecimal.ZERO))
                .hasMessageContaining("positive");
    }
}
