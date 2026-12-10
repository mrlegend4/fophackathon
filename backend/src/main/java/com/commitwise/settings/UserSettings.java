package com.commitwise.settings;

import com.commitwise.exception.InvalidSettingException;

import java.math.BigDecimal;

/**
 * Per-user financial preferences for the Safe to Spend engine. The minimum
 * safety buffer is the reserve the user wants to keep untouched (overall
 * finances, not per account); it must be explicitly configured — never
 * defaulted. Held in a plain array by UserSettingsFileStore. The legacy
 * monthly savings goal field was removed from the product; the file store
 * keeps reading (and skipping) the old 3-field lines for compatibility.
 */
public class UserSettings {

    private final Long userId;
    private BigDecimal minimumSafetyBuffer;

    public UserSettings(Long userId, BigDecimal minimumSafetyBuffer) {
        if (userId == null) {
            throw new InvalidSettingException("userId must not be null");
        }
        this.userId = userId;
        this.minimumSafetyBuffer = validateAmount("minimumSafetyBuffer", minimumSafetyBuffer);
    }

    /** Loaded-from-disk form: fields are validated but the buffer may be
     * absent (null) for a partially written record. */
    public static UserSettings load(Long userId, BigDecimal minimumSafetyBuffer) {
        UserSettings settings = new UserSettings(userId, null);
        settings.minimumSafetyBuffer = minimumSafetyBuffer;
        return settings;
    }

    /** Null passes model validation so a store round-trip of an
     *  unconfigured user works; the API layer enforces presence. */
    private static BigDecimal validateAmount(String field, BigDecimal amount) {
        if (amount == null) {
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

    public void update(BigDecimal minimumSafetyBuffer) {
        this.minimumSafetyBuffer = validateAmount("minimumSafetyBuffer", minimumSafetyBuffer);
    }
}
