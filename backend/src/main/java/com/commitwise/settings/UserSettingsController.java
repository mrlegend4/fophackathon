package com.commitwise.settings;

import com.commitwise.dto.UserSettingsDtos.UpdateUserSettingsRequest;
import com.commitwise.dto.UserSettingsDtos.UserSettingsDto;
import com.commitwise.exception.InvalidSettingException;
import com.commitwise.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/user-settings")
public class UserSettingsController {

    private final UserSettingsFileStore settingsStore;
    private final CurrentUser currentUser;

    public UserSettingsController(
            UserSettingsFileStore settingsStore,
            CurrentUser currentUser) {
        this.settingsStore = settingsStore;
        this.currentUser = currentUser;
    }

    /**
     * The authenticated user's settings. 200 with the record (nullable
     * fields) — never another user's; a missing record returns nulls with
     * minimumSafetyBufferConfigured=false rather than 404, so the client
     * can distinguish "not configured" from "error".
     */
    @GetMapping
    public ResponseEntity<UserSettingsDto> get(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        UserSettings settings = settingsStore.findByUserId(userId);
        if (settings == null) {
            return ResponseEntity.ok(new UserSettingsDto(userId, null, null, false));
        }
        return ResponseEntity.ok(UserSettingsDto.from(settings));
    }

    /**
     * Creates or replaces the authenticated user's settings. The minimum
     * safety buffer must be present and non-negative; the monthly savings
     * goal is optional (null = skipped, not cleared silently — omitting it
     * in the request clears it, matching a full-record PUT semantics).
     */
    @PutMapping
    public ResponseEntity<UserSettingsDto> update(
            @RequestBody UpdateUserSettingsRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        if (request == null || request.minimumSafetyBuffer() == null) {
            throw new InvalidSettingException(
                    "minimumSafetyBuffer is required and must be explicitly configured");
        }
        if (request.minimumSafetyBuffer().signum() < 0) {
            throw new InvalidSettingException("minimumSafetyBuffer must not be negative");
        }
        if (request.monthlySavingsGoal() != null && request.monthlySavingsGoal().signum() < 0) {
            throw new InvalidSettingException("monthlySavingsGoal must not be negative");
        }
        UserSettings settings = settingsStore.findByUserId(userId);
        if (settings == null) {
            settings = new UserSettings(userId,
                    request.minimumSafetyBuffer(), request.monthlySavingsGoal());
        } else {
            settings.update(request.minimumSafetyBuffer(), request.monthlySavingsGoal());
        }
        settingsStore.save(settings);
        return ResponseEntity.ok(UserSettingsDto.from(settings));
    }

    private Long requireUser(String userHeader) {
        try {
            return currentUser.requireUserId();
        } catch (com.commitwise.user.UserNotAuthenticatedException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
