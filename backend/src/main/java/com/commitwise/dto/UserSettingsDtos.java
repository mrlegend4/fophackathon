package com.commitwise.dto;

import com.commitwise.settings.UserSettings;

import java.math.BigDecimal;

/**
 * API response shapes for user settings. Field names follow the existing
 * DTO conventions; nullable fields serialise as JSON null. The legacy
 * monthlySavingsGoal field was removed from the product; clients that
 * still send it in a PUT body are tolerated (unknown JSON fields are
 * ignored) and it is never persisted.
 */
public final class UserSettingsDtos {

    private UserSettingsDtos() {
    }

    public record UserSettingsDto(
            Long userId,
            BigDecimal minimumSafetyBuffer,
            boolean minimumSafetyBufferConfigured) {

        public static UserSettingsDto from(UserSettings s) {
            return new UserSettingsDto(
                    s.getUserId(),
                    s.getMinimumSafetyBuffer(),
                    s.getMinimumSafetyBuffer() != null);
        }
    }

    public record UpdateUserSettingsRequest(
            BigDecimal minimumSafetyBuffer) {
    }
}
