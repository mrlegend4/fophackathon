package com.commitwise.safetospend;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Stage 3c: Formula 1 — pure arithmetic, HALF_UP scale-2 rounding,
 *  overCommitted from the unrounded numerator. */
class DailySafeToSpendCalculatorTest {

    @Test
    void normalPositiveDss() {
        // (10000 - 975 - 500) / 10 = 852.50 exactly.
        BigDecimal dss = DailySafeToSpendCalculator.dss(
                new BigDecimal("10000.00"), new BigDecimal("975.00"),
                new BigDecimal("500.00"), 10L);
        assertThat(dss).isEqualByComparingTo(new BigDecimal("852.50"));
        assertThat(dss.scale()).isEqualTo(2);
    }

    @Test
    void halfUpRoundingExactCase() {
        // (20956.58 - 975.00 - 500.00) / 30 = 19481.58 / 30
        // = 649.3860... -> 649.39 (HALF_UP).
        BigDecimal dss = DailySafeToSpendCalculator.dss(
                new BigDecimal("20956.58"), new BigDecimal("975.00"),
                new BigDecimal("500.00"), 30L);
        assertThat(dss).isEqualByComparingTo(new BigDecimal("649.39"));
    }

    @Test
    void negativeNumeratorPreservedWithOverCommitted() {
        // (100 - 400 - 200) / 10 = -50.00 — not clamped to zero.
        BigDecimal dss = DailySafeToSpendCalculator.dss(
                new BigDecimal("100.00"), new BigDecimal("400.00"),
                new BigDecimal("200.00"), 10L);
        assertThat(dss).isEqualByComparingTo(new BigDecimal("-50.00"));
        assertThat(DailySafeToSpendCalculator.overCommitted(
                new BigDecimal("100.00"), new BigDecimal("400.00"),
                new BigDecimal("200.00"))).isTrue();
    }

    @Test
    void zeroNumeratorNotOverCommitted() {
        assertThat(DailySafeToSpendCalculator.overCommitted(
                new BigDecimal("900.00"), new BigDecimal("400.00"),
                new BigDecimal("500.00"))).isFalse();
    }

    @Test
    void dayOneDivisor() {
        // D = 1: the whole numerator on one day.
        BigDecimal dss = DailySafeToSpendCalculator.dss(
                new BigDecimal("1000.00"), new BigDecimal("300.00"),
                new BigDecimal("200.00"), 1L);
        assertThat(dss).isEqualByComparingTo(new BigDecimal("500.00"));
    }

    @Test
    void exactDivision() {
        // 900 / 3 = 300 exact.
        BigDecimal dss = DailySafeToSpendCalculator.dss(
                new BigDecimal("900.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, 3L);
        assertThat(dss).isEqualByComparingTo(new BigDecimal("300.00"));
    }

    @Test
    void halfUpRoundsUpAtHalf() {
        // 5 / 2 = 2.5 -> 2.50; 7 / 2 = 3.5 -> 3.50 (HALF_UP at exact half).
        assertThat(DailySafeToSpendCalculator.dss(
                new BigDecimal("5"), BigDecimal.ZERO, BigDecimal.ZERO, 2L))
                .isEqualByComparingTo(new BigDecimal("2.50"));
        assertThat(DailySafeToSpendCalculator.dss(
                new BigDecimal("7"), BigDecimal.ZERO, BigDecimal.ZERO, 2L))
                .isEqualByComparingTo(new BigDecimal("3.50"));
    }

    @Test
    void noFloatingPointArithmetic() {
        // A case that double arithmetic would corrupt: 0.1-style decimals.
        // (0.30 - 0.10 - 0.10) / 3 = 0.0333... -> 0.03.
        BigDecimal dss = DailySafeToSpendCalculator.dss(
                new BigDecimal("0.30"), new BigDecimal("0.10"),
                new BigDecimal("0.10"), 3L);
        assertThat(dss).isEqualByComparingTo(new BigDecimal("0.03"));
        // The result is a BigDecimal (scale 2), never a double.
        assertThat(dss).isInstanceOf(BigDecimal.class);
    }

    @Test
    void invalidDivisorRejected() {
        assertThatThrownBy(() -> DailySafeToSpendCalculator.dss(
                new BigDecimal("100"), BigDecimal.ZERO, BigDecimal.ZERO, 0L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("positive");
        assertThatThrownBy(() -> DailySafeToSpendCalculator.dss(
                new BigDecimal("100"), BigDecimal.ZERO, BigDecimal.ZERO, -5L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nullArgumentsRejected() {
        assertThatThrownBy(() -> DailySafeToSpendCalculator.dss(
                null, BigDecimal.ZERO, BigDecimal.ZERO, 1L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("balanceB");
        assertThatThrownBy(() -> DailySafeToSpendCalculator.dss(
                BigDecimal.ONE, null, BigDecimal.ZERO, 1L))
                .hasMessageContaining("commitmentsC");
        assertThatThrownBy(() -> DailySafeToSpendCalculator.dss(
                BigDecimal.ONE, BigDecimal.ZERO, null, 1L))
                .hasMessageContaining("bufferS");
        assertThatThrownBy(() -> DailySafeToSpendCalculator.overCommitted(
                null, BigDecimal.ZERO, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
