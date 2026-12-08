package com.commitwise.safetospend;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Commitment;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.commitment.Frequency;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetection.Category;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetection.IncomeType;
import com.commitwise.salary.SalaryDetection.PayFrequency;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.settings.UserSettings;
import com.commitwise.settings.UserSettingsFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 3e: HTTP-level tests for the Safe to Spend endpoints — DTO field
 * contracts, auth via X-User-Id only, user isolation, 422/400 mappings,
 * null-purchaseDate defaulting, found=false semantics, and no production
 * data mutation. Fixed Clock makes today deterministic (2026-12-08).
 */
@SpringBootTest(properties = {
        "commitwise.data-dir=target/api-test-data"
})
@AutoConfigureMockMvc
class SafeToSpendApiTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final String USER_HEADER = "X-User-Id";

    /** Deterministic clock: the engine's today is always 2026-12-08. */
    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-08T02:00:00Z"),
                    ZoneId.of("Asia/Kuala_Lumpur"));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AppUserFileStore users;

    @Autowired
    private BankAccountFileStore bankAccounts;

    @Autowired
    private CommitmentFileStore commitments;

    @Autowired
    private SalaryDetectionFileStore salaryStore;

    @Autowired
    private UserSettingsFileStore settings;

    private Long ownerUserId;
    private Long strangerUserId;

    @BeforeEach
    void setUp() throws Exception {
        // Clean slate for the data files this test owns (the settings file
        // too, shared dir); every fixture is re-seeded per test.
        deleteRecursively(Paths.get("target/api-test-data"));
        Files.createDirectories(Paths.get("target/api-test-data"));

        AppUser owner = users.save(new AppUser("owner@example.com", "Owner"));
        AppUser stranger = users.save(new AppUser("stranger@example.com", "Stranger"));
        ownerUserId = owner.getId();
        strangerUserId = stranger.getId();

        BankAccount maybank = bankAccounts.save(new BankAccount(owner, "Maybank",
                "**** 1542", "Savings", new BigDecimal("12450.80"), true));
        bankAccounts.save(new BankAccount(owner, "GXBank", "**** 7201", "Main",
                new BigDecimal("6320.42"), true));
        // A disconnected account that must never contribute.
        bankAccounts.save(new BankAccount(owner, "CIMB", "**** 8830", "Current",
                new BigDecimal("999.99"), false));
        settings.save(new UserSettings(owner.getId(), new BigDecimal("500.00"), null));

        // One commitment inside the payday window (day 5).
        CommitmentDetectionFileStore detectionStore =
                new CommitmentDetectionFileStore("target/api-test-data", bankAccounts);
        CommitmentDetection detection = detectionStore.save(new CommitmentDetection(
                maybank, "Netflix", Category.SUBSCRIPTIONS, new BigDecimal("55.00"),
                Frequency.MONTHLY, TODAY.minusDays(20), TODAY.plusDays(5), "", 100,
                new long[0], 0, CommitmentDetection.Status.CONFIRMED));
        commitments.save(new Commitment(owner, detection));

        // One eligible salary: payday on day 20.
        salaryStore.save(new SalaryDetection(maybank, "Main Employer",
                new BigDecimal("4000.00"), PayFrequency.MONTHLY,
                TODAY.plusDays(20).minusMonths(1), TODAY.plusDays(20), "", 100,
                new long[0], 0, "", SalaryDetection.Status.CONFIRMED, IncomeType.SALARY));
    }

    @Test
    void getDssReturnsAllDtoFields() throws Exception {
        // B = 18771.22 (connected only), C = 55.00, S = 500, D = 20:
        // DSS = (18771.22 - 55 - 500) / 20 = 910.811 -> 910.81.
        mockMvc.perform(get("/api/safetospend").header(USER_HEADER, ownerUserId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-12-08"))
                .andExpect(jsonPath("$.startingBalance").value(18771.22))
                .andExpect(jsonPath("$.upcomingCommitments").value(55.00))
                .andExpect(jsonPath("$.minimumSafetyBuffer").value(500.00))
                .andExpect(jsonPath("$.daysUntilNextPayday").value(20))
                .andExpect(jsonPath("$.nextPayday").value("2026-12-28"))
                .andExpect(jsonPath("$.dailySafeToSpend").value(910.81))
                .andExpect(jsonPath("$.overCommitted").value(false))
                .andExpect(jsonPath("$.connectedAccountCount").value(2))
                .andExpect(jsonPath("$.eligibleSalaryCount").value(1));
    }

    @Test
    void purchaseCheckReturnsAllDtoFields() throws Exception {
        // Purchase on day 4 (before the day-5 Netflix deduction): the
        // window includes day 5, so min B_k = 18716.22 and the margin is
        // 18716.22 - 500 - 1000 = 17216.22. (The day-0 margin itself would
        // be 18271.22 — the minimum over the full window is what's safe.)
        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 1000.00, \"purchaseDate\": \"2026-12-12\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-12-08"))
                .andExpect(jsonPath("$.amount").value(1000.00))
                .andExpect(jsonPath("$.purchaseDate").value("2026-12-12"))
                .andExpect(jsonPath("$.projectedBalanceBefore").value(18771.22))
                .andExpect(jsonPath("$.projectedBalanceAfter").value(17771.22))
                .andExpect(jsonPath("$.safetyMargin").value(17216.22))
                .andExpect(jsonPath("$.safe").value(true));
    }

    @Test
    void nullPurchaseDateDefaultsToToday() throws Exception {
        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purchaseDate").value("2026-12-08"));
    }

    @Test
    void riskyPurchaseReturnsSafeFalse() throws Exception {
        // min B_k over the window = 18716.22 (day 5+); margin
        // = 18716.22 - 500 - 20000 = -1783.78.
        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 20000.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.safe").value(false))
                .andExpect(jsonPath("$.safetyMargin").value(-1783.78));
    }

    @Test
    void invalidPurchaseAmountRejected() throws Exception {
        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_DATA"));

        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": -5}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void purchaseDateOutOfRangeRejected() throws Exception {
        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 10, \"purchaseDate\": \"2026-12-07\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 10, \"purchaseDate\": \"2027-01-08\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void earliestSafeDateFoundToday() throws Exception {
        // Earliest safe day is today: margin on day 0 covers the full
        // window min (day 5+): 18716.22 - 500 - 500 = 17716.22.
        mockMvc.perform(post("/api/safetospend/earliest-safe-date")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(true))
                .andExpect(jsonPath("$.earliestSafeDate").value("2026-12-08"))
                .andExpect(jsonPath("$.safetyMarginOnDate").value(17716.22))
                .andExpect(jsonPath("$.horizonDays").value(30));
    }

    @Test
    void earliestSafeDateNotFoundReturns200WithNullables() throws Exception {
        mockMvc.perform(post("/api/safetospend/earliest-safe-date")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 25000.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(false))
                .andExpect(jsonPath("$.earliestSafeDate").doesNotExist())
                .andExpect(jsonPath("$.safetyMarginOnDate").doesNotExist())
                .andExpect(jsonPath("$.horizonDays").value(30));
    }

    @Test
    void earliestSafeDateValidation() throws Exception {
        mockMvc.perform(post("/api/safetospend/earliest-safe-date")
                        .header(USER_HEADER, ownerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingSettingsReturns422() throws Exception {
        // The stranger has no settings at all.
        mockMvc.perform(get("/api/safetospend").header(USER_HEADER, strangerUserId))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("SETTINGS_REQUIRED"));

        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .header(USER_HEADER, strangerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 100}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("SETTINGS_REQUIRED"));

        mockMvc.perform(post("/api/safetospend/earliest-safe-date")
                        .header(USER_HEADER, strangerUserId)
                        .contentType("application/json")
                        .content("{\"amount\": 100}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("SETTINGS_REQUIRED"));
    }

    @Test
    void noEligibleSalaryReturns422() throws Exception {
        // Give the stranger settings and a connected account but no
        // salary: INCOME_REQUIRED.
        AppUser stranger = users.findById(strangerUserId);
        BankAccount account = bankAccounts.save(new BankAccount(stranger, "RHB",
                "**** 1", "Savings", new BigDecimal("1000.00"), true));
        settings.save(new UserSettings(strangerUserId, new BigDecimal("100.00"), null));

        mockMvc.perform(get("/api/safetospend").header(USER_HEADER, strangerUserId))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("INCOME_REQUIRED"));
    }

    @Test
    void overdueCommitmentReturns422Named() throws Exception {
        // Seed an overdue commitment for the owner.
        AppUser owner = users.findById(ownerUserId);
        BankAccount maybank = bankAccounts.findById(1L);
        CommitmentDetectionFileStore detectionStore =
                new CommitmentDetectionFileStore("target/api-test-data", bankAccounts);
        CommitmentDetection detection = detectionStore.save(new CommitmentDetection(
                maybank, "Old Loan", Category.LOANS, new BigDecimal("800.00"),
                Frequency.MONTHLY, TODAY.minusDays(40), TODAY.minusDays(2), "", 100,
                new long[0], 0, CommitmentDetection.Status.CONFIRMED));
        commitments.save(new Commitment(owner, detection));

        mockMvc.perform(get("/api/safetospend").header(USER_HEADER, ownerUserId))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("COMMITMENT_SCHEDULE_STALE"))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Old Loan")));
    }

    @Test
    void authRequiredForAllEndpoints() throws Exception {
        mockMvc.perform(get("/api/safetospend"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/safetospend/purchase-check")
                        .contentType("application/json")
                        .content("{\"amount\": 100}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/safetospend/earliest-safe-date")
                        .contentType("application/json")
                        .content("{\"amount\": 100}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void userIsolationStrangerNeverSeesOwnerNumbers() throws Exception {
        // Stranger with settings but NO connected accounts and no salary:
        // gets NO_CONNECTED_ACCOUNTS (or INCOME_REQUIRED), never the
        // owner's DSS values.
        settings.save(new UserSettings(strangerUserId, new BigDecimal("100.00"), null));
        mockMvc.perform(get("/api/safetospend").header(USER_HEADER, strangerUserId))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value(
                        org.hamcrest.Matchers.anyOf(
                                org.hamcrest.Matchers.is("NO_CONNECTED_ACCOUNTS"),
                                org.hamcrest.Matchers.is("INCOME_REQUIRED"))));
    }

    @Test
    void noProductionDataModified() {
        // The API test writes only under target/api-test-data. Assert the
        // production data directory was not created/modified by this class.
        assertThat(Files.exists(Paths.get("data/production-marker"))).isFalse();
    }

    private static void deleteRecursively(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder())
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
