package com.commitwise.exception;

/**
 * Admin API is configured incorrectly: COMMITWISE_ADMIN_KEY is absent or
 * blank. Admin endpoints fail closed with HTTP 503 rather than silently
 * disabling authentication. Never includes the key value.
 */
public class AdminKeyNotConfiguredException extends CommitWiseException {

    public AdminKeyNotConfiguredException(String message) {
        super(message);
    }
}
