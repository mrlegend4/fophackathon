package com.commitwise.api;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.detection.gemini.GeminiClient;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP-level workflow test with a mocked GeminiClient: run detection,
 * list pending, confirm, list active commitments, and the auth/ownership/
 * state-conflict error paths. No real Gemini API calls are made. Each
 * test class instance gets an isolated data directory; the tests also
 * restart the store layer over the same files to prove persistence.
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/api-test-data",
        "seed.data.skip=false"
})
@AutoConfigureMockMvc
class CommitmentWorkflowApiTest {

    @TestConfiguration
    static class MockGeminiConfig {
        @Bean
        @Primary
        GeminiClient geminiClient() {
            return Mockito.mock(GeminiClient.class);
        }
    }

    private static final String USER_HEADER = "X-User-Id";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private GeminiClient gemini;

    @Autowired
    private AppUserFileStore users;

    @Autowired
    private BankAccountFileStore bankAccounts;

    @Autowired
    private TransactionFileStore transactions;

    @Autowired
    private CommitmentDetectionFileStore detections;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private Long ownerUserId;
    private Long strangerUserId;

    @BeforeEach
    void setUp() throws Exception {
        Mockito.reset(gemini);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn("{\"findings\":[]}");

        // Fresh isolated data dir for each test method: stop data from one
        // test leaking into another (the store loads at construction time).
        // The dir matches the Spring property set for this JVM run; the
        // delete+recreate still isolates methods within the class.
        Path dataDir = Path.of("target/api-test-data");
        deleteRecursively(dataDir);
        Files.createDirectories(dataDir);

        AppUser owner = users.save(new AppUser("owner@example.com", "Owner"));
        AppUser stranger = users.save(new AppUser("stranger@example.com", "Stranger"));
        strangerUserId = stranger.getId();
        BankAccount account = bankAccounts.save(
                new BankAccount(owner, "Maybank", "**** 1111", "Savings"));
        ownerUserId = owner.getId();

        LocalDate today = LocalDate.now();
        transactions.saveAll(new Transaction[] {
                new Transaction(account, "Netflix", "Subscriptions",
                        new BigDecimal("55.00"), Transaction.Type.EXPENSE,
                        today.minusDays(2)),
                new Transaction(account, "Netflix", "Subscriptions",
                        new BigDecimal("55.00"), Transaction.Type.EXPENSE,
                        today.minusMonths(1).minusDays(2)),
                new Transaction(account, "Netflix", "Subscriptions",
                        new BigDecimal("55.00"), Transaction.Type.EXPENSE,
                        today.minusMonths(2).minusDays(2))
        }, 3);

        long id1 = transactions.count() - 2;
        long id2 = transactions.count() - 1;
        long id3 = transactions.count();
        String geminiResponse = """
                {"findings": [{"merchant": "Netflix", "is_commitment": true,
                "category": "SUBSCRIPTIONS", "amount": 55.0, "frequency": "MONTHLY",
                "confidence": 95, "explanation": "Three identical monthly payments.",
                "transaction_ids": [%d, %d, %d]}]}
                """.formatted(id1, id2, id3);
        when(gemini.generateJson(anyString(), anyString())).thenReturn(geminiResponse);
    }

