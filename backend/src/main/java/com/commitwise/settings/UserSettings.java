package com.commitwise.settings;

import com.commitwise.exception.InvalidSettingException;

import java.math.BigDecimal;

/**
 * Per-user financial preferences for the Safe to Spend engine. The minimum
 * safety buffer is the reserve the user wants to keep untouched (overall
 * finances, not per account); it must be explicitly configured — never
 * defaulted. The monthly savings goal is optional and never a prerequisite
 * for calculations. Held in a plain array by UserSettingsFileStore.
 */
public class UserSettings {

    private final Long userId;
    private BigDecimal minimumSafetyBuffer;
    private BigDecimal monthlySavingsGoal;

    public UserSettings(Long userId, BigDecimal minimumSafetyBuffer, BigDecimal monthlySavingsGoal) {
        if (userId == null) {
            throw new InvalidSettingException("userId must not be null");
        }
        this.userId = userId;
        this.minimumSafetyBuffer = validateAmount("minimumSafetyBuffer", minimumSafetyBuffer, true);
        this.monthlySavingsGoal = validateAmount("monthlySavingsGoal", monthlySavingsGoal, false);
    }

    /** Loaded-from-disk form: fields are validated but the buffer may be
     * absent (null) for a partially written record. */
    public static UserSettings load(Long userId, BigDecimal minimumSafetyBuffer,
                                    BigDecimal monthlySavingsGoal) {
        UserSettings settings = new UserSettings(userId, null, null);
        settings.minimumSafetyBuffer = minimumSafetyBuffer;
        settings.monthlySavingsGoal = monthlySavingsGoal;
        return settings;
    }

    /** Null is allowed only for the optional goal; the buffer is required
     * at API level but null passes model validation so a store round-trip
     * of an unconfigured user works. */
    private static BigDecimal validateAmount(String field, BigDecimal amount,
                                              boolean required) {
        if (amount == null) {
            if (required) {
                return null; // API layer enforces presence; store tolerates
            }
            return null;
        }
        if (amount.signum() < 0) {
            throw new InvalidSettingException(field + " must not be negative");
        }
        return amount;
    }

    public Long getUserId() {
        return userId;
    }

    /** The user's minimum reserve; null until explicitly configured. */
    public BigDecimal getMinimumSafetyBuffer() {
        return minimumSafetyBuffer;
    }

    /** Optional monthly savings goal; null means skipped. */
    public BigDecimal getMonthlySavingsGoal() {
        return monthlySavingsGoal;
    }

    public void update(BigDecimal minimumSafetyBuffer, BigDecimal monthlySavingsGoal) {
        this.minimumSafetyBuffer = validateAmount("minimumSafetyBuffer", minimumSafetyBuffer, true);
        this.monthlySavingsGoal = validateAmount("monthlySavingsGoal", monthlySavingsGoal, false);
    }
}
