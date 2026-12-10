package com.commitwise.salary;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.detection.gemini.GeminiClient;
import com.commitwise.detection.gemini.GeminiException;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Coordinates the salary detection workflow: retrieve transactions,
 * pre-process in Java (excluding own-account transfers and irregular
 * credits), ask Gemini to classify, validate its JSON response against the
 * real transaction data, and persist non-duplicate detections. Only
 * user-confirmed salary records are exposed for future financial
 * calculations; Gemini never computes Safe to Spend. Plain arrays only.
 */
@Service
public class SalaryDetectionService {

    private static final Logger log = LoggerFactory.getLogger(SalaryDetectionService.class);

    private final BankAccountFileStore bankAccounts;
    private final TransactionFileStore transactionStore;
    private final SalaryDetectionFileStore detectionStore;
    private final IncomeAnalysisService analysisService;
    private final GeminiClient gemini;
    private final ObjectMapper objectMapper;

    public SalaryDetectionService(
            BankAccountFileStore bankAccounts,
            TransactionFileStore transactionStore,
            SalaryDetectionFileStore detectionStore,
            IncomeAnalysisService analysisService,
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
        private final SalaryDetection[] created;
        private final int createdCount;
        private final SalaryDetection[] pending;
        private final int candidatesAnalysed;

        public DetectionOutcome(SalaryDetection[] created, int createdCount,
                                SalaryDetection[] pending, int candidatesAnalysed) {
            this.created = created;
            this.createdCount = createdCount;
            this.pending = pending;
            this.candidatesAnalysed = candidatesAnalysed;
        }

        public SalaryDetection[] created() {
            return created;
        }

        public int createdCount() {
            return createdCount;
        }

        public SalaryDetection[] pending() {
            return pending;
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
        if (transactions.length < IncomeAnalysisService.MIN_OCCURRENCES) {
            throw new InsufficientIncomeHistoryException(
                    "Not enough transaction history to analyse: at least "
                    + IncomeAnalysisService.MIN_OCCURRENCES + " transactions are required.");
        }

        IncomeAnalysisService.IncomeCandidate[] candidates =
                analysisService.findSalaryCandidates(transactions, transactions.length);
        if (candidates.length == 0) {
            return new DetectionOutcome(new SalaryDetection[0], 0, findPending(userId), 0);
        }

        String rawResponse = callGemini(candidates);
        SalaryFinding[] findings = parseAndValidate(rawResponse, candidates);

        SalaryDetection[] created = new SalaryDetection[findings.length];
        int createdCount = 0;
        for (int i = 0; i < findings.length; i++) {
            SalaryFinding finding = findings[i];
            if (isDuplicate(userId, finding)) {
                continue;
            }
            Transaction[] evidence = finding.candidate.transactions();
            long[] evidenceIds = new long[evidence.length];
            for (int e = 0; e < evidence.length; e++) {
                evidenceIds[e] = evidence[e].getId();
            }
            SalaryDetection detection = new SalaryDetection(
                    evidence[0].getBankAccount(),
                    evidence[0].getMerchant(),
                    finding.candidate.medianAmount(),
                    finding.frequency,
                    finding.candidate.latestDate(),
                    finding.nextPayday,
                    finding.explanation,
                    finding.confidence,
                    evidenceIds,
                    evidenceIds.length,
                    finding.irregularities,
                    SalaryDetection.Status.PENDING_CONFIRMATION,
                    finding.incomeType);
            created[createdCount++] = detectionStore.save(detection);
        }
        log.info("Salary detection for user {}: {} candidates, {} new detections",
                userId, candidates.length, createdCount);
        SalaryDetection[] exact = new SalaryDetection[createdCount];
        System.arraycopy(created, 0, exact, 0, createdCount);
        return new DetectionOutcome(exact, createdCount, findPending(userId), candidates.length);
    }

    private String callGemini(IncomeAnalysisService.IncomeCandidate[] candidates) {
        String systemPrompt = """
                You are a financial analyst identifying recurring income streams from
                a user's bank transaction history. Each candidate below is a group of
                INCOME transactions from the same sender with recurring amounts and
                intervals, pre-filtered by software.

                Classify each candidate as one of three income types:
                - SALARY: regular employment income from an employer.
                - FREELANCE: recurring payments for freelance or contract work
                  (gig platforms, client retainers, recurring project payments).
                - OTHER: any other recurring income (rental, investment payouts,
                  regular transfers of unknown nature).

                Rules:
                - Use ONLY the transaction data provided. Never invent senders,
                  amounts or dates.
                - transaction_ids must be copied exactly from the provided
                  transactions.
                - employer must be the income source name observed in the data.
                - amount must equal the typical recurring amount observed. Amounts
                  varying within ±10% are NORMAL for salary (raises, prorated
                  months); judge salary by the recurring employment-like pattern
                  and pay-day regularity, not exact amount equality. Large or
                  unstructured variance indicates bonuses or incentives, not
                  salary.
                - frequency must be one of: WEEKLY, BIWEEKLY, MONTHLY, QUARTERLY,
                  YEARLY, derived from the actual intervals in the data.
                - confidence is 0-100, reflecting the strength of evidence in the
                  data.
                - next_payday: estimate ONLY if the evidence supports it, formatted
                  YYYY-MM-DD. Otherwise use null.
                - Do NOT classify one-time credits, refunds, or transfers between
                  the user's own accounts as recurring income of any type.
                - is_salary is a legacy boolean: set it true only for SALARY
                  classifications. For FREELANCE and OTHER, set it false with the
                  appropriate income_type.

                Return JSON: {"findings": [{"sender": string, "is_salary": boolean,
                "income_type": "SALARY"|"FREELANCE"|"OTHER", "employer": string,
                "amount": number, "frequency": string,
                "next_payday": string|null, "confidence": number,
                "explanation": string, "irregularities": string,
                "transaction_ids": [number]}]}
                Include recurring income findings with their appropriate
                income_type; omit one-time credits and internal transfers.
                """;

        StringBuilder userPrompt = new StringBuilder("Income candidates:\n");
        for (int i = 0; i < candidates.length; i++) {
            IncomeAnalysisService.IncomeCandidate candidate = candidates[i];
            userPrompt.append("\nCandidate ").append(i + 1).append(": ")
                    .append(candidate.transactions()[0].getMerchant())
                    .append(" (account: ").append(candidate.account().getBankName())
                    .append(")\n");
            for (int t = 0; t < candidate.transactionCount(); t++) {
                Transaction transaction = candidate.transactions()[t];
                userPrompt.append("- id=").append(transaction.getId())
                        .append(" sender=").append(transaction.getMerchant())
                        .append(" amount=").append(transaction.getAmount().toPlainString())
                        .append(" date=").append(transaction.getTransactionDate())
                        .append(" type=").append(transaction.getType())
                        .append('\n');
            }
        }
        return gemini.generateJson(systemPrompt, userPrompt.toString());
    }

    private static final class SalaryFinding {
        final IncomeAnalysisService.IncomeCandidate candidate;
        final SalaryDetection.PayFrequency frequency;
        final LocalDate nextPayday;
        final Integer confidence;
        final String explanation;
        final String irregularities;
        final SalaryDetection.IncomeType incomeType;

        SalaryFinding(IncomeAnalysisService.IncomeCandidate candidate,
                      SalaryDetection.PayFrequency frequency, LocalDate nextPayday,
                      Integer confidence, String explanation, String irregularities,
                      SalaryDetection.IncomeType incomeType) {
            this.candidate = candidate;
            this.frequency = frequency;
            this.nextPayday = nextPayday;
            this.confidence = confidence;
            this.explanation = explanation;
            this.irregularities = irregularities;
            this.incomeType = incomeType;
        }
    }

    private SalaryFinding[] parseAndValidate(
            String raw, IncomeAnalysisService.IncomeCandidate[] candidates) {
        JsonNode root;
        try {
            root = objectMapper.readTree(raw);
        } catch (Exception e) {
            throw new GeminiException("Gemini returned invalid JSON: " + e.getMessage());
        }
        JsonNode findings = root.path("findings");
        if (!findings.isArray() || findings.isEmpty()) {
            return new SalaryFinding[0];
        }

        SalaryFinding[] validated = new SalaryFinding[findings.size()];
        int validatedCount = 0;
        for (JsonNode finding : findings) {
            String sender = finding.path("sender").asText("").trim();
            if (sender.isEmpty()) {
                continue;
            }
            IncomeAnalysisService.IncomeCandidate candidate = null;
            for (int i = 0; i < candidates.length; i++) {
                if (candidates[i].sender().equalsIgnoreCase(normalise(sender))) {
                    candidate = candidates[i];
                    break;
                }
            }
            if (candidate == null) {
                log.warn("Rejecting Gemini salary finding for unknown sender: {}", sender);
                continue;
            }
            boolean isSalary = finding.path("is_salary").asBoolean(false);
            String incomeTypeRaw = finding.path("income_type").asText("").trim();
            SalaryDetection.IncomeType incomeType;
            if (incomeTypeRaw.isEmpty() || "null".equalsIgnoreCase(incomeTypeRaw)) {
                // Legacy response shape: no income_type field. is_salary
                // alone decides, preserving pre-change behaviour.
                incomeType = isSalary
                        ? SalaryDetection.IncomeType.SALARY
                        : null;
            } else {
                SalaryDetection.IncomeType parsed = parseEnum(
                        incomeTypeRaw, SalaryDetection.IncomeType.class);
                if (parsed == null) {
                    log.warn("Rejecting salary finding for {}: invalid income_type '{}'",
                            sender, incomeTypeRaw);
                    continue;
                }
                incomeType = parsed;
            }
            if (incomeType == SalaryDetection.IncomeType.OTHER) {
                // OTHER is classified for response completeness but never
                // stored: no consumer, permanently ineligible.
                continue;
            }
            if (incomeType == null) {
                // Legacy shape with is_salary=false: not stored, exactly
                // the pre-change behaviour for non-salary findings.
                continue;
            }
            if (incomeType == SalaryDetection.IncomeType.SALARY && !isSalary) {
                // Hard contradiction: "salary but not salary". Reject.
                log.warn("Rejecting salary finding for {}: contradictory SALARY "
                        + "classification with is_salary=false", sender);
                continue;
            }
            // FREELANCE with is_salary=true is a soft contradiction:
            // income_type is authoritative; store as FREELANCE.
            if (incomeType == SalaryDetection.IncomeType.FREELANCE && isSalary) {
                log.warn("Finding for {}: FREELANCE income_type with is_salary=true; "
                        + "income_type wins", sender);
            }
            if (!validateTransactionIds(finding.path("transaction_ids"), candidate)) {
                log.warn("Rejecting salary finding for {}: transaction IDs do not match evidence", sender);
                continue;
            }

            SalaryDetection.PayFrequency frequency = parseEnum(
                    finding.path("frequency").asText(""), SalaryDetection.PayFrequency.class);
            if (frequency == null) {
                log.warn("Rejecting salary finding for {}: invalid frequency", sender);
                continue;
            }
            int confidence = finding.path("confidence").asInt(0);
            if (confidence < 0 || confidence > 100) {
                confidence = Math.max(0, Math.min(100, confidence));
            }
            String nextPaydayRaw = finding.path("next_payday").asText("").trim();
            LocalDate nextPayday = null;
            if (!nextPaydayRaw.isEmpty() && !"null".equalsIgnoreCase(nextPaydayRaw)) {
                try {
                    nextPayday = LocalDate.parse(nextPaydayRaw);
                } catch (RuntimeException e) {
                    log.warn("Rejecting salary finding for {}: invalid next_payday", sender);
                    continue;
                }
            }
            String explanation = finding.path("explanation").asText("").trim();
            if (explanation.length() > 500) {
                explanation = explanation.substring(0, 500);
            }
            String irregularities = finding.path("irregularities").asText("").trim();
            if (irregularities.length() > 500) {
                irregularities = irregularities.substring(0, 500);
            }
            validated[validatedCount++] = new SalaryFinding(
                    candidate, frequency, nextPayday, confidence,
                    explanation, irregularities, incomeType);
        }
        SalaryFinding[] exact = new SalaryFinding[validatedCount];
        System.arraycopy(validated, 0, exact, 0, validatedCount);
        return exact;
    }

    /**
     * Every supporting ID must exist in the candidate's transactions and the
     * list must not be empty. Gemini cannot reference transactions we never
     * sent.
     */
    private boolean validateTransactionIds(
            JsonNode idsNode, IncomeAnalysisService.IncomeCandidate candidate) {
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

    private boolean isDuplicate(Long userId, SalaryFinding finding) {
        Transaction[] evidence = finding.candidate.transactions();
        BankAccount account = evidence[0].getBankAccount();
        String employer = evidence[0].getMerchant();
        // DISMISSED included: a user who dismissed an employer must not see
        // it re-detected on later runs.
        SalaryDetection.Status[] blockingStatuses = {
                SalaryDetection.Status.PENDING_CONFIRMATION,
                SalaryDetection.Status.CONFIRMED,
                SalaryDetection.Status.DISMISSED};
        return detectionStore.existsByAccountAndEmployerWithStatus(
                account.getId(), employer, blockingStatuses);
    }

    public SalaryDetection[] findPending(Long userId) {
        return detectionStore.findByUserAndStatusOrderByDateDesc(
                userId, SalaryDetection.Status.PENDING_CONFIRMATION);
    }

    /**
     * Confirms a pending detection with the SAME validation chain the
     * HTTP API enforces (status, duplicate confirmed employer, MAX
     * confirmed SALARY records) — service-level so admin simulator flows
     * share one implementation. Caller must verify ownership first.
     */
    public SalaryDetection confirm(Long userId, SalaryDetection detection) {
        if (detection.getStatus() != SalaryDetection.Status.PENDING_CONFIRMATION) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Salary detection " + detection.getId() + " is already "
                    + detection.statusLabel());
        }
        if (detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                userId, detection.getEmployer(), detection.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A confirmed salary for " + detection.getEmployer()
                    + " already exists for this user");
        }
        if (detectionStore.countConfirmedSalariesForUser(userId)
                >= SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot confirm more than "
                    + SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES
                    + " salary records");
        }
        detection.confirm();
        return detectionStore.save(detection);
    }

    /** Caller must verify ownership; rejects non-pending records. */
    public void dismiss(Long userId, SalaryDetection detection) {
        if (detection.getStatus() == SalaryDetection.Status.CONFIRMED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Salary detection " + detection.getId()
                    + " is already confirmed and cannot be dismissed");
        }
        if (detection.getStatus() == SalaryDetection.Status.DISMISSED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Salary detection " + detection.getId() + " is already dismissed");
        }
        detection.dismiss();
        detectionStore.save(detection);
    }

    /** Only confirmed salary records — the sole input for future financial
     * calculations. Never returns pending or dismissed records. */
    public SalaryDetection[] findConfirmed(Long userId) {
        return detectionStore.findConfirmedByUser(userId);
    }

    /**
     * Confirmed SALARY records only (FREELANCE confirmed records are
     * excluded by design). Returns the FULL array including records with
     * stale or same-day paydays; the Safe to Spend engine applies
     * {@link SalaryDetection#isEngineEligible} per record (resolved once
     * per computation) to select the earliest upcoming payday D and to
     * credit expected future income. An empty array means "no confirmed
     * salary"; a non-empty array with no eligible records means "payday
     * information stale — re-run detection". The engine never re-derives
     * the predicate; this is the single implementation.
     */
    public SalaryDetection[] findConfirmedSalaries(Long userId) {
        return detectionStore.findConfirmedSalariesByUser(userId);
    }

    private <E extends Enum<E>> E parseEnum(String value, Class<E> enumClass) {
        try {
            return Enum.valueOf(enumClass, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String normalise(String sender) {
        return sender.trim().toLowerCase();
    }
}
