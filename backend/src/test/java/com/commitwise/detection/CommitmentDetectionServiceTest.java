package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Frequency;
import com.commitwise.detection.gemini.GeminiClient;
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
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Detection workflow tests with a mocked GeminiClient (no real API calls
 * here; the real path is verified at runtime). Storage is the real
 * text-file stores in an isolated temp directory.
 */
class CommitmentDetectionServiceTest {

    @TempDir
    Path tempDir;

    private CommitmentDetectionService detectionService;
    private CommitmentDetectionFileStore detectionStore;
    private TransactionFileStore transactionStore;
    private BankAccountFileStore bankAccountStore;
    private AppUser user;
    private BankAccount account;
    private GeminiClient gemini;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        gemini = Mockito.mock(GeminiClient.class);
        when(gemini.generateJson(anyString(), anyString())).thenReturn("{\"findings\":[]}");
        AppUserFileStore users = new AppUserFileStore(tempDir.toString());
        user = users.save(new AppUser("test@example.com", "Test User"));
        bankAccountStore = new BankAccountFileStore(tempDir.toString(), users);
        account = bankAccountStore.save(new BankAccount(user, "Maybank", "**** 1111", "Savings"));
        transactionStore = new TransactionFileStore(tempDir.toString(), bankAccountStore);
        detectionStore = new CommitmentDetectionFileStore(tempDir.toString(), bankAccountStore);
        detectionService = new CommitmentDetectionService(
                bankAccountStore, transactionStore, detectionStore,
                new TransactionAnalysisService(), gemini, objectMapper);
    }

    private void addTransactions(String merchant, String amount, LocalDate... dates) {
        for (LocalDate date : dates) {
            transactionStore.save(new Transaction(
                    account, merchant, "Test", new BigDecimal(amount),
                    Transaction.Type.EXPENSE, date));
        }
    }

    @Test
    void detectsCommitmentFromConsistentRecurringTransactions() throws Exception {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2), today.minusMonths(3).minusDays(2));
        Transaction[] transactions =
                transactionStore.findByAccountsOrderByDateDesc(new BankAccount[] {account}, 1);
        long[] ids = new long[transactions.length];
        for (int i = 0; i < transactions.length; i++) {
            ids[i] = transactions[i].getId();
        }

        String geminiResponse = buildGeminiResponse("Netflix", ids);
        when(gemini.generateJson(anyString(), anyString())).thenReturn(geminiResponse);

        CommitmentDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());

        assertThat(outcome.createdCount()).isEqualTo(1);
        CommitmentDetection detection = outcome.created()[0];
        assertThat(detection.getMerchant()).isEqualTo("Netflix");
        assertThat(detection.getCategory()).isEqualTo(CommitmentDetection.Category.SUBSCRIPTIONS);
        assertThat(detection.getEstimatedFrequency()).isEqualTo(Frequency.MONTHLY);
        assertThat(detection.getEstimatedAmount()).isEqualByComparingTo(new BigDecimal("55.00"));
        assertThat(detection.getStatus()).isEqualTo(CommitmentDetection.Status.PENDING_CONFIRMATION);
        assertThat(detection.getSupportingTransactionIds()).containsExactlyInAnyOrder(ids);
    }

    @Test
    void rejectsGeminiFindingWithUnknownMerchant() throws Exception {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2));

        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(buildGeminiResponse("Invented Merchant", new long[] {1, 2, 3}));

        assertThat(detectionService.runDetection(user.getId()).createdCount()).isZero();
    }

    @Test
    void rejectsGeminiFindingWithUnsupportedTransactionIds() throws Exception {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2));

        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(buildGeminiResponse("Netflix", new long[] {99999}));

        assertThat(detectionService.runDetection(user.getId()).createdCount()).isZero();
    }

    @Test
    void rejectsFindingsWithInvalidCategoryOrFrequency() {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2));

        String response = """
                {"findings": [{"merchant": "Netflix", "is_commitment": true,
                "category": "GAMBLING", "amount": 55.0, "frequency": "FORTNIGHTLY",
                "confidence": 95, "explanation": "Bad enums",
                "transaction_ids": [1]}]}
                """;
        when(gemini.generateJson(anyString(), anyString())).thenReturn(response);

        assertThat(detectionService.runDetection(user.getId()).createdCount()).isZero();
    }

    @Test
    void doesNotSendDiscretionarySpendingToGemini() {
        // Amounts vary wildly and dates are irregular: pre-processing must
        // filter this out before Gemini is called.
        addTransactions("Foodpanda", "32.00", LocalDate.now().minusDays(1));
        addTransactions("Foodpanda", "75.50", LocalDate.now().minusDays(3));
        addTransactions("Foodpanda", "18.00", LocalDate.now().minusDays(9));
        addTransactions("Foodpanda", "51.20", LocalDate.now().minusDays(15));

        CommitmentDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());

        assertThat(outcome.candidatesAnalysed()).isZero();
        Mockito.verify(gemini, Mockito.never()).generateJson(anyString(), anyString());
    }

    @Test
    void preventsDuplicateDetections() throws Exception {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2));
        Transaction[] transactions =
                transactionStore.findByAccountsOrderByDateDesc(new BankAccount[] {account}, 1);
        long[] ids = new long[transactions.length];
        for (int i = 0; i < transactions.length; i++) {
            ids[i] = transactions[i].getId();
        }

        when(gemini.generateJson(anyString(), anyString()))
                .thenReturn(buildGeminiResponse("Netflix", ids));

        detectionService.runDetection(user.getId());
        CommitmentDetectionService.DetectionOutcome second =
                detectionService.runDetection(user.getId());

        // The second run must not create a duplicate pending detection.
        assertThat(second.createdCount()).isZero();
        assertThat(second.pending()).hasSize(1);
    }

    @Test
    void throwsWhenHistoryIsInsufficient() {
        addTransactions("Netflix", "55.00", LocalDate.now().minusDays(2));

        assertThatThrownBy(() -> detectionService.runDetection(user.getId()))
                .isInstanceOf(InsufficientHistoryException.class);
    }

    private String buildGeminiResponse(String merchant, long[] ids) {
        StringBuilder idArray = new StringBuilder("[");
        for (int i = 0; i < ids.length; i++) {
            if (i > 0) {
                idArray.append(',');
            }
            idArray.append(ids[i]);
        }
        idArray.append(']');
        return """
                {"findings": [{"merchant": "%s", "is_commitment": true,
                "category": "SUBSCRIPTIONS", "amount": 55.0, "frequency": "MONTHLY",
                "confidence": 95, "explanation": "Recurring monthly payments.",
                "transaction_ids": %s}]}
                """.formatted(merchant, idArray);
    }
}
