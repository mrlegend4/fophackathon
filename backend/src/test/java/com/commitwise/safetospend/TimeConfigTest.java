package com.commitwise.safetospend;

import com.commitwise.config.TimeConfig;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/** Stage 3a: the Clock bean exists, resolves the zone's today, and a
 *  fixed clock produces deterministic dates for future engine tests. */
class TimeConfigTest {

    @Test
    void clockBeanResolvesCurrentTime() {
        Clock clock = new TimeConfig().clock();
        Instant before = Instant.now();
        Instant fromBean = clock.instant();
        Instant after = Instant.now();
        // The bean reads real time (not before the call, not after).
        assertThat(!fromBean.isBefore(before) && !fromBean.isAfter(after)).isTrue();
    }

    @Test
    void fixedClockGivesDeterministicToday() {
        Clock fixed = Clock.fixed(
                Instant.parse("2026-12-08T10:15:30Z"),
                ZoneId.of("Asia/Kuala_Lumpur"));
        LocalDate today = LocalDate.now(fixed);
        assertThat(today).isEqualTo(LocalDate.of(2026, 12, 8));
        // Stable across repeated reads.
        assertThat(LocalDate.now(fixed)).isEqualTo(today);
    }
}
