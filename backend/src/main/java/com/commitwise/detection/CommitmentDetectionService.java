package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.commitment.Frequency;
import com.commitwise.commitment.RecurringObligation;
import com.commitwise.detection.gemini.GeminiClient;
import com.commitwise.detection.gemini.GeminiException;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Coordinates the detection workflow: retrieve transactions, pre-process in
 * Java, ask Gemini to classify, validate its JSON response against the real
 * transaction data, and persist non-duplicate detections. All object
 * storage uses plain arrays; persistence is the text-file store layer.
 */
@Service
public class CommitmentDetectionService {

    private static final Logger log = LoggerFactory.getLogger(CommitmentDetectionService.class);

    private final BankAccountFileStore bankAccounts;
    private final TransactionFileStore transactionStore;
    private final CommitmentDetectionFileStore detectionStore;
    private final TransactionAnalysisService analysisService;
    private final GeminiClient gemini;
    private final ObjectMapper objectMapper;

    public CommitmentDetectionService(
            BankAccountFileStore bankAccounts,
            TransactionFileStore transactionStore,
            CommitmentDetectionFileStore detectionStore,
            TransactionAnalysisService analysisService,
            GeminiClient gemini,
            ObjectMapper objectMapper) {
        this.bankAccounts = bankAccounts;
        this.transactionStore = transactionStore;
        this.detectionStore = detectionStore;
        this.analysisService = analysisService;
        this.gemini = gemini;
        this.objectMapper = objectMapper;
    }

    public static final class DetectionOutcome {
        private final CommitmentDetection[] created;
        private final int createdCount;
        private final CommitmentDetection[] pending;
        private final int pendingCount;
        private final int candidatesAnalysed;

        public DetectionOutcome(CommitmentDetection[] created, int createdCount,
                                CommitmentDetection[] pending, int pendingCount,
                                int candidatesAnalysed) {
            this.created = created;
            this.createdCount = createdCount;
            this.pending = pending;
            this.pendingCount = pendingCount;
            this.candidatesAnalysed = candidatesAnalysed;
        }

        public CommitmentDetection[] created() {
            return created;
        }

        public int createdCount() {
            return createdCount;
        }

        public CommitmentDetection[] pending() {
            return pending;
        }

        public int pendingCount() {
            return pendingCount;
        }

        public int candidatesAnalysed() {
            return candidatesAnalysed;
        }
    }

    public DetectionOutcome runDetection(Long userId) {
        BankAccount[] accounts = bankAccounts.findByUserId(userId);
        if (accounts.length == 0) {
            throw new IllegalArgumentException("No bank accounts connected for user " + userId);
        }
        Transaction[] transactions = transactionStore.findByAccountsOrderByDateDesc(
                accounts, accounts.length);
        if (transactions.length < TransactionAnalysisService.MIN_OCCURRENCES) {
            throw new InsufficientHistoryException(
                    "Not enough transaction history to analyse: at least "
                    + TransactionAnalysisService.MIN_OCCURRENCES + " transactions are required.");
        }

        TransactionAnalysisService.Candidate[] candidates =
                analysisService.findRecurringCandidates(transactions, transactions.length);
        if (candidates.length == 0) {
            return new DetectionOutcome(new CommitmentDetection[0], 0,
                    findPending(userId), detectionStore.findByUserAndStatusOrderByDateDesc(
                            userId, CommitmentDetection.Status.PENDING_CONFIRMATION).length,
                    0);
        }

        String rawResponse = callGemini(candidates);
        GeminiFinding[] findings = parseAndValidate(rawResponse, candidates);

        CommitmentDetection[] created = new CommitmentDetection[findings.length];
        int createdCount = 0;
        for (int i = 0; i < findings.length; i++) {
            GeminiFinding finding = findings[i];
            if (isDuplicate(userId, finding)) {
                continue;
            }
            Transaction[] evidence = finding.candidate.transactions();
            long[] evidenceIds = new long[evidence.length];
            for (int e = 0; e < evidence.length; e++) {
                evidenceIds[e] = evidence[e].getId();
            }
            CommitmentDetection detection = new CommitmentDetection(
                    evidence[0].getBankAccount(),
                    evidence[0].getMerchant(),
                    finding.category,
                    finding.candidate.medianAmount(),
                    finding.frequency,
                    finding.candidate.latestDate(),
                    estimateNextDate(finding),
                    finding.explanation,
                    finding.confidence,
                    evidenceIds,
                    evidenceIds.length,
                    CommitmentDetection.Status.PENDING_CONFIRMATION);
            created[createdCount++] = detectionStore.save(detection);
        }
        log.info("Detection for user {}: {} candidates, {} new detections",
                userId, candidates.length, createdCount);
        CommitmentDetection[] exactCreated = new CommitmentDetection[createdCount];
        System.arraycopy(created, 0, exactCreated, 0, createdCount);
        return new DetectionOutcome(exactCreated, createdCount, findPending(userId),
                findPending(userId).length, candidates.length);
    }

