package com.commitwise.commitment;

import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetection.Frequency;
import com.commitwise.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A user-confirmed recurring commitment, created only from a confirmed
 * detection. Consumed by the future Safe-to-Spend calculation.
 */
@Entity
@Table(name = "commitments")
public class Commitment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "detection_id", unique = true)
    private CommitmentDetection detection;

    private String merchant;

    private String bankName;

    @Column(precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    private Frequency frequency;

    private LocalDate nextDueDate;

    protected Commitment() {
    }

    public Commitment(AppUser user, CommitmentDetection detection) {
        this.user = user;
        this.detection = detection;
        this.merchant = detection.getMerchant();
        this.bankName = detection.getBankAccount().getBankName();
        this.amount = detection.getEstimatedAmount();
        this.frequency = detection.getEstimatedFrequency();
        this.nextDueDate = detection.getNextEstimatedPaymentDate();
    }

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public CommitmentDetection getDetection() {
        return detection;
    }

    public String getMerchant() {
        return merchant;
    }

    public String getBankName() {
        return bankName;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Frequency getFrequency() {
        return frequency;
    }

    public LocalDate getNextDueDate() {
        return nextDueDate;
    }
}
