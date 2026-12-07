package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * An AI-detected potential recurring commitment. Always starts as
 * PENDING_CONFIRMATION; only user confirmation promotes it to an active
 * commitment. Estimated fields come from analysis and must never be
 * presented as user-confirmed facts.
 */
@Entity
@Table(name = "commitment_detections")
public class CommitmentDetection {

    public enum Status {
        PENDING_CONFIRMATION, CONFIRMED, DISMISSED
    }

    public enum Frequency {
        WEEKLY, MONTHLY, QUARTERLY, YEARLY
    }

    public enum Category {
        LOANS, BNPL, SUBSCRIPTIONS, INSURANCE, CREDIT_CARDS, UTILITIES, OTHER
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bank_account_id")
    private BankAccount bankAccount;

    private String merchant;

    @Enumerated(EnumType.STRING)
    private Category category;

    @Column(precision = 12, scale = 2)
    private BigDecimal estimatedAmount;

    @Enumerated(EnumType.STRING)
    private Frequency estimatedFrequency;

    private LocalDate lastDetectedPaymentDate;

    /** Null when evidence is insufficient; never fabricated. */
    private LocalDate nextEstimatedPaymentDate;

    @Column(length = 500)
    private String explanation;

    /** 0-100, from Gemini grounded in the provided evidence. */
    private Integer confidence;

    /** Supporting transaction IDs, validated against the database. */
    @ElementCollection
    @Column(name = "transaction_id")
    private List<Long> supportingTransactionIds = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    private Status status;

    protected CommitmentDetection() {
    }

    public CommitmentDetection(BankAccount bankAccount, String merchant, Category category,
                               BigDecimal estimatedAmount, Frequency estimatedFrequency,
                               LocalDate lastDetectedPaymentDate, LocalDate nextEstimatedPaymentDate,
                               String explanation, Integer confidence,
                               List<Long> supportingTransactionIds, Status status) {
        this.bankAccount = bankAccount;
        this.merchant = merchant;
        this.category = category;
        this.estimatedAmount = estimatedAmount;
        this.estimatedFrequency = estimatedFrequency;
        this.lastDetectedPaymentDate = lastDetectedPaymentDate;
        this.nextEstimatedPaymentDate = nextEstimatedPaymentDate;
        this.explanation = explanation;
        this.confidence = confidence;
        this.supportingTransactionIds = new ArrayList<>(supportingTransactionIds);
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public BankAccount getBankAccount() {
        return bankAccount;
    }

    public String getMerchant() {
        return merchant;
    }

    public Category getCategory() {
        return category;
    }

    public BigDecimal getEstimatedAmount() {
        return estimatedAmount;
    }

    public Frequency getEstimatedFrequency() {
        return estimatedFrequency;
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

    public List<Long> getSupportingTransactionIds() {
        return supportingTransactionIds;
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
}
