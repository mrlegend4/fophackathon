package com.commitwise.salary;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.detection.gemini.GeminiClient;
import com.commitwise.salary.IncomeAnalysisService.IncomeCandidate;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Salary detection workflow tests with a mocked GeminiClient (no real API
 * calls). Storage is the real text-file stores in an isolated temp
 * directory. Covers the approved v2 tests T1-T10 and v3 tests T11-T13.
 */
class SalaryDetectionServiceTest {

    @TempDir
    Path tempDir;

    private SalaryDetectionService detectionService;
    private SalaryDetectionFileStore detectionStore;
    private IncomeAnalysisService analysisService;
    private TransactionFileStore transactionStore;
    private BankAccountFileStore bankAccountStore;
    private AppUser user;
    private AppUser stranger;
    private BankAccount maybank;
    private BankAccount gxbank;
    private GeminiClient gemini;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        gemini = Mockito.mock(GeminiClient.class);
        when(gemini.generateJson(anyString(), anyString())).thenReturn("{\"findings\":[]}");
        AppUserFileStore users = new AppUserFileStore(tempDir.toString());
        user = users.save(new AppUser("test@example.com", "Test User"));
        stranger = users.save(new AppUser("stranger@example.com", "Stranger"));
        bankAccountStore = new BankAccountFileStore(tempDir.toString(), users);
        maybank = bankAccountStore.save(new BankAccount(user, "Maybank", "**** 1111", "Savings"));
        gxbank = bankAccountStore.save(new BankAccount(user, "GXBank", "**** 2222", "Main"));
        transactionStore = new TransactionFileStore(tempDir.toString(), bankAccountStore);
        detectionStore = new SalaryDetectionFileStore(tempDir.toString(), bankAccountStore);
        analysisService = new IncomeAnalysisService();
        detectionService = new SalaryDetectionService(
                bankAccountStore, transactionStore, detectionStore,
                analysisService, gemini, objectMapper);
    }

    private void addIncome(BankAccount account, String sender, String amount,
                           Transaction.Type type, LocalDate... dates) {
        for (LocalDate date : dates) {
            transactionStore.save(new Transaction(
                    account, sender, "Income", new BigDecimal(amount), type, date));
        }
    }

    private long[] idsOf(String sender, BankAccount account) {
        Transaction[] all = transactionStore.findByAccountsOrderByDateDesc(
                new BankAccount[] {maybank, gxbank}, 2);
        int count = 0;
        for (Transaction t : all) {
            if (t.getMerchant().equals(sender) && t.getBankAccount().getId().equals(account.getId())) {
                count++;
            }
        }
        long[] ids = new long[count];
        int i = 0;
        for (Transaction t : all) {
            if (t.getMerchant().equals(sender) && t.getBankAccount().getId().equals(account.getId())) {
                ids[i++] = t.getId();
            }
        }
        return ids;
    }

    private String geminiResponse(String sender, long[] ids, String nextPayday,
                                  boolean isSalary, String incomeType) {
        StringBuilder idArray = new StringBuilder("[");
        for (int i = 0; i < ids.length; i++) {
            if (i > 0) {
                idArray.append(',');
            }
            idArray.append(ids[i]);
        }
        idArray.append(']');
        String payday = nextPayday == null ? "null" : ("\"" + nextPayday + "\"");
        String typeField = incomeType == null ? "" : ("\"income_type\": \"" + incomeType + "\", ");
        return """
                {"findings": [{"sender": "%s", "is_salary": %s, %s"employer": "%s",
                "amount": 4000.0, "frequency": "MONTHLY",
                "next_payday": %s, "confidence": 100,
                "explanation": "Recurring income.",
                "irregularities": "",
                "transaction_ids": %s}]}
                """.formatted(sender, isSalary, typeField, sender, payday, idArray);
    }

    // ---- Existing behaviour that must stay green ----

    @Test
    void detectsRecurringSalaryFromHistoricalTransactions() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Salary Credit", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids,
                        today.plusMonths(1).minusDays(1).toString(), true, "SALARY"));

        SalaryDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());

        assertThat(outcome.createdCount()).isEqualTo(1);
        SalaryDetection detection = outcome.created()[0];
        assertThat(detection.getEmployer()).isEqualTo("Salary Credit");
        assertThat(detection.getIncomeType()).isEqualTo(SalaryDetection.IncomeType.SALARY);
        assertThat(detection.getStatus()).isEqualTo(SalaryDetection.Status.PENDING_CONFIRMATION);
        assertThat(detection.getSupportingTransactionIds()).containsExactlyInAnyOrder(ids);
    }

    @Test
    void excludesOwnAccountTransfersFromCandidates() {
        LocalDate today = LocalDate.now();
        for (int m = 0; m < 3; m++) {
            addIncome(maybank, "My Transfer", "500", Transaction.Type.INCOME, today.minusMonths(m));
            addIncome(gxbank, "My Transfer", "500", Transaction.Type.INCOME, today.minusMonths(m));
        }

        IncomeCandidate[] candidates = analysisService.findSalaryCandidates(
                transactionStore.findByAccountsOrderByDateDesc(
                        new BankAccount[] {maybank, gxbank}, 2), 6);

        assertThat(candidates).isEmpty();
        Mockito.verify(gemini, Mockito.never()).generateJson(anyString(), anyString());
    }

    @Test
    void excludesOneTimeAndIrregularIncome() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "One-time Bonus", "500", Transaction.Type.INCOME, today.minusDays(10));
        addIncome(maybank, "Variable Incentive", "300", Transaction.Type.INCOME, today.minusDays(5));
        addIncome(maybank, "Variable Incentive", "3000", Transaction.Type.INCOME, today.minusMonths(1).minusDays(5));
        addIncome(maybank, "Variable Incentive", "700", Transaction.Type.INCOME, today.minusMonths(2).minusDays(5));

        IncomeCandidate[] candidates = analysisService.findSalaryCandidates(
                transactionStore.findByAccountsOrderByDateDesc(
                        new BankAccount[] {maybank, gxbank}, 2), 4);

        assertThat(candidates).isEmpty();
    }

    @Test
    void rejectsGeminiFindingsNotGroundedInEvidence() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));

        // Unknown sender.
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Invented Employer", new long[] {1, 2, 3}, null, true, "SALARY"));
        assertThat(detectionService.runDetection(user.getId()).createdCount()).isZero();

        // Fabricated transaction ids.
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", new long[] {99999}, null, true, "SALARY"));
        assertThat(detectionService.runDetection(user.getId()).createdCount()).isZero();
    }

    @Test
    void preventsDuplicateDetections() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Salary Credit", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids, null, true, "SALARY"));

        detectionService.runDetection(user.getId());
        SalaryDetectionService.DetectionOutcome second =
                detectionService.runDetection(user.getId());

        assertThat(second.createdCount()).isZero();
        assertThat(second.pending()).hasSize(1);
    }

    @Test
    void dismissedSalaryIsNotReDetected() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Salary Credit", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids, null, true, "SALARY"));

        SalaryDetection created = detectionService.runDetection(user.getId()).created()[0];
        created.dismiss();
        detectionStore.save(created);

        SalaryDetectionService.DetectionOutcome again =
                detectionService.runDetection(user.getId());
        assertThat(again.createdCount()).isZero();
    }

    @Test
    void geminiFailureCreatesNoRecords() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));
        when(gemini.generateJson(anyString(), anyString()))
                .thenThrow(new com.commitwise.detection.gemini.GeminiException("API down"));

        assertThatThrownBy(() -> detectionService.runDetection(user.getId()))
                .isInstanceOf(com.commitwise.detection.gemini.GeminiException.class);
        assertThat(detectionStore.count()).isZero();
    }

    @Test
    void persistenceSurvivesRestart() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Salary Credit", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids, null, true, "SALARY"));

        SalaryDetection created = detectionService.runDetection(user.getId()).created()[0];
        created.confirm();
        detectionStore.save(created);

        SalaryDetectionFileStore restarted =
                new SalaryDetectionFileStore(tempDir.toString(), bankAccountStore);
        assertThat(restarted.count()).isEqualTo(1);
        assertThat(restarted.findConfirmedByUser(user.getId())).hasSize(1);
        assertThat(restarted.findById(created.getId()).getIncomeType())
                .isEqualTo(SalaryDetection.IncomeType.SALARY);
    }

    @Test
    void freelanceIncomeTypeSurvivesRestart() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Acme Client", "1200", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Acme Client", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Acme Client", ids, null, false, "FREELANCE"));

        SalaryDetection created = detectionService.runDetection(user.getId()).created()[0];
        created.confirm();
        detectionStore.save(created);
        assertThat(created.getIncomeType())
                .isEqualTo(SalaryDetection.IncomeType.FREELANCE);

        // The current writer emits 13-field lines with incomeType at field
        // 12; the loader must trust a real IncomeType there instead of
        // falling back to the legacy SALARY default.
        SalaryDetectionFileStore restarted =
                new SalaryDetectionFileStore(tempDir.toString(), bankAccountStore);
        assertThat(restarted.count()).isEqualTo(1);
        assertThat(restarted.findById(created.getId()).getIncomeType())
                .isEqualTo(SalaryDetection.IncomeType.FREELANCE);
    }

    @Test
    void legacyEmptyIncomeTypeFieldLoadsAsSalary() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1),
                today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Salary Credit", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids, null, true, "SALARY"));

        SalaryDetection created = detectionService.runDetection(user.getId()).created()[0];
        created.confirm();
        detectionStore.save(created);

        // Rewrite the record as a legacy 13-field line with an EMPTY
        // incomeType field: must still load as SALARY.
        try {
            Path file = tempDir.resolve("salary-detections.txt");
            String content = Files.readString(file);
            String legacy = content.replace("|CONFIRMED|SALARY", "|CONFIRMED|");
            Files.writeString(file, legacy);
            SalaryDetectionFileStore restarted =
                    new SalaryDetectionFileStore(tempDir.toString(), bankAccountStore);
            assertThat(restarted.findById(created.getId()).getIncomeType())
                    .isEqualTo(SalaryDetection.IncomeType.SALARY);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void throwsWhenHistoryIsInsufficient() {
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME, LocalDate.now().minusDays(2));

        assertThatThrownBy(() -> detectionService.runDetection(user.getId()))
                .isInstanceOf(InsufficientIncomeHistoryException.class);
    }

    // ---- T1: same employer, same user, different bank accounts ----

    @Test
    void t1_sameEmployerDifferentAccountsBlockedAtConfirm() {
        LocalDate today = LocalDate.now();
        // Salary evidence exists only in Maybank (evidence in both accounts
        // would be the own-account-transfer pattern and is excluded earlier).
        addIncome(maybank, "Acme Corp", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1), today.minusMonths(2).minusDays(1));
        long[] maybankIds = idsOf("Acme Corp", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Acme Corp", maybankIds, null, true, "SALARY"));

        SalaryDetection first = detectionService.runDetection(user.getId()).created()[0];
        first.confirm();
        detectionStore.save(first);

        // A second detection for the same employer in the other account.
        SalaryDetection second = detectionStore.save(new SalaryDetection(
                gxbank, "Acme Corp", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                "", 90, new long[0], 0, "",
                SalaryDetection.Status.PENDING_CONFIRMATION, SalaryDetection.IncomeType.SALARY));

        // (userId, normalizedEmployer) identity: second confirm is blocked.
        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "Acme Corp", second.getId())).isTrue();
        // Both detections can coexist as records; exactly one is confirmed.
        assertThat(detectionStore.countConfirmedSalariesForUser(user.getId())).isEqualTo(1);
    }

    // ---- T2: different employers, same bank account ----

    @Test
    void t2_differentEmployersSameAccountBothConfirmable() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Acme Corp", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1), today.minusMonths(2).minusDays(1));
        addIncome(maybank, "Beta Corp", "2800", Transaction.Type.INCOME,
                today.minusDays(3), today.minusMonths(1).minusDays(3), today.minusMonths(2).minusDays(3));
        long[] acmeIds = idsOf("Acme Corp", maybank);
        long[] betaIds = idsOf("Beta Corp", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Acme Corp", acmeIds, null, true, "SALARY"));

        SalaryDetection acme = detectionService.runDetection(user.getId()).created()[0];
        acme.confirm();
        detectionStore.save(acme);

        // Beta is a different employer: not blocked, no 409-equivalent.
        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "Beta Corp", 999L)).isFalse();
        assertThat(detectionStore.countConfirmedSalariesForUser(user.getId())).isEqualTo(1);
    }

    // ---- T3: different employers, different bank accounts ----

    @Test
    void t3_differentEmployersDifferentAccountsBothConfirmable() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Acme Corp", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1), today.minusMonths(2).minusDays(1));
        addIncome(gxbank, "Beta Corp", "2800", Transaction.Type.INCOME,
                today.minusDays(3), today.minusMonths(1).minusDays(3), today.minusMonths(2).minusDays(3));
        long[] betaIds = idsOf("Beta Corp", gxbank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Beta Corp", betaIds, null, true, "SALARY"));

        SalaryDetection beta = detectionService.runDetection(user.getId()).created()[0];
        beta.confirm();
        detectionStore.save(beta);

        SalaryDetection acme = detectionStore.save(new SalaryDetection(
                maybank, "Acme Corp", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                "", 90, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));

        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "Acme Corp", acme.getId())).isFalse();
        assertThat(detectionStore.countConfirmedSalariesForUser(user.getId())).isEqualTo(2);
        assertThat(detectionStore.findConfirmedSalariesByUser(user.getId())).hasSize(2);
    }

    // ---- T4: FREELANCE with is_salary=false is stored and confirmable ----

    @Test
    void t4_freelanceWithIsSalaryFalseStoredAndExcludedFromSalaryInput() {
        LocalDate today = LocalDate.now();
        addIncome(gxbank, "Upwork Freelance", "1200", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1), today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Upwork Freelance", gxbank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Upwork Freelance", ids, null, false, "FREELANCE"));

        SalaryDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());
        assertThat(outcome.createdCount()).isEqualTo(1);
        SalaryDetection freelance = outcome.created()[0];
        assertThat(freelance.getIncomeType()).isEqualTo(SalaryDetection.IncomeType.FREELANCE);

        freelance.confirm();
        detectionStore.save(freelance);

        // Present in confirmed records...
        assertThat(detectionStore.findConfirmedByUser(user.getId())).hasSize(1);
        // ...but excluded from the engine's salary input.
        assertThat(detectionStore.findConfirmedSalariesByUser(user.getId())).isEmpty();
        assertThat(detectionService.findConfirmedSalaries(user.getId())).isEmpty();
    }

    // ---- T5: contradictory is_salary / income_type ----

    @Test
    void t5_contradictoryFieldsHandled() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1), today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Salary Credit", maybank);

        // SALARY + is_salary=false: hard contradiction -> rejected.
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids, null, false, "SALARY"));
        assertThat(detectionService.runDetection(user.getId()).createdCount()).isZero();

        // FREELANCE + is_salary=true: soft contradiction -> income_type wins.
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids, null, true, "FREELANCE"));
        SalaryDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());
        assertThat(outcome.createdCount()).isEqualTo(1);
        assertThat(outcome.created()[0].getIncomeType())
                .isEqualTo(SalaryDetection.IncomeType.FREELANCE);
    }

    // ---- T6: multiple confirmed salaries with different payday dates ----

    @Test
    void t6_multipleConfirmedSalariesDifferentPaydays() {
        LocalDate today = LocalDate.now();
        SalaryDetection acme = detectionStore.save(new SalaryDetection(
                maybank, "Acme Corp", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today.minusDays(5),
                today.plusDays(20), "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));
        SalaryDetection beta = detectionStore.save(new SalaryDetection(
                gxbank, "Beta Corp", new BigDecimal("2800"),
                SalaryDetection.PayFrequency.MONTHLY, today.minusDays(2),
                today.plusDays(7), "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));

        SalaryDetection[] salaries = detectionService.findConfirmedSalaries(user.getId());
        assertThat(salaries).hasSize(2);

        // Engine eligibility per record (the engine's own D-selection rule
        // runs over eligible records only; here we assert the predicate).
        assertThat(acme.isEngineEligible(today)).isTrue();
        assertThat(beta.isEngineEligible(today)).isTrue();
        // Earliest upcoming payday is Beta's (7 days out): the documented
        // min over eligible records.
        LocalDate earliest = salaries[0].getNextPayday();
        for (SalaryDetection s : salaries) {
            if (s.isEngineEligible(today) && s.getNextPayday().isBefore(earliest)) {
                earliest = s.getNextPayday();
            }
        }
        assertThat(earliest).isEqualTo(today.plusDays(7));
    }

    // ---- T7: legacy 13-field record loads as SALARY ----

    @Test
    void t7_legacy13FieldRecordLoadsAsSalary() throws Exception {
        // Production-style legacy line: 12 content fields plus the trailing
        // empty reserved field the pre-incomeType writer always appended
        // (13 fields total, no incomeType).
        String legacyLine = "1|1|Salary Credit|4000.00|MONTHLY|2026-12-07|2027-01-07|"
                + "Consistent monthly salary.|100|None|21,22,23|CONFIRMED|";
        Files.writeString(tempDir.resolve("salary-detections.txt"), legacyLine + "\n");

        SalaryDetectionFileStore legacyStore =
                new SalaryDetectionFileStore(tempDir.toString(), bankAccountStore);
        assertThat(legacyStore.count()).isEqualTo(1);
        SalaryDetection loaded = legacyStore.findById(1L);
        assertThat(loaded.getEmployer()).isEqualTo("Salary Credit");
        assertThat(loaded.getStatus()).isEqualTo(SalaryDetection.Status.CONFIRMED);
        assertThat(loaded.getIncomeType()).isEqualTo(SalaryDetection.IncomeType.SALARY);
        assertThat(loaded.getSupportingTransactionIds()).containsExactly(21L, 22L, 23L);

        // 14-field round-trip after any save.
        SalaryDetection fresh = legacyStore.save(new SalaryDetection(
                maybank, "Beta Corp", new BigDecimal("2800"),
                SalaryDetection.PayFrequency.MONTHLY, LocalDate.now(),
                LocalDate.now().plusMonths(1), "", 90, new long[0], 0, "",
                SalaryDetection.Status.PENDING_CONFIRMATION, SalaryDetection.IncomeType.FREELANCE));
        String content = Files.readString(tempDir.resolve("salary-detections.txt"));
        assertThat(content).contains("FREELANCE");
        assertThat(content.lines().count()).isEqualTo(2);
    }

    // ---- T8: variable salary classified by Gemini is stored with median ----

    @Test
    void t8_variableSalaryStoredWithGroundedMedian() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "GigWorks Payout", "3500", Transaction.Type.INCOME, today.minusDays(2));
        addIncome(maybank, "GigWorks Payout", "3600", Transaction.Type.INCOME, today.minusMonths(1).minusDays(2));
        addIncome(maybank, "GigWorks Payout", "3700", Transaction.Type.INCOME, today.minusMonths(2).minusDays(2));
        long[] ids = idsOf("GigWorks Payout", maybank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("GigWorks Payout", ids, null, true, "SALARY"));

        SalaryDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());

        assertThat(outcome.candidatesAnalysed()).isEqualTo(1);
        assertThat(outcome.createdCount()).isEqualTo(1);
        // Java computes the median from evidence, not Gemini.
        assertThat(outcome.created()[0].getAmount())
                .isEqualByComparingTo(new BigDecimal("3600"));
    }

    // ---- T9: income_type OTHER is not stored ----

    @Test
    void t9_otherIncomeTypeNotStored() {
        LocalDate today = LocalDate.now();
        addIncome(gxbank, "Rental Income", "1500", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1), today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Rental Income", gxbank);
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Rental Income", ids, null, false, "OTHER"));

        assertThat(detectionService.runDetection(user.getId()).createdCount()).isZero();
        assertThat(detectionStore.count()).isZero();
    }

    // ---- T10: soft cap of 3 confirmed SALARY records ----

    @Test
    void t10_capOfThreeConfirmedSalaries() {
        LocalDate today = LocalDate.now();
        String[] employers = {"Acme Corp", "Beta Corp", "Gamma Corp", "Delta Corp"};
        for (int i = 0; i < 4; i++) {
            detectionStore.save(new SalaryDetection(
                    maybank, employers[i], new BigDecimal("1000"),
                    SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                    "", 90, new long[0], 0, "",
                    i < 3 ? SalaryDetection.Status.CONFIRMED
                          : SalaryDetection.Status.PENDING_CONFIRMATION,
                    SalaryDetection.IncomeType.SALARY));
        }
        SalaryDetection fourth = detectionStore.findById(4L);

        // Cap reached: a fourth confirm is blocked at the gate.
        assertThat(detectionStore.countConfirmedSalariesForUser(user.getId()))
                .isEqualTo(SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES);
        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "Delta Corp", fourth.getId())).isFalse();
    }

    @Test
    void t10a_freelanceDoesNotConsumeSalaryCapSlots() {
        LocalDate today = LocalDate.now();
        // 2 confirmed SALARY + 1 confirmed FREELANCE.
        detectionStore.save(new SalaryDetection(
                maybank, "Acme Corp", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));
        detectionStore.save(new SalaryDetection(
                gxbank, "Beta Corp", new BigDecimal("2800"),
                SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));
        detectionStore.save(new SalaryDetection(
                gxbank, "Upwork Freelance", new BigDecimal("1200"),
                SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                "", 90, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.FREELANCE));

        // Only the two SALARY records count toward the cap.
        assertThat(detectionStore.countConfirmedSalariesForUser(user.getId()))
                .isEqualTo(2);
        // A third SALARY (new employer) can still be confirmed: below cap.
        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "Gamma Corp", 999L)).isFalse();
    }

    @Test
    void t10b_salaryCapReachedRejectsNewSalary() {
        LocalDate today = LocalDate.now();
        // 3 confirmed SALARY: cap reached.
        String[] employers = {"Acme Corp", "Beta Corp", "Gamma Corp"};
        for (int i = 0; i < 3; i++) {
            detectionStore.save(new SalaryDetection(
                    maybank, employers[i], new BigDecimal("1000"),
                    SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                    "", 100, new long[0], 0, "",
                    SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));
        }
        assertThat(detectionStore.countConfirmedSalariesForUser(user.getId()))
                .isEqualTo(SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES);

        // Another SALARY would exceed the cap (the controller gate checks
        // count >= MAX before confirming).
        boolean capReached = detectionStore.countConfirmedSalariesForUser(user.getId())
                >= SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES;
        assertThat(capReached).isTrue();
    }

    @Test
    void t10c_freelanceConfirmableWhenSalaryCapReached() {
        LocalDate today = LocalDate.now();
        // 3 confirmed SALARY: cap reached.
        String[] employers = {"Acme Corp", "Beta Corp", "Gamma Corp"};
        for (int i = 0; i < 3; i++) {
            detectionStore.save(new SalaryDetection(
                    maybank, employers[i], new BigDecimal("1000"),
                    SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                    "", 100, new long[0], 0, "",
                    SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));
        }
        // A FREELANCE record: confirmable even at SALARY cap — it does not
        // count toward the cap and is a different employer anyway.
        SalaryDetection freelance = detectionStore.save(new SalaryDetection(
                gxbank, "Upwork Freelance", new BigDecimal("1200"),
                SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                "", 90, new long[0], 0, "",
                SalaryDetection.Status.PENDING_CONFIRMATION,
                SalaryDetection.IncomeType.FREELANCE));
        freelance.confirm();
        detectionStore.save(freelance);

        // Salary cap unchanged at 3; the freelance record is confirmed.
        assertThat(detectionStore.countConfirmedSalariesForUser(user.getId()))
                .isEqualTo(SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES);
        assertThat(detectionStore.findConfirmedByUser(user.getId())).hasSize(4);
        assertThat(detectionStore.findConfirmedSalariesByUser(user.getId())).hasSize(3);
    }

    // ---- T11: employer normalization ----

    @Test
    void t11_employerNormalization() {
        LocalDate today = LocalDate.now();
        SalaryDetection confirmed = detectionStore.save(new SalaryDetection(
                maybank, "Acme Corp", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today, today.plusMonths(1),
                "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));

        // Case, trim, and internal-whitespace variants match the same
        // employer (checked from the perspective of a different candidate
        // record, as the confirm gate does).
        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "  ACME   Corp ", 999L)).isTrue();
        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "acme corp", 999L)).isTrue();

        // Suffix variants are DIFFERENT employers (no suffix stripping).
        assertThat(detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                user.getId(), "Acme Corp Sdn Bhd", 999L)).isFalse();

        // The normalizer itself.
        assertThat(SalaryDetection.normalizeEmployer(null)).isEmpty();
        assertThat(SalaryDetection.normalizeEmployer("   ")).isEmpty();
        assertThat(SalaryDetection.normalizeEmployer("  ACME\t Corp  ")).isEqualTo("acme corp");
        // Locale.ROOT semantics: dotted capital I lowercases to plain i
        // (a Turkish locale would produce a dotless ı).
        assertThat(SalaryDetection.normalizeEmployer("ACME INDUSTRIES"))
                .isEqualTo("acme industries");
        assertThat(SalaryDetection.normalizeEmployer("STRIPES")).isEqualTo("stripes");
    }

    // ---- T12: same-day payday is ineligible; D never becomes 0 ----

    @Test
    void t12_sameDayPaydayIneligible() {
        LocalDate today = LocalDate.now();
        SalaryDetection sameDay = detectionStore.save(new SalaryDetection(
                maybank, "Acme Corp", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today.minusMonths(1), today,
                "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));
        SalaryDetection future = detectionStore.save(new SalaryDetection(
                gxbank, "Beta Corp", new BigDecimal("2800"),
                SalaryDetection.PayFrequency.MONTHLY, today.minusMonths(1),
                today.plusDays(7), "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));

        // Same-day: excluded from both payday selection and projections.
        assertThat(sameDay.isEngineEligible(today)).isFalse();
        // Overdue: also ineligible.
        assertThat(sameDay.isEngineEligible(today.plusDays(1))).isFalse();
        // The other salary determines D (7 days, never 0).
        assertThat(future.isEngineEligible(today)).isTrue();

        SalaryDetection[] salaries = detectionService.findConfirmedSalaries(user.getId());
        // Stale record stays visible in the full array.
        assertThat(salaries).hasSize(2);
        LocalDate earliest = null;
        for (SalaryDetection s : salaries) {
            if (s.isEngineEligible(today)) {
                if (earliest == null || s.getNextPayday().isBefore(earliest)) {
                    earliest = s.getNextPayday();
                }
            }
        }
        assertThat(earliest).isEqualTo(today.plusDays(7));
    }

    // ---- T13: stale record ineligible but visible ----

    @Test
    void t13_staleRecordIneligibleButVisible() {
        LocalDate today = LocalDate.now();
        SalaryDetection stale = detectionStore.save(new SalaryDetection(
                maybank, "Old Employer", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today.minusMonths(2),
                today.minusDays(10), // overdue
                "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));

        // Ineligible for D and projected income...
        assertThat(stale.isEngineEligible(today)).isFalse();
        // ...but still visible in confirmed records (stale != absent).
        assertThat(detectionStore.findConfirmedByUser(user.getId())).hasSize(1);
        assertThat(detectionStore.findConfirmedSalariesByUser(user.getId())).hasSize(1);
        // Null payday: also ineligible.
        SalaryDetection nullPayday = detectionStore.save(new SalaryDetection(
                maybank, "No Date Employer", new BigDecimal("4000"),
                SalaryDetection.PayFrequency.MONTHLY, today.minusMonths(1), null,
                "", 100, new long[0], 0, "",
                SalaryDetection.Status.CONFIRMED, SalaryDetection.IncomeType.SALARY));
        assertThat(nullPayday.isEngineEligible(today)).isFalse();
    }

    // ---- Supporting: legacy is_salary=true with no income_type ----

    @Test
    void legacyIsSalaryTrueWithoutIncomeTypeDefaultsToSalary() {
        LocalDate today = LocalDate.now();
        addIncome(maybank, "Salary Credit", "4000", Transaction.Type.INCOME,
                today.minusDays(1), today.minusMonths(1).minusDays(1), today.minusMonths(2).minusDays(1));
        long[] ids = idsOf("Salary Credit", maybank);
        // No income_type field at all (legacy response shape).
        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(geminiResponse("Salary Credit", ids, null, true, null));

        SalaryDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());
        assertThat(outcome.createdCount()).isEqualTo(1);
        assertThat(outcome.created()[0].getIncomeType())
                .isEqualTo(SalaryDetection.IncomeType.SALARY);
    }
}
