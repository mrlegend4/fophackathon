package com.commitwise.api;

import com.commitwise.settings.UserSettingsFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level tests for the user-settings endpoints: get missing state,
 * save, update, validation rejections, auth, and user isolation. The
 * Spring context uses the shared test data dir; each test writes only its
 * own user's settings row (user ids 90+, not colliding with demo user 1).
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/api-test-data"
})
@AutoConfigureMockMvc
class UserSettingsApiTest {

    private static final String USER_HEADER = "X-User-Id";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserSettingsFileStore settingsStore;

    @BeforeEach
    void setUp() throws Exception {
        // Clear only the settings file AND the ids this test class writes
        // (91-95) from the shared in-memory store, so each test starts
        // clean without touching other stores' data. The in-memory clear
        // matters: the shared Spring context loads the file once, so a
        // file delete alone leaves rows from a previous class/run alive.
        Path file = Path.of("target/api-test-data/user-settings.txt");
        Files.deleteIfExists(file);
        for (long id = 91L; id <= 95L; id++) {
            settingsStore.deleteByUserId(id);
        }
    }

    @Test
    void missingSettingsReturnsUnconfiguredState() throws Exception {
        mockMvc.perform(get("/api/user-settings").header(USER_HEADER, "91"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(91))
                .andExpect(jsonPath("$.minimumSafetyBuffer").doesNotExist())
                .andExpect(jsonPath("$.minimumSafetyBufferConfigured").value(false));
    }

    @Test
    void saveAndRetrieveSettings() throws Exception {
        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "91")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": 500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(91))
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(500))
                .andExpect(jsonPath("$.minimumSafetyBufferConfigured").value(true));

        mockMvc.perform(get("/api/user-settings").header(USER_HEADER, "91"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(500))
                .andExpect(jsonPath("$.minimumSafetyBufferConfigured").value(true));
    }

    @Test
    void updateExistingSettings() throws Exception {
        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "92")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": 500}"))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "92")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": 800}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(800));

        mockMvc.perform(get("/api/user-settings").header(USER_HEADER, "92"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(800));
    }

    @Test
    void legacySavingsGoalFieldIgnoredWhenSent() throws Exception {
        // Clients that still send the removed monthlySavingsGoal field
        // are tolerated: the request succeeds, the buffer is saved, the
        // goal is neither persisted nor returned.
        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "95")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": 400, \"monthlySavingsGoal\": 300}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(400))
                .andExpect(jsonPath("$.monthlySavingsGoal").doesNotExist());

        mockMvc.perform(get("/api/user-settings").header(USER_HEADER, "95"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(400))
                .andExpect(jsonPath("$.monthlySavingsGoal").doesNotExist());
    }

    @Test
    void missingBufferRejected() throws Exception {
        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "91")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void negativeBufferRejected() throws Exception {
        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "91")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": -50}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void authRequired() throws Exception {
        mockMvc.perform(get("/api/user-settings"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/user-settings")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": 500}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userIsolation() throws Exception {
        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "93")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": 700}"))
                .andExpect(status().isOk());

        // User 94 sees the unconfigured state, never user 93's values.
        mockMvc.perform(get("/api/user-settings").header(USER_HEADER, "94"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(94))
                .andExpect(jsonPath("$.minimumSafetyBufferConfigured").value(false));

        // User 94 cannot overwrite user 93's record either.
        mockMvc.perform(put("/api/user-settings").header(USER_HEADER, "94")
                        .contentType("application/json")
                        .content("{\"minimumSafetyBuffer\": 10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(94));

        mockMvc.perform(get("/api/user-settings").header(USER_HEADER, "93"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(700));
    }
}