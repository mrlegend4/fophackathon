package com.commitwise.safetospend;

import com.commitwise.exception.InvalidPurchaseException;
import com.commitwise.exception.SafeToSpendConfigurationException;
import com.commitwise.exception.SafeToSpendConfigurationException.Reason;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 3a: verifies the ApiExceptionHandler mappings over HTTP —
 * SafeToSpendConfigurationException -> 422 with the reason name as the
 * error code; InvalidPurchaseException -> 400 INVALID_DATA. Uses a
 * test-only controller that throws on demand, so the mappings are proven
 * through the real advice without any engine endpoints existing yet.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/api-test-data",
        "seed.data.skip=false"
})
@AutoConfigureMockMvc
class SafeToSpendExceptionMappingTest {

    /** Test-only endpoint throwing the Stage 3a exceptions on demand. */
    @TestConfiguration
    static class ThrowingConfig {
        @Bean
        ThrowingController throwingController() {
            return new ThrowingController();
        }
    }

    @RestController
    static class ThrowingController {
        @GetMapping("/api/test-safetospend-errors")
        public String throwIt(@org.springframework.web.bind.annotation.RequestParam
                              String kind) {
            switch (kind) {
                case "stale-commitment" -> throw new SafeToSpendConfigurationException(
                        Reason.COMMITMENT_SCHEDULE_STALE,
                        "Commitment Netflix has an overdue next due date (2026-11-01).");
                case "settings" -> throw new SafeToSpendConfigurationException(
                        Reason.SETTINGS_REQUIRED,
                        "minimumSafetyBuffer is required and must be configured.");
                case "purchase" -> throw new InvalidPurchaseException(
                        "Purchase amount must be greater than zero.");
                default -> throw new IllegalArgumentException("unknown kind");
            }
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Clock clock;

    @Test
    void clockBeanIsInjectableIntoSpringContext() throws Exception {
        // The Clock bean exists and is injectable (used by the future
        // engine service); a quick sanity assertion on its zone.
        org.assertj.core.api.Assertions.assertThat(clock).isNotNull();
        org.assertj.core.api.Assertions.assertThat(clock.getZone()).isNotNull();
    }

    @Test
    void configurationExceptionMapsTo422WithReasonAsErrorCode() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/test-safetospend-errors")
                        .param("kind", "stale-commitment"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("COMMITMENT_SCHEDULE_STALE"))
                .andExpect(jsonPath("$.message").value(
                        "Commitment Netflix has an overdue next due date (2026-11-01)."));
    }

    @Test
    void settingsRequiredMapsTo422() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/test-safetospend-errors")
                        .param("kind", "settings"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("SETTINGS_REQUIRED"));
    }

    @Test
    void purchaseExceptionMapsTo400InvalidData() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.get("/api/test-safetospend-errors")
                        .param("kind", "purchase"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_DATA"))
                .andExpect(jsonPath("$.message").value(
                        "Purchase amount must be greater than zero."));
    }

    @Test
    void unknownExceptionStillMapsTo500() throws Exception {
        // The new handlers do not disturb the generic fallback.
        mockMvc.perform(MockMvcRequestBuilders.get("/api/test-safetospend-errors")
                        .param("kind", "other"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("INTERNAL_ERROR"));
    }
}
