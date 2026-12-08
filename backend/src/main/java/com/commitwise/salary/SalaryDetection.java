package com.commitwise.salary;

import com.commitwise.bank.BankAccount;
import com.commitwise.commitment.Frequency;
import com.commitwise.commitment.RecurringObligation;
import com.commitwise.exception.InvalidSalaryException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/**
 * An AI-detected potential recurring salary. Always starts as
 * PENDING_CONFIRMATION; only user confirmation promotes it to confirmed
 * income. Estimated fields come from Gemini grounded in real transaction
 * evidence and must never be presented as user-confirmed facts. Storage is
 * a plain array in SalaryDetectionFileStore; supporting transaction ids are
 * a plain long[] with a separate length.
 */
public class SalaryDetection extends RecurringObligation {

    public enum Status {
        PENDING_CONFIRMATION, CONFIRMED, DISMISSED
    }

    public enum PayFrequency {
        WEEKLY, BIWEEKLY, MONTHLY, QUARTERLY, YEARLY
    }

    /** Classification of the detected recurring income stream. */
    public enum IncomeType {
        SALARY, FREELANCE, OTHER
    }

    private Long id;
    private final BankAccount bankAccount;
    private final PayFrequency frequency;

    /** Null when evidence is insufficient; never fabricated. */
    private final LocalDate nextPayday;

    private final LocalDate lastReceivedDate;

    private final String explanation;

    /** 0-100, from Gemini grounded in the provided evidence. */
    private final Integer confidence;

    private final long[] supportingTransactionIds;
    private final int supportingTransactionIdCount;
    private Status status;

    /** Classification of this recurring income stream. */
    private final IncomeType incomeType;

    /**
     * Irregularity note from Gemini's analysis (amount or timing
     * variance); empty when the pattern is clean.
     */
    private final String irregularities;

    public SalaryDetection(BankAccount bankAccount, String employer, BigDecimal amount,
                           PayFrequency frequency, LocalDate lastReceivedDate,
                           LocalDate nextPayday, String explanation, Integer confidence,
                           long[] supportingTransactionIds, int supportingTransactionIdCount,
                           String irregularities, Status status) {
        this(bankAccount, employer, amount, frequency, lastReceivedDate, nextPayday,
                explanation, confidence, supportingTransactionIds,
                supportingTransactionIdCount, irregularities, status, IncomeType.SALARY);
    }

    public SalaryDetection(BankAccount bankAccount, String employer, BigDecimal amount,
                           PayFrequency frequency, LocalDate lastReceivedDate,
                           LocalDate nextPayday, String explanation, Integer confidence,
                           long[] supportingTransactionIds, int supportingTransactionIdCount,
                           String irregularities, Status status, IncomeType incomeType) {
        super(employer, amount, toFrequency(frequency));
        if (bankAccount == null) {
            throw new InvalidSalaryException("bankAccount must not be null");
        }
        if (frequency == null) {
            throw new InvalidSalaryException("frequency must not be null");
        }
        if (status == null) {
            throw new InvalidSalaryException("status must not be null");
        }
        if (incomeType == null) {
            throw new InvalidSalaryException("incomeType must not be null");
        }
        this.bankAccount = bankAccount;
        this.frequency = frequency;
        this.lastReceivedDate = lastReceivedDate;
        this.nextPayday = nextPayday;
        this.explanation = explanation == null ? "" : explanation;
        this.confidence = confidence == null ? 0 : confidence;
        this.supportingTransactionIds = supportingTransactionIds == null
                ? new long[0] : supportingTransactionIds;
        this.supportingTransactionIdCount = Math.min(
                supportingTransactionIdCount, this.supportingTransactionIds.length);
        this.irregularities = irregularities == null ? "" : irregularities;
        this.status = status;
        this.incomeType = incomeType;
    }

    /** Maps the salary pay frequency onto the shared obligation frequency. */
    private static Frequency toFrequency(PayFrequency frequency) {
        return switch (frequency) {
            case WEEKLY -> Frequency.WEEKLY;
            case BIWEEKLY -> Frequency.WEEKLY; // obligations have no biweekly; nearest cadence
            case MONTHLY -> Frequency.MONTHLY;
            case QUARTERLY -> Frequency.QUARTERLY;
            case YEARLY -> Frequency.YEARLY;
        };
    }

    public Long getId() {
        return id;
    }

    public void assignId(Long id) {
        this.id = id;
    }

    public BankAccount getBankAccount() {
        return bankAccount;
    }

    /** Salary source / employer name. */
    public String getEmployer() {
        return super.getMerchant();
    }

    public PayFrequency getPayFrequency() {
        return frequency;
    }

    public LocalDate getLastReceivedDate() {
        return lastReceivedDate;
    }

    /** Expected next payday; null when evidence is insufficient. */
    public LocalDate getNextPayday() {
        return nextPayday;
    }

    public String getExplanation() {
        return explanation;
    }

    public Integer getConfidence() {
        return confidence;
    }

    /** Defensive copy: callers cannot mutate the stored evidence IDs. */
    public long[] getSupportingTransactionIds() {
        long[] copy = new long[supportingTransactionIdCount];
        System.arraycopy(supportingTransactionIds, 0, copy, 0, supportingTransactionIdCount);
        return copy;
    }

    public int getSupportingTransactionIdCount() {
        return supportingTransactionIdCount;
    }

    /** Noted amount/timing irregularities; empty when the pattern is clean. */
    public String getIrregularities() {
        return irregularities;
    }

    /** Classification of this recurring income stream. */
    public IncomeType getIncomeType() {
        return incomeType;
    }

    public Status getStatus() {
        return status;
    }

    public void confirm() {
        this.status = Status.CONFIRMED;
    }

    public void dismiss() {
        this.status = Status.DISMISSED;
    }

    // --- RecurringObligation contract ---

    @Override
    public LocalDate nextDueDate() {
        return nextPayday;
    }

    @Override
    public boolean isActive() {
        return status == Status.CONFIRMED;
    }

    @Override
    public String statusLabel() {
        return "SALARY_" + status.name();
    }

    @Override
    public String describe() {
        return super.describe() + " into " + bankAccount.getBankName();
    }

    /**
     * Deterministic employer normalization for identity comparisons:
     * null-to-empty, trim, collapse internal whitespace runs to one space,
     * then lowercase using Locale.ROOT. No fuzzy matching, no suffix
     * stripping. Comparison-only; display strings stay as stored.
     */
    public static String normalizeEmployer(String employer) {
        if (employer == null) {
            return "";
        }
        String trimmed = employer.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(trimmed.length());
        boolean inWhitespace = false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isWhitespace(c)) {
                inWhitespace = true;
            } else {
                if (inWhitespace && sb.length() > 0) {
                    sb.append(' ');
                }
                inWhitespace = false;
                sb.append(c);
            }
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /**
     * Engine-eligibility contract (approved v3): a confirmed SALARY record
     * may determine the Safe to Spend payday D and be credited as expected
     * future income iff its next payday exists and is strictly after the
     * given day. Same-day and overdue paydays are ineligible (D must
     * never be 0); the record itself stays visible in the confirmed array
     * until a detection run with real evidence refreshes it. The engine
     * resolves {@code today} once per computation and calls this single
     * predicate so the rule has exactly one implementation.
     */
    public boolean isEngineEligible(LocalDate today) {
        return status == Status.CONFIRMED
                && incomeType == IncomeType.SALARY
                && nextPayday != null
                && nextPayday.isAfter(today);
    }
}
