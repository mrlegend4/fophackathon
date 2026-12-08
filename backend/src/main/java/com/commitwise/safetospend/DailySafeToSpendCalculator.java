package com.commitwise.safetospend;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Formula 1 — Daily Safe to Spend: DSS = (B - C - S) / D.
 *
 * <p>Pure arithmetic, no store access, no I/O. All monetary values are
 * BigDecimal; the division uses BigDecimal.valueOf(D) with RoundingMode
 * HALF_UP at scale 2, applied ONLY to the final result. Negative DSS
 * values are preserved (never clamped); overCommitted is derived from the
 * unrounded numerator's signum.</p>
 */
public final class DailySafeToSpendCalculator {

    private DailySafeToSpendCalculator() {
    }

    /**
     * The daily safe-to-spend amount.
     *
     * @param balanceB total available balance across connected accounts
     * @param commitmentsC confirmed commitments due in [today, nextPayday)
     * @param bufferS the user's configured minimum safety buffer
     * @param daysToPaydayD days between today and the next eligible payday
     * @return (B - C - S) / D, rounded HALF_UP to scale 2
     * @throws IllegalArgumentException if D <= 0 or any argument is null
     */
    public static BigDecimal dss(BigDecimal balanceB, BigDecimal commitmentsC,
                                 BigDecimal bufferS, long daysToPaydayD) {
        requireArgument(balanceB, "balanceB");
        requireArgument(commitmentsC, "commitmentsC");
        requireArgument(bufferS, "bufferS");
        if (daysToPaydayD <= 0) {
            throw new IllegalArgumentException(
                    "daysToPaydayD must be positive (got " + daysToPaydayD + ")");
        }
        return numerator(balanceB, commitmentsC, bufferS)
                .divide(BigDecimal.valueOf(daysToPaydayD), 2, RoundingMode.HALF_UP);
    }

    /**
     * Whether the user is over-committed: the unrounded numerator
     * (B - C - S) is negative. Derived from the same values as
     * {@link #dss}; never from the rounded quotient.
     */
    public static boolean overCommitted(BigDecimal balanceB, BigDecimal commitmentsC,
                                        BigDecimal bufferS) {
        requireArgument(balanceB, "balanceB");
        requireArgument(commitmentsC, "commitmentsC");
        requireArgument(bufferS, "bufferS");
        return numerator(balanceB, commitmentsC, bufferS).signum() < 0;
    }

    /** The unrounded numerator (B - C - S); full precision. */
    private static BigDecimal numerator(BigDecimal balanceB, BigDecimal commitmentsC,
                                        BigDecimal bufferS) {
        return balanceB.subtract(commitmentsC).subtract(bufferS);
    }

    private static void requireArgument(BigDecimal value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
    }
}
