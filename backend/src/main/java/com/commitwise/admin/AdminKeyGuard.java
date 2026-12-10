package com.commitwise.admin;

import com.commitwise.exception.AdminKeyNotConfiguredException;
import com.commitwise.exception.AdminNotAuthorizedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

/**
 * Backend-only Admin Key guard for the simulator API. The key is read
 * from the COMMITWISE_ADMIN_KEY environment variable (backend/.env is
 * the developer fallback, following the Gemini configuration pattern).
 * The key value is never logged, never returned by any API, never
 * accepted as a query parameter — only the X-Admin-Key header.
 *
 * <p>Comparison is constant-time via MessageDigest.isEqual. When the
 * configured key is absent or blank, every check fails closed with
 * AdminKeyNotConfiguredException (HTTP 503) — authentication is never
 * silently disabled.</p>
 *
 * <p>Hackathon-grade access protection only: no TLS, rate limiting,
 * rotation or per-admin identity. The production path remains Spring
 * Security + JWT.</p>
 */
@Component
public class AdminKeyGuard {

    private static final String ADMIN_KEY_ENV = "COMMITWISE_ADMIN_KEY";
    private static final String HEADER = "X-Admin-Key";

    private final String configuredKey;

    public AdminKeyGuard(@Value("${commitwise.data-dir}") String dataDir) {
        this.configuredKey = resolveKey(Path.of(dataDir).getParent().resolve(".env"));
    }

    /**
     * Validates the request header. Missing/invalid key -> 401; blank
     * server configuration -> 503 (fail closed).
     */
    public void requireAdmin(String headerValue) {
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new AdminKeyNotConfiguredException(
                    "COMMITWISE_ADMIN_KEY is not configured; the admin simulator API "
                    + "is disabled. Set the environment variable and restart.");
        }
        if (headerValue == null || headerValue.isBlank()) {
            throw new AdminNotAuthorizedException(
                    "Missing " + HEADER + " header");
        }
        if (!constantTimeEquals(configuredKey, headerValue)) {
            throw new AdminNotAuthorizedException("Invalid admin key");
        }
    }

    /** Header name the guard reads. */
    public static String headerName() {
        return HEADER;
    }

    /** True only when a usable key is configured (used by /status). */
    public boolean isConfigured() {
        return configuredKey != null && !configuredKey.isBlank();
    }

    /**
     * Environment variable first, then backend/.env (developer
     * fallback), then null. Mirrors the Gemini key resolution pattern
     * without widening that package-private helper.
     */
    private static String resolveKey(Path envFile) {
        String env = System.getenv(ADMIN_KEY_ENV);
        if (env != null && !env.isBlank()) {
            return env;
        }
        String fromFile = readEnvFile(envFile, ADMIN_KEY_ENV);
        if (fromFile != null && !fromFile.isBlank()) {
            return fromFile;
        }
        return null;
    }

    /** Minimal .env KEY=VALUE reader; never returns the value to a log. */
    private static String readEnvFile(Path file, String key) {
        if (!Files.exists(file)) {
            return null;
        }
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq > 0 && line.substring(0, eq).trim().equals(key)) {
                    return line.substring(eq + 1).trim();
                }
            }
        } catch (java.io.IOException e) {
            return null;
        }
        return null;
    }

    private static boolean constantTimeEquals(String expected, String provided) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }
}
