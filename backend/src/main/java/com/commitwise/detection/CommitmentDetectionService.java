package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountRepository;
import com.commitwise.detection.gemini.GeminiClient;
import com.commitwise.detection.gemini.GeminiException;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Coordinates the detection workflow: retrieve transactions, pre-process in
 * Java, ask Gemini to classify, validate its JSON response against the real
 * transaction data, and persist non-duplicate detections.
 */
@Service
public class CommitmentDetectionService {

    private static final Logger log = LoggerFactory.getLogger(CommitmentDetectionService.class);

    private final BankAccountRepository bankAccountRepository;
    private final TransactionRepository transactionRepository;
    private final CommitmentDetectionRepository detectionRepository;
    private final TransactionAnalysisService analysisService;
    private final GeminiClient gemini;
    private final ObjectMapper objectMapper;

    public CommitmentDetectionService(
            BankAccountRepository bankAccountRepository,
            TransactionRepository transactionRepository,
            CommitmentDetectionRepository detectionRepository,
            TransactionAnalysisService analysisService,
            GeminiClient gemini,
            ObjectMapper objectMapper) {
        this.bankAccountRepository = bankAccountRepository;
        this.transactionRepository = transactionRepository;
        this.detectionRepository = detectionRepository;
        this.analysisService = analysisService;
        this.gemini = gemini;
        this.objectMapper = objectMapper;
    }

    public record DetectionOutcome(
            List<CommitmentDetection> created,
            List<CommitmentDetection> pending,
            int candidatesAnalysed) {
    }

    @Transactional
    public DetectionOutcome runDetection(Long userId) {
        List<BankAccount> accounts = bankAccountRepository.findByUserId(userId);
        if (accounts.isEmpty()) {
            throw new IllegalArgumentException("No bank accounts connected for user " + userId);
        }
        List<Transaction> transactions =
                transactionRepository.findByBankAccountInOrderByTransactionDateDesc(accounts);
        if (transactions.size() < TransactionAnalysisService.MIN_OCCURRENCES) {
            throw new InsufficientHistoryException(
                    "Not enough transaction history to analyse: at least "
                    + TransactionAnalysisService.MIN_OCCURRENCES + " transactions are required.");
        }

        List<TransactionAnalysisService.Candidate> candidates =
                analysisService.findRecurringCandidates(transactions);
        if (candidates.isEmpty()) {
            return new DetectionOutcome(List.of(), findPending(userId), 0);
        }

        String rawResponse = callGemini(candidates);
        List<GeminiFinding> findings = parseAndValidate(rawResponse, candidates);

        List<CommitmentDetection> created = new ArrayList<>();
        for (GeminiFinding finding : findings) {
            if (isDuplicate(userId, finding)) {
                continue;
            }
            CommitmentDetection detection = new CommitmentDetection(
                    finding.candidate.transactions().get(0).getBankAccount(),
                    finding.candidate.transactions().get(0).getMerchant(),
                    finding.category,
                    finding.candidate.medianAmount(),
                    finding.frequency,
                    finding.candidate.latestDate(),
                    estimateNextDate(finding),
                    finding.explanation,
                    finding.confidence,
                    finding.candidate.transactions().stream().map(Transaction::getId).toList(),
                    CommitmentDetection.Status.PENDING_CONFIRMATION);
            created.add(detectionRepository.save(detection));
        }
        log.info("Detection for user {}: {} candidates, {} new detections",
                userId, candidates.size(), created.size());
        return new DetectionOutcome(created, findPending(userId), candidates.size());
    }

    private String callGemini(List<TransactionAnalysisService.Candidate> candidates) {
        String systemPrompt = """
                You are a financial analyst identifying recurring payment commitments from
                a user's bank transaction history. Each candidate below is a group of
                transactions from the same merchant with consistent amounts and regular
                intervals, pre-filtered by software.

                Decide for each candidate whether it is likely a recurring financial
                COMMITMENT (e.g. loan instalment, insurance premium, subscription,
                BNPL instalment, utility bill, credit card repayment) or just repeated
                discretionary spending (e.g. restaurants, groceries, shopping).

                Rules:
                - Use ONLY the transaction data provided. Never invent merchants, amounts
                  or dates.
                - transaction_ids must be copied exactly from the provided transactions.
                - amount must equal the recurring amount observed in the data.
                - category must be one of: LOANS, BNPL, SUBSCRIPTIONS, INSURANCE,
                  CREDIT_CARDS, UTILITIES, OTHER.
                - frequency must be one of: WEEKLY, MONTHLY, QUARTERLY, YEARLY, derived
                  from the actual intervals in the data.
                - confidence is 0-100, reflecting the strength of evidence in the data.
                - next_payment_date: estimate ONLY if the evidence supports it, formatted
                  YYYY-MM-DD. Otherwise use null.
                - Do NOT classify discretionary repeat spending (dining, groceries,
                  shopping) as commitments.
                - A recurring payment is not necessarily a debt. Do not infer outstanding
                  balances.

                Return JSON: {"findings": [{"merchant": string, "is_commitment": boolean,
                "category": string, "amount": number, "frequency": string,
                "next_payment_date": string|null, "confidence": number,
                "explanation": string, "transaction_ids": [number]}]}
                Respond with findings only for candidates you judge to be commitments.
                """;

        StringBuilder userPrompt = new StringBuilder("Transaction candidates:\n");
        for (int i = 0; i < candidates.size(); i++) {
            TransactionAnalysisService.Candidate candidate = candidates.get(i);
            userPrompt.append("\nCandidate ").append(i + 1).append(": ")
                    .append(candidate.transactions().get(0).getMerchant()).append('\n');
            for (Transaction t : candidate.transactions()) {
                userPrompt.append("- id=").append(t.getId())
                        .append(" merchant=").append(t.getMerchant())
                        .append(" amount=").append(t.getAmount().toPlainString())
                        .append(" date=").append(t.getTransactionDate())
                        .append(" type=").append(t.getType())
                        .append(" bank=").append(t.getBankAccount().getBankName())
                        .append('\n');
            }
        }
        return gemini.generateJson(systemPrompt, userPrompt.toString());
    }

