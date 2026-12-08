package com.commitwise.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the application Clock so date-sensitive logic (the Safe to
 * Spend engine) resolves "today" exactly once per request and tests can
 * inject a fixed clock for deterministic dates.
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
