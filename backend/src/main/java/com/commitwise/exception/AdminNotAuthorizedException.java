package com.commitwise.exception;

/**
 * Admin API authorization failure: the X-Admin-Key header is missing or
 * does not match the configured key. Mapped to HTTP 401 by the global
 * exception handler. Hackathon-grade access protection — not a
 * replacement for Spring Security, JWT, TLS or rate limiting.
 */
public class AdminNotAuthorizedException extends CommitWiseException {

    public AdminNotAuthorizedException(String message) {
        super(message);
    }
}