    @Test
    void fullWorkflowRunPendingConfirmActive() throws Exception {
        // 1. Trigger commitment detection.
        String runJson = mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.candidatesAnalysed").value(1))
                .andExpect(jsonPath("$.newDetections").value(1))
                .andExpect(jsonPath("$.created[0].merchant").value("Netflix"))
                .andExpect(jsonPath("$.created[0].category").value("SUBSCRIPTIONS"))
                .andExpect(jsonPath("$.created[0].status").value("PENDING_CONFIRMATION"))
                .andReturn().getResponse().getContentAsString();
        long detectionId = objectMapper.readTree(runJson)
                .path("created").get(0).path("id").asLong();

        // 2. Retrieve pending detections.
        mockMvc.perform(get("/api/commitment-detections/pending")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(detectionId))
                .andExpect(jsonPath("$[0].merchant").value("Netflix"));

        // 3. Confirm the detection.
        mockMvc.perform(post("/api/commitments/{id}/confirm", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.merchant").value("Netflix"))
                .andExpect(jsonPath("$.amount").value(55.0))
                .andExpect(jsonPath("$.frequency").value("MONTHLY"))
                .andExpect(jsonPath("$.detectionId").value(detectionId));

        // 4. Retrieve active commitments; 5. verify the confirmed one exists.
        mockMvc.perform(get("/api/commitments")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].merchant").value("Netflix"))
                .andExpect(jsonPath("$[0].detectionId").value(detectionId));

        // Pending list is now empty.
        mockMvc.perform(get("/api/commitments/pending")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void confirmedDataSurvivesAStoreRestart() throws Exception {
        String runJson = mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long detectionId = objectMapper.readTree(runJson)
                .path("created").get(0).path("id").asLong();
        mockMvc.perform(post("/api/commitments/{id}/confirm", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated());

        // Simulated restart: brand-new stores over the same text files.
        Path dataDir = Path.of("target/api-test-data");
        AppUserFileStore users2 = new AppUserFileStore(dataDir.toString());
        BankAccountFileStore accounts2 = new BankAccountFileStore(dataDir.toString(), users2);
        CommitmentDetectionFileStore detections2 =
                new CommitmentDetectionFileStore(dataDir.toString(), accounts2);
        CommitmentFileStore commitments2 =
                new CommitmentFileStore(dataDir.toString(), users2, detections2);

        assertThat(commitments2.findByUserIdOrderByNextDueDateAsc(ownerUserId)).hasSize(1);
        assertThat(detections2.findById(detectionId).getStatus())
                .isEqualTo(CommitmentDetection.Status.CONFIRMED);
    }

    @Test
    void missingUserHeaderIsRejected() throws Exception {
        mockMvc.perform(post("/api/commitment-detections/run"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/commitments"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/commitments/1/confirm"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void strangerCannotConfirmAnotherUsersDetection() throws Exception {
        mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated());

        CommitmentDetection[] all = detections.findByUserAndStatusOrderByDateDesc(
                ownerUserId, CommitmentDetection.Status.PENDING_CONFIRMATION);
        long detectionId = all[0].getId();

        // 404, not 403: foreign detection IDs are not revealed.
        mockMvc.perform(post("/api/commitments/{id}/confirm", detectionId)
                        .header(USER_HEADER, strangerUserId))
                .andExpect(status().isNotFound());

        // The owner can still confirm normally afterwards.
        mockMvc.perform(post("/api/commitments/{id}/confirm", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated());
    }

    @Test
    void confirmingAnAlreadyConfirmedDetectionConflicts() throws Exception {
        mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated());
        long detectionId = detections.findByUserAndStatusOrderByDateDesc(
                ownerUserId, CommitmentDetection.Status.PENDING_CONFIRMATION)[0].getId();

        mockMvc.perform(post("/api/commitments/{id}/confirm", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/commitments/{id}/confirm", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isConflict());
    }

    @Test
    void dismissingAnAlreadyDismissedDetectionConflicts() throws Exception {
        mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated());
        long detectionId = detections.findByUserAndStatusOrderByDateDesc(
                ownerUserId, CommitmentDetection.Status.PENDING_CONFIRMATION)[0].getId();

        mockMvc.perform(post("/api/commitments/{id}/dismiss", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISMISSED"));

        // Dismiss is only valid for PENDING_CONFIRMATION; the second dismiss
        // must not silently succeed.
        mockMvc.perform(post("/api/commitments/{id}/dismiss", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isConflict());
    }

    @Test
    void dismissedDetectionDoesNotReappearOnNextRun() throws Exception {
        mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated());
        long detectionId = detections.findByUserAndStatusOrderByDateDesc(
                ownerUserId, CommitmentDetection.Status.PENDING_CONFIRMATION)[0].getId();

        mockMvc.perform(post("/api/commitments/{id}/dismiss", detectionId)
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isOk());

        // Second run: the dismissed merchant must not be re-proposed.
        mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.newDetections").value(0))
                .andExpect(jsonPath("$.pending.length()").value(0));
    }

    @Test
    void runWithoutGeminiKeySurfaces503AndPersistsNothing() throws Exception {
        // Documents the handler contract: a run with no Gemini connection
        // surfaces 503 GEMINI_NOT_CONFIGURED, and nothing is persisted.
        when(gemini.generateJson(anyString(), anyString()))
                .thenThrow(new com.commitwise.detection.gemini.GeminiNotConfiguredException(
                        "GEMINI_API_KEY is not configured."));

        mockMvc.perform(post("/api/commitment-detections/run")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("GEMINI_NOT_CONFIGURED"));

        mockMvc.perform(get("/api/commitment-detections/pending")
                        .header(USER_HEADER, ownerUserId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private static void deleteRecursively(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder())
                    .forEach(p -> {
                        try {
                            Files.delete(p);
                        } catch (Exception ignored) {
                            // best effort; isolated test directory
                        }
                    });
        }
    }
}
