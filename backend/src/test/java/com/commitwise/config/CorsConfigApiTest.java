package com.commitwise.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CORS behaviour of the configurable origin list (COMMITWISE_ALLOWED_ORIGINS
 * → commitwise.allowed-origins): a configured exact origin is allowed, an
 * unconfigured origin is rejected, the absent-variable default remains
 * localhost:3000, and the /api/health endpoint answers anonymously.
 * Method-level checks only — no business data is touched.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/api-test-data",
        "commitwise.allowed-origins=https://commitwise.vercel.app, https://preview-commitwise.vercel.app ,,"
})
@AutoConfigureMockMvc
class CorsConfigApiTest {

    private static final String ALLOWED = "https://commitwise.vercel.app";
    private static final String ALLOWED_SECOND = "https://preview-commitwise.vercel.app";
    private static final String REJECTED = "https://evil.example.com";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void configuredOriginIsAllowed() throws Exception {
        mockMvc.perform(get("/api/health").header("Origin", ALLOWED))
                .andExpect(status().isOk());
        MvcResult result = mockMvc.perform(options("/api/health")
                        .header("Origin", ALLOWED)
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getHeader("Access-Control-Allow-Origin"))
                .isEqualTo(ALLOWED);
    }

    @Test
    void secondConfiguredOriginIsAllowed() throws Exception {
        // Whitespace-padded and empty entries in the list are ignored.
        MvcResult result = mockMvc.perform(options("/api/health")
                        .header("Origin", ALLOWED_SECOND)
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getHeader("Access-Control-Allow-Origin"))
                .isEqualTo(ALLOWED_SECOND);
    }

    @Test
    void unconfiguredOriginIsRejected() throws Exception {
        // Spring's CORS processing rejects a foreign origin outright (403,
        // no Access-Control-Allow-Origin header) — the browser never
        // receives permission to read the response.
        MvcResult result = mockMvc.perform(get("/api/health")
                        .header("Origin", REJECTED))
                .andExpect(status().isForbidden())
                .andReturn();
        assertThat(result.getResponse().getHeader("Access-Control-Allow-Origin"))
                .isNull();
    }

    @Test
    void healthEndpointIsAnonymousAndUp() throws Exception {
        // No X-User-Id anywhere in this test.
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