    private record GeminiFinding(
            TransactionAnalysisService.Candidate candidate,
            CommitmentDetection.Category category,
            CommitmentDetection.Frequency frequency,
            Integer confidence,
            String explanation) {
    }

    private List<GeminiFinding> parseAndValidate(
            String raw, List<TransactionAnalysisService.Candidate> candidates) {
        JsonNode root;
        try {
            root = objectMapper.readTree(raw);
        } catch (Exception e) {
            throw new GeminiException("Gemini returned invalid JSON: " + e.getMessage());
        }
        JsonNode findings = root.path("findings");
        if (!findings.isArray()) {
            throw new GeminiException("Gemini response missing 'findings' array");
        }

        Set<Long> usedIds = new HashSet<>();
        List<GeminiFinding> validated = new ArrayList<>();
        for (JsonNode finding : findings) {
            String merchant = finding.path("merchant").asText("").trim();
            if (merchant.isEmpty()) {
                continue;
            }
            TransactionAnalysisService.Candidate candidate = candidates.stream()
                    .filter(c -> c.merchant().equalsIgnoreCase(normaliseMerchant(merchant)))
                    .findFirst()
                    .orElse(null);
            if (candidate == null) {
                log.warn("Rejecting Gemini finding for unknown merchant: {}", merchant);
                continue;
            }
            if (!finding.path("is_commitment").asBoolean(false)) {
                continue;
            }
            if (!validateTransactionIds(finding.path("transaction_ids"), candidate)) {
                log.warn("Rejecting finding for {}: transaction IDs do not match evidence", merchant);
                continue;
            }

            CommitmentDetection.Category category = parseEnum(
                    finding.path("category").asText(""), CommitmentDetection.Category.class);
            CommitmentDetection.Frequency frequency = parseEnum(
                    finding.path("frequency").asText(""), CommitmentDetection.Frequency.class);
            if (category == null || frequency == null) {
                log.warn("Rejecting finding for {}: invalid category or frequency", merchant);
                continue;
            }
            int confidence = finding.path("confidence").asInt(0);
            if (confidence < 0 || confidence > 100) {
                confidence = Math.max(0, Math.min(100, confidence));
            }
            String explanation = finding.path("explanation").asText("").trim();
            if (explanation.length() > 500) {
                explanation = explanation.substring(0, 500);
            }
            validated.add(new GeminiFinding(candidate, category, frequency, confidence, explanation));
        }
        return validated;
    }

    /**
     * Every supporting ID must exist in the candidate's transactions and the
     * set must not be empty. Gemini cannot reference transactions we never
     * sent.
     */
    private boolean validateTransactionIds(
            JsonNode idsNode, TransactionAnalysisService.Candidate candidate) {
        if (!idsNode.isArray() || idsNode.isEmpty()) {
            return false;
        }
        Set<Long> candidateIds = candidate.transactions().stream()
                .map(Transaction::getId)
                .collect(java.util.stream.Collectors.toSet());
        for (JsonNode idNode : idsNode) {
            if (!idNode.canConvertToLong() || !candidateIds.contains(idNode.asLong())) {
                return false;
            }
        }
        return true;
    }

    private LocalDate estimateNextDate(GeminiFinding finding) {
        TransactionAnalysisService.Candidate candidate = finding.candidate;
        LocalDate latest = candidate.latestDate();
        return switch (finding.frequency) {
            case WEEKLY -> latest.plusWeeks(1);
            case MONTHLY -> latest.plusMonths(1);
            case QUARTERLY -> latest.plusMonths(3);
            case YEARLY -> latest.plusYears(1);
        };
    }

    private boolean isDuplicate(Long userId, GeminiFinding finding) {
        BankAccount account = finding.candidate.transactions().get(0).getBankAccount();
        String merchant = finding.candidate.transactions().get(0).getMerchant();
        // DISMISSED included: a user who dismissed a merchant must not see
        // it re-detected on later runs. Manual commitment creation is
        // unaffected (it does not go through this path).
        return detectionRepository.existsByBankAccountIdAndMerchantIgnoreCaseAndStatusIn(
                account.getId(),
                merchant,
                List.of(
                        CommitmentDetection.Status.PENDING_CONFIRMATION,
                        CommitmentDetection.Status.CONFIRMED,
                        CommitmentDetection.Status.DISMISSED));
    }

    public List<CommitmentDetection> findPending(Long userId) {
        return detectionRepository.findByBankAccountUserIdAndStatusOrderByLastDetectedPaymentDateDesc(
                userId, CommitmentDetection.Status.PENDING_CONFIRMATION);
    }

    private <E extends Enum<E>> E parseEnum(String value, Class<E> enumClass) {
        try {
            return Enum.valueOf(enumClass, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String normaliseMerchant(String merchant) {
        return merchant.trim().toLowerCase();
    }
}
