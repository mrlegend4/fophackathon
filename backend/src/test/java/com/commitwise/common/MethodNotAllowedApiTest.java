package com.commitwise.common;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regression tests for the 405 Method Not Allowed mapping: requests with
 * an unsupported HTTP method must return 405 (not 500) while the
 * supported method keeps its existing behavior. Method-level checks do
 * not touch business data, so the shared target-data directory of the
 * API test suite is reused; no fixtures are needed for these paths.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/api-test-data"
})
@AutoConfigureMockMvc
class MethodNotAllowedApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void getOnPostOnlyEndpointReturns405() throws Exception {
        mockMvc.perform(get("/api/safetospend/purchase-check").header("X-User-Id", "1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void getOnEarliestSafeDateReturns405() throws Exception {
        mockMvc.perform(get("/api/safetospend/earliest-safe-date").header("X-User-Id", "1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void deleteOnGetOnlyEndpointReturns405() throws Exception {
        mockMvc.perform(delete("/api/safetospend").header("X-User-Id", "1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void putOnGetOnlyEndpointReturns405() throws Exception {
        mockMvc.perform(put("/api/transactions").header("X-User-Id", "1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void postOnGetOnlyMoneyOverviewReturns405() throws Exception {
        mockMvc.perform(post("/api/money/overview").header("X-User-Id", "1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error").value("METHOD_NOT_ALLOWED"));
    }
}
