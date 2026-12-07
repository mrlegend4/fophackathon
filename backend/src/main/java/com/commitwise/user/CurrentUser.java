package com.commitwise.user;

import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Resolves the current user from the X-User-Id header. This is a
 * hackathon-grade stand-in for real authentication: every repository query
 * still scopes by user id, so ownership is enforced, but the header itself
 * is not cryptographically verified. Replace with Spring Security + JWT
 * before production.
 */
@Component
public class CurrentUser {

    public Long requireUserId() {
        var attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            throw new IllegalStateException("No request context available");
        }
        String header = attributes.getRequest().getHeader("X-User-Id");
        if (header == null || header.isBlank()) {
            throw new UserNotAuthenticatedException("Missing X-User-Id header");
        }
        try {
            long id = Long.parseLong(header.trim());
            if (id <= 0) {
                throw new UserNotAuthenticatedException("Invalid X-User-Id header");
            }
            return id;
        } catch (NumberFormatException e) {
            throw new UserNotAuthenticatedException("Invalid X-User-Id header");
        }
    }
}