    private String callGemini(TransactionAnalysisService.Candidate[] candidates) {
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
        for (int i = 0; i < candidates.length; i++) {
            TransactionAnalysisService.Candidate candidate = candidates[i];
            userPrompt.append("\nCandidate ").append(i + 1).append(": ")
                    .append(candidate.transactions()[0].getMerchant()).append('\n');
            for (int t = 0; t < candidate.transactionCount(); t++) {
                Transaction transaction = candidate.transactions()[t];
                userPrompt.append("- id=").append(transaction.getId())
                        .append(" merchant=").append(transaction.getMerchant())
                        .append(" amount=").append(transaction.getAmount().toPlainString())
                        .append(" date=").append(transaction.getTransactionDate())
                        .append(" type=").append(transaction.getType())
                        .append(" bank=").append(transaction.getBankAccount().getBankName())
                        .append('\n');
            }
        }
        return gemini.generateJson(systemPrompt, userPrompt.toString());
    }

    private static final class GeminiFinding {
        final TransactionAnalysisService.Candidate candidate;
        final CommitmentDetection.Category category;
        final Frequency frequency;
        final Integer confidence;
        final String explanation;

        GeminiFinding(TransactionAnalysisService.Candidate candidate,
                      CommitmentDetection.Category category, Frequency frequency,
                      Integer confidence, String explanation) {
            this.candidate = candidate;
            this.category = category;
            this.frequency = frequency;
            this.confidence = confidence;
            this.explanation = explanation;
        }
    }

    private GeminiFinding[] parseAndValidate(
            String raw, TransactionAnalysisService.Candidate[] candidates) {
        JsonNode root;
        try {
            root = objectMapper.readTree(raw);
        } catch (Exception e) {
            throw new GeminiException("Gemini returned invalid JSON: " + e.getMessage());
        }
        JsonNode findings = root.path("findings");
        if (!findings.isArray() || findings.isEmpty()) {
            return new GeminiFinding[0];
        }

        long[] usedMerchantsHashes = new long[findings.size()];
        int usedCount = 0;
        GeminiFinding[] validated = new GeminiFinding[findings.size()];
        int validatedCount = 0;
        for (JsonNode finding : findings) {
            String merchant = finding.path("merchant").asText("").trim();
            if (merchant.isEmpty()) {
                continue;
            }
            TransactionAnalysisService.Candidate candidate = null;
            for (int i = 0; i < candidates.length; i++) {
                if (candidates[i].merchant().equalsIgnoreCase(normaliseMerchant(merchant))) {
                    candidate = candidates[i];
                    break;
                }
            }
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
            Frequency frequency = parseEnum(
                    finding.path("frequency").asText(""), Frequency.class);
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
            validated[validatedCount++] = new GeminiFinding(
                    candidate, category, frequency, confidence, explanation);
        }
        GeminiFinding[] exact = new GeminiFinding[validatedCount];
        System.arraycopy(validated, 0, exact, 0, validatedCount);
        return exact;
    }

    /**
     * Every supporting ID must exist in the candidate's transactions and the
     * list must not be empty. Gemini cannot reference transactions we never
     * sent.
     */
    private boolean validateTransactionIds(
            JsonNode idsNode, TransactionAnalysisService.Candidate candidate) {
        if (!idsNode.isArray() || idsNode.isEmpty()) {
            return false;
        }
        long[] candidateIds = new long[candidate.transactionCount()];
        for (int i = 0; i < candidate.transactionCount(); i++) {
            candidateIds[i] = candidate.transactions()[i].getId();
        }
        for (JsonNode idNode : idsNode) {
            if (!idNode.canConvertToLong() || !containsId(candidateIds, idNode.asLong())) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsId(long[] ids, long value) {
        for (long id : ids) {
            if (id == value) {
                return true;
            }
        }
        return false;
    }

    private LocalDate estimateNextDate(GeminiFinding finding) {
        LocalDate latest = finding.candidate.latestDate();
        return switch (finding.frequency) {
            case WEEKLY -> latest.plusWeeks(1);
            case MONTHLY -> latest.plusMonths(1);
            case QUARTERLY -> latest.plusMonths(3);
            case YEARLY -> latest.plusYears(1);
        };
    }

    private boolean isDuplicate(Long userId, GeminiFinding finding) {
        Transaction[] evidence = finding.candidate.transactions();
        BankAccount account = evidence[0].getBankAccount();
        String merchant = evidence[0].getMerchant();
        // DISMISSED included: a user who dismissed a merchant must not see
        // it re-detected on later runs. Manual commitment creation is
        // unaffected (it does not go through this path).
        CommitmentDetection.Status[] blockingStatuses = {
                CommitmentDetection.Status.PENDING_CONFIRMATION,
                CommitmentDetection.Status.CONFIRMED,
                CommitmentDetection.Status.DISMISSED};
        return detectionStore.existsByAccountAndMerchantWithStatus(
                account.getId(), merchant, blockingStatuses);
    }

    public CommitmentDetection[] findPending(Long userId) {
        return detectionStore.findByUserAndStatusOrderByDateDesc(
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
