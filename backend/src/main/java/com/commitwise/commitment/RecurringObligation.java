package com.commitwise.commitment;

import com.commitwise.exception.InvalidCommitmentException;

import java.math.BigDecimal;

/**
 * Abstract parent of every recurring financial obligation tracked by
 * CommitWise. Both AI-detected candidates ({@link CommitmentDetection})
 * and user-confirmed obligations ({@link Commitment}) share this
 * identity: a merchant, an amount and a frequency. Subclasses define
 * what "active" means and how the next due date is derived; services
 * treat them polymorphically, e.g. when checking duplicate merchants
 * across both record kinds.
 */
public abstract class RecurringObligation {

    private final String merchant;
    private final BigDecimal amount;
    private final Frequency frequency;

    protected RecurringObligation(String merchant, BigDecimal amount, Frequency frequency) {
        if (merchant == null || merchant.isBlank()) {
            throw new InvalidCommitmentException("merchant must not be blank");
        }
        if (amount == null || amount.signum() < 0) {
            throw new InvalidCommitmentException("amount must be zero or positive");
        }
        if (frequency == null) {
            throw new InvalidCommitmentException("frequency must not be null");
        }
        this.merchant = merchant;
        this.amount = amount;
        this.frequency = frequency;
    }

    public final String getMerchant() {
        return merchant;
    }

    public final BigDecimal getAmount() {
        return amount;
    }

    public final Frequency getFrequency() {
        return frequency;
    }

    /** Case-insensitive merchant identity used for duplicate detection. */
    public final boolean matchesMerchant(String other) {
        return other != null && merchant.trim().equalsIgnoreCase(other.trim());
    }

    /** Next payment the user should expect, or null if unknown. */
    public abstract java.time.LocalDate nextDueDate();

    /** Whether this obligation currently counts as an active commitment. */
    public abstract boolean isActive();

    /** Human-readable state label for logs and summaries. */
    public abstract String statusLabel();

    /** One-line description used in polymorphic logging. */
    public String describe() {
        return merchant + " (" + frequency + ", " + amount.toPlainString() + ") — " + statusLabel();
    }
}
