package com.commitwise.safetospend;

import java.math.BigDecimal;

/**
 * Formula 2 — Purchase Safety Margin: M(P,d) = min over k = d..30 of
 * [B_k - R - P_k(d)], and Formula 3 — Earliest Safe Purchase Date:
 * d* = min { d : M(P,d) >= 0 }.
 *
 * <p>Pure functions over an immutable {@link BalanceProjection}: the
 * purchase amount is deducted exactly once on the purchase day and
 * remains reflected in every subsequent day's margin (achieved by
 * subtracting it in each step k >= d — the projection's snapshots are
 * never mutated). Full BigDecimal precision is preserved; no
 * intermediate rounding. Formula 3 evaluates the exact same margin
 * implementation for every candidate day, no simplified variant.</p>
 */
public final class PurchaseSafetyCalculator {

    private PurchaseSafetyCalculator() {
    }

    /**
     * Formula 2: the minimum margin over the evaluation window
     * [purchaseDay, Day 30] when the purchase is made on purchaseDay.
     *
     * @param projection the immutable 31-day balance projection
     * @param safetyBuffer the configured minimum safety reserve (R = S)
     * @param purchaseAmount the planned purchase amount P (positive)
     * @param purchaseDay the day index of the purchase (0..30)
     * @return M(P,d) — the minimum of B_k - R - P for k = d..30
     * @throws IllegalArgumentException for a null argument, a non-positive
     *         amount, or an out-of-range day index (the projection
     *         enforces its own day-index bounds)
     */
    public static BigDecimal safetyMargin(BalanceProjection projection,
                                          BigDecimal safetyBuffer,
                                          BigDecimal purchaseAmount,
                                          int purchaseDay) {
        requireProjection(projection);
        requireArgument(safetyBuffer, "safetyBuffer");
        requireAmount(purchaseAmount);
        requireDayIndex(purchaseDay);

        BigDecimal minimum = null;
        for (int k = purchaseDay; k <= BalanceProjection.HORIZON_DAYS; k++) {
            BigDecimal margin =
                    projection.balanceOnDay(k).subtract(safetyBuffer).subtract(purchaseAmount);
            if (minimum == null || margin.compareTo(minimum) < 0) {
                minimum = margin;
            }
        }
        return minimum;
    }

    /**
     * Formula 3: the earliest day index d in [0, 30] with M(P,d) >= 0,
     * evaluating the exact same margin calculation for every candidate.
     *
     * @return the earliest safe day index, or -1 when no day within the
     *         horizon is safe at this amount
     */
    public static int earliestSafeDay(BalanceProjection projection,
                                      BigDecimal safetyBuffer,
                                      BigDecimal purchaseAmount) {
        requireProjection(projection);
        requireArgument(safetyBuffer, "safetyBuffer");
        requireAmount(purchaseAmount);
        for (int d = 0; d <= BalanceProjection.HORIZON_DAYS; d++) {
            if (safetyMargin(projection, safetyBuffer, purchaseAmount, d).signum() >= 0) {
                return d;
            }
        }
        return -1;
    }

    private static void requireProjection(BalanceProjection projection) {
        if (projection == null) {
            throw new IllegalArgumentException("projection must not be null");
        }
    }

    private static void requireArgument(BigDecimal value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
    }

    private static void requireAmount(BigDecimal purchaseAmount) {
        if (purchaseAmount == null || purchaseAmount.signum() <= 0) {
            throw new IllegalArgumentException(
                    "purchaseAmount must be positive (got " + purchaseAmount + ")");
        }
    }

    private static void requireDayIndex(int day) {
        if (day < 0 || day > BalanceProjection.HORIZON_DAYS) {
            throw new IllegalArgumentException(
                    "purchaseDay must be 0.." + BalanceProjection.HORIZON_DAYS
                    + " (got " + day + ")");
        }
    }
}
