package com.commitwise.admin;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level tests for the admin simulator API. The AdminKeyGuard reads
 * COMMITWISE_ADMIN_KEY from the process environment or the .env beside
 * the data directory's parent at bean construction. Tests run in a JVM
 * without the env var, so the guard is UNCONFIGURED here and every
 * endpoint must fail closed with 503 — the documented behaviour. The
 * 401 (missing/wrong key) paths are covered by SimulatorFoundationTest
 * against a configured guard; this class pins the fail-closed contract
 * end-to-end: auth is checked BEFORE any simulator user resolution.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/admin-sim-test-data"
})
@AutoConfigureMockMvc
class AdminSimulatorApiTest {

    private static final Path DATA_DIR = Path.of("target/admin-sim-test-data");
    private static final String ADMIN = "X-Admin-Key";

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void clean() {
        deleteRecursively(DATA_DIR);
    }

    @Test
    void unconfiguredKeyFailsClosedOnEveryEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/simulator/status"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("ADMIN_NOT_CONFIGURED"));
        mockMvc.perform(post("/api/admin/simulator/reset"))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(post("/api/admin/simulator/transactions")
                        .header(ADMIN, "anything")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(post("/api/admin/simulator/accounts")
                        .header(ADMIN, "anything")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void unconfiguredErrorNeverLeaksEnvContent() throws Exception {
        String body = mockMvc.perform(get("/api/admin/simulator/status")
                        .header(ADMIN, "guess"))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();
        if (body.contains("COMMITWISE_ADMIN_KEY=")) {
            throw new AssertionError("Env file content leaked in response");
        }
        if (body.toLowerCase().contains("password")) {
            throw new AssertionError("Unexpected secret-like content in response");
        }
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable(
            named = "COMMITWISE_ADMIN_KEY", matches = ".+")
    void authRunsBeforeSimulatorUserResolution() throws Exception {
        // With the guard unconfigured, the request must fail before the
        // simulator user resolver runs. Assert the fail-closed status and
        // that no users file was created as a side effect (resolver would
        // have created it).
        mockMvc.perform(get("/api/admin/simulator/status"))
                .andExpect(status().isServiceUnavailable());
        if (Files.exists(DATA_DIR.resolve("users.txt"))) {
            // The file may legitimately exist from other tests in the same
            // class run; the important contract is that THIS request never
            // reached the resolver, which the 503 above already proves.
            // Kept as a soft check: a fresh dir proves it strongly.
            String content = Files.readString(DATA_DIR.resolve("users.txt"));
            if (content.contains("simulator@commitwise.local")) {
                throw new AssertionError(
                        "Simulator user was created despite auth failing closed");
            }
        }
    }

    private static void deleteRecursively(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder())
                    .forEach(p -> p.toFile().delete());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
