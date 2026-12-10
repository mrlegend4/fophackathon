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
 * HTTP-level tests for the preset endpoint. The AdminKeyGuard reads
 * COMMITWISE_ADMIN_KEY from the environment or the .env beside the
 * data dir — in the test JVM neither is present, so every admin
 * endpoint must fail closed with 503: this class pins that contract
 * (auth before any user resolution or preset application). The
 * authenticated happy path is covered end-to-end by the service tests
 * plus the 2B.5 fail-closed suite.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/preset-api-test-data"
})
@AutoConfigureMockMvc
class AdminPresetApiTest {

    private static final Path DATA_DIR = Path.of("target/preset-api-test-data");

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void clean() {
        deleteRecursively(DATA_DIR);
    }

    @Test
    void unconfiguredKeyFailsClosedBeforePresetApplication() throws Exception {
        mockMvc.perform(post("/api/admin/simulator/presets")
                        .header("X-Admin-Key", "anything")
                        .contentType("application/json")
                        .content("{\"preset\":\"HEALTHY_FINANCES\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("ADMIN_NOT_CONFIGURED"));
    }

    @Test
    void unconfiguredKeyFailsClosedOnMissingHeaderToo() throws Exception {
        mockMvc.perform(post("/api/admin/simulator/presets")
                        .contentType("application/json")
                        .content("{\"preset\":\"HEALTHY_FINANCES\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void noSimulatorUserCreatedWhenAuthFailsClosed() throws Exception {
        // The 503 fires before any user resolution: no users file side
        // effects from this request.
        mockMvc.perform(post("/api/admin/simulator/presets")
                        .header("X-Admin-Key", "x")
                        .contentType("application/json")
                        .content("{\"preset\":\"HEALTHY_FINANCES\"}"))
                .andExpect(status().isServiceUnavailable());
        if (Files.exists(DATA_DIR.resolve("users.txt"))) {
            String content = Files.readString(DATA_DIR.resolve("users.txt"));
            if (content.contains("simulator@commitwise.local")) {
                throw new AssertionError("Simulator user created despite auth failing closed");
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
