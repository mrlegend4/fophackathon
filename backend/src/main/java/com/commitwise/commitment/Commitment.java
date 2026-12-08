package com.commitwise.commitment;

import com.commitwise.detection.CommitmentDetection;
import com.commitwise.user.AppUser;
import com.commitwise.exception.InvalidCommitmentException;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A user-confirmed recurring commitment, created only from a confirmed
 * detection. Consumed by the future Safe-to-Spend calculation. Held in a
 * plain array by CommitmentFileStore.
 */
public class Commitment extends RecurringObligation {

    private Long id;
    private final AppUser user;
    private final CommitmentDetection detection;
    private final String bankName;
    private final LocalDate nextDueDate;

    public Commitment(AppUser user, CommitmentDetection detection) {
        super(detection.getMerchant(), detection.getEstimatedAmount(),
                detection.getEstimatedFrequency());
        if (user == null) {
            throw new InvalidCommitmentException("user must not be null");
        }
        if (detection == null) {
            throw new InvalidCommitmentException("detection must not be null");
        }
        this.user = user;
        this.detection = detection;
        this.bankName = detection.getBankAccount().getBankName();
        this.nextDueDate = detection.getNextEstimatedPaymentDate();
    }

    public Commitment(Long id, AppUser user, CommitmentDetection detection, String merchant,
                      String bankName, BigDecimal amount, Frequency frequency, LocalDate nextDueDate) {
        super(merchant, amount, frequency);
        if (user == null) {
            throw new InvalidCommitmentException("user must not be null");
        }
        if (detection == null) {
            throw new InvalidCommitmentException("detection must not be null");
        }
        this.id = id;
        this.user = user;
        this.detection = detection;
        this.bankName = bankName;
        this.nextDueDate = nextDueDate;
    }

    public Long getId() {
        return id;
    }

    public void assignId(Long id) {
        this.id = id;
    }

    public AppUser getUser() {
        return user;
    }

    public CommitmentDetection getDetection() {
        return detection;
    }

    public String getBankName() {
        return bankName;
    }

    // --- RecurringObligation contract ---

    @Override
    public LocalDate nextDueDate() {
        return nextDueDate;
    }

    @Override
    public boolean isActive() {
        return true;
    }

    @Override
    public String statusLabel() {
        return "ACTIVE_COMMITMENT";
    }
}
