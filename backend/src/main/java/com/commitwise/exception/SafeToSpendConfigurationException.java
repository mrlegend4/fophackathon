package com.commitwise.exception;

/**
 * Thrown when the Safe to Spend engine cannot run because the user's
 * financial configuration is incomplete or stale. Carries a machine-
 * readable reason the API layer surfaces as the error code.
 */
public class SafeToSpendConfigurationException extends CommitWiseException {

    /** Why the calculation cannot proceed. */
    public enum Reason {
        /** The user has not configured a minimum safety buffer. */
        SETTINGS_REQUIRED,
        /** No connected bank accounts. */
        NO_CONNECTED_ACCOUNTS,
        /** A connected account has no balance configured. */
        ACCOUNT_BALANCE_MISSING,
        /** No confirmed salary record exists. */
        INCOME_REQUIRED,
        /** Confirmed salaries exist but none has an eligible future payday. */
        PAYDAY_STALE,
        /** A confirmed commitment has a missing or overdue next due date. */
        COMMITMENT_SCHEDULE_STALE
    }

    private final Reason reason;

    public SafeToSpendConfigurationException(Reason reason, String message) {
        super(message);
        if (reason == null) {
            throw new IllegalArgumentException("reason must not be null");
        }
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
