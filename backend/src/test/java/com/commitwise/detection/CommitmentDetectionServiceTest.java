package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import com.commitwise.detection.CommitmentDetection.Category;
import com.commitwise.detection.CommitmentDetection.Frequency;
import com.commitwise.detection.CommitmentDetection.Status;
import com.commitwise.detection.gemini.GeminiClient;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionRepository;
import com.commitwise.user.AppUser;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@SpringBootTest
@Transactional
class CommitmentDetectionServiceTest {

    @TestConfiguration
    static class MockGeminiConfig {
        @Bean
        @Primary
        GeminiClient geminiClient() {
            return Mockito.mock(GeminiClient.class);
        }
    }

    @Autowired
    private CommitmentDetectionService detectionService;

    @Autowired
    private CommitmentDetectionRepository detectionRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private com.commitwise.bank.BankAccountRepository bankAccountRepository;

    @Autowired
    private com.commitwise.user.AppUserRepository userRepository;

    @Autowired
    private GeminiClient gemini;

    private AppUser user;
    private BankAccount account;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        // The mock is a shared singleton bean; reset so per-test verifications
        // do not see invocations from earlier tests.
        Mockito.reset(gemini);
        when(gemini.generateJson(anyString(), anyString())).thenReturn("{\"findings\":[]}");
        user = userRepository.save(new AppUser("test@example.com", "Test User"));
        account = bankAccountRepository.save(
                new BankAccount(user, "Maybank", "**** 1111", "Savings"));
    }

    private void addTransactions(String merchant, String amount, LocalDate... dates) {
        for (LocalDate date : dates) {
            transactionRepository.save(new Transaction(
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
        List<Transaction> transactions =
                transactionRepository.findByBankAccountInOrderByTransactionDateDesc(List.of(account));
        List<Long> ids = transactions.stream().map(Transaction::getId).toList();

        String geminiResponse = objectMapper.writeValueAsString(java.util.Map.of(
                "findings", List.of(java.util.Map.of(
                        "merchant", "Netflix",
                        "is_commitment", true,
                        "category", "SUBSCRIPTIONS",
                        "amount", 55.0,
                        "frequency", "MONTHLY",
                        "next_payment_date", today.plusMonths(1).minusDays(2).toString(),
                        "confidence", 95,
                        "explanation", "Four identical monthly payments to the same merchant.",
                        "transaction_ids", ids))));
        when(gemini.generateJson(anyString(), anyString())).thenReturn(geminiResponse);

        CommitmentDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());

        assertThat(outcome.created()).hasSize(1);
        CommitmentDetection detection = outcome.created().get(0);
        assertThat(detection.getMerchant()).isEqualTo("Netflix");
        assertThat(detection.getCategory()).isEqualTo(Category.SUBSCRIPTIONS);
        assertThat(detection.getEstimatedFrequency()).isEqualTo(Frequency.MONTHLY);
        assertThat(detection.getEstimatedAmount()).isEqualByComparingTo(new BigDecimal("55.00"));
        assertThat(detection.getStatus()).isEqualTo(Status.PENDING_CONFIRMATION);
        assertThat(detection.getSupportingTransactionIds()).containsExactlyInAnyOrderElementsOf(ids);
    }

    @Test
    void rejectsGeminiFindingWithUnknownMerchant() throws Exception {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2));

        String response = objectMapper.writeValueAsString(java.util.Map.of(
                "findings", List.of(java.util.Map.of(
                        "merchant", "Invented Merchant",
                        "is_commitment", true,
                        "category", "LOANS",
                        "amount", 99.0,
                        "frequency", "MONTHLY",
                        "confidence", 90,
                        "explanation", "Hallucinated",
                        "transaction_ids", List.of(1, 2, 3)))));
        when(gemini.generateJson(anyString(), anyString())).thenReturn(response);

        CommitmentDetectionService.DetectionOutcome outcome =
                detectionService.runDetection(user.getId());

        assertThat(outcome.created()).isEmpty();
    }

    @Test
    void rejectsGeminiFindingWithUnsupportedTransactionIds() throws Exception {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2));

        String response = objectMapper.writeValueAsString(java.util.Map.of(
                "findings", List.of(java.util.Map.of(
                        "merchant", "Netflix",
                        "is_commitment", true,
                        "category", "SUBSCRIPTIONS",
                        "amount", 55.0,
                        "frequency", "MONTHLY",
                        "confidence", 95,
                        "explanation", "Referenced transactions that do not exist",
                        "transaction_ids", List.of(99999)))));
        when(gemini.generateJson(anyString(), anyString())).thenReturn(response);

        assertThat(detectionService.runDetection(user.getId()).created()).isEmpty();
    }

    @Test
    void rejectsFindingsWithInvalidCategoryOrFrequency() throws Exception {
        LocalDate today = LocalDate.now();
        addTransactions("Netflix", "55.00",
                today.minusDays(2), today.minusMonths(1).minusDays(2),
                today.minusMonths(2).minusDays(2));

        String response = objectMapper.writeValueAsString(java.util.Map.of(
                "findings", List.of(java.util.Map.of(
                        "merchant", "Netflix",
                        "is_commitment", true,
                        "category", "GAMBLING",
                        "amount", 55.0,
                        "frequency", "FORTNIGHTLY",
                        "confidence", 95,
                        "explanation", "Bad enums",
                        "transaction_ids", List.of(1)))));
        when(gemini.generateJson(anyString(), anyString())).thenReturn(response);

        assertThat(detectionService.runDetection(user.getId()).created()).isEmpty();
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
        List<Transaction> transactions =
                transactionRepository.findByBankAccountInOrderByTransactionDateDesc(List.of(account));
        List<Long> ids = transactions.stream().map(Transaction::getId).toList();

        String response = objectMapper.writeValueAsString(java.util.Map.of(
                "findings", List.of(java.util.Map.of(
                        "merchant", "Netflix",
                        "is_commitment", true,
                        "category", "SUBSCRIPTIONS",
                        "amount", 55.0,
                        "frequency", "MONTHLY",
                        "confidence", 95,
                        "explanation", "Recurring",
                        "transaction_ids", ids))));
        when(gemini.generateJson(anyString(), anyString())).thenReturn(response);

        detectionService.runDetection(user.getId());
        CommitmentDetectionService.DetectionOutcome second =
                detectionService.runDetection(user.getId());

        // The second run must not create a duplicate pending detection.
        assertThat(second.created()).isEmpty();
        assertThat(second.pending()).hasSize(1);
    }

    @Test
    void throwsWhenHistoryIsInsufficient() {
        addTransactions("Netflix", "55.00", LocalDate.now().minusDays(2));

        assertThatThrownBy(() -> detectionService.runDetection(user.getId()))
                .isInstanceOf(InsufficientHistoryException.class);
    }
}
