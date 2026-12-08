package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import com.commitwise.commitment.Frequency;
import com.commitwise.commitment.RecurringObligation;
import com.commitwise.exception.InvalidCommitmentException;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An AI-detected potential recurring commitment. Always starts as
 * PENDING_CONFIRMATION; only user confirmation promotes it to an active
 * commitment. Estimated fields come from analysis and must never be
 * presented as user-confirmed facts. Storage is a plain array in
 * CommitmentDetectionFileStore; supporting transaction IDs are stored in
 * a plain long[] with a separate length counter.
 */
public class CommitmentDetection extends RecurringObligation {

    public enum Status {
        PENDING_CONFIRMATION, CONFIRMED, DISMISSED
    }

    public enum Category {
        LOANS, BNPL, SUBSCRIPTIONS, INSURANCE, CREDIT_CARDS, UTILITIES, OTHER
    }

    private Long id;
    private final BankAccount bankAccount;
    private final Category category;
    private final LocalDate lastDetectedPaymentDate;

    /** Null when evidence is insufficient; never fabricated. */
    private final LocalDate nextEstimatedPaymentDate;

    private final String explanation;

    /** 0-100, from Gemini grounded in the provided evidence. */
    private final Integer confidence;

    private final long[] supportingTransactionIds;
    private final int supportingTransactionIdCount;
    private Status status;

    public CommitmentDetection(BankAccount bankAccount, String merchant, Category category,
                               BigDecimal estimatedAmount, Frequency estimatedFrequency,
                               LocalDate lastDetectedPaymentDate, LocalDate nextEstimatedPaymentDate,
                               String explanation, Integer confidence,
                               long[] supportingTransactionIds, int supportingTransactionIdCount,
                               Status status) {
        super(merchant, estimatedAmount, estimatedFrequency);
        if (bankAccount == null) {
            throw new InvalidCommitmentException("bankAccount must not be null");
        }
        if (category == null) {
            throw new InvalidCommitmentException("category must not be null");
        }
        if (status == null) {
            throw new InvalidCommitmentException("status must not be null");
        }
        this.bankAccount = bankAccount;
        this.category = category;
        this.lastDetectedPaymentDate = lastDetectedPaymentDate;
        this.nextEstimatedPaymentDate = nextEstimatedPaymentDate;
        this.explanation = explanation == null ? "" : explanation;
        this.confidence = confidence == null ? 0 : confidence;
        this.supportingTransactionIds = supportingTransactionIds == null
                ? new long[0] : supportingTransactionIds;
        this.supportingTransactionIdCount = Math.min(
                supportingTransactionIdCount, this.supportingTransactionIds.length);
        this.status = status;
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

    public Category getCategory() {
        return category;
    }

    public BigDecimal getEstimatedAmount() {
        return super.getAmount();
    }

    public Frequency getEstimatedFrequency() {
        return super.getFrequency();
    }

    public LocalDate getLastDetectedPaymentDate() {
        return lastDetectedPaymentDate;
    }

    public LocalDate getNextEstimatedPaymentDate() {
        return nextEstimatedPaymentDate;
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
        return nextEstimatedPaymentDate;
    }

    @Override
    public boolean isActive() {
        return status == Status.CONFIRMED;
    }

    @Override
    public String statusLabel() {
        return "DETECTION_" + status.name();
    }

    @Override
    public String describe() {
        return super.describe() + " via " + bankAccount.getBankName();
    }
}
