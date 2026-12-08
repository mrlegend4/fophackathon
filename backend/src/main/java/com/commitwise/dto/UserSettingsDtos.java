package com.commitwise.dto;

import com.commitwise.settings.UserSettings;

import java.math.BigDecimal;

/**
 * API response shapes for user settings. Field names follow the existing
 * DTO conventions; nullable fields serialise as JSON null.
 */
public final class UserSettingsDtos {

    private UserSettingsDtos() {
    }

    public record UserSettingsDto(
            Long userId,
            BigDecimal minimumSafetyBuffer,
            BigDecimal monthlySavingsGoal,
            boolean minimumSafetyBufferConfigured) {

        public static UserSettingsDto from(UserSettings s) {
            return new UserSettingsDto(
                    s.getUserId(),
                    s.getMinimumSafetyBuffer(),
                    s.getMonthlySavingsGoal(),
                    s.getMinimumSafetyBuffer() != null);
        }
    }

    public record UpdateUserSettingsRequest(
            BigDecimal minimumSafetyBuffer,
            BigDecimal monthlySavingsGoal) {
    }
}
