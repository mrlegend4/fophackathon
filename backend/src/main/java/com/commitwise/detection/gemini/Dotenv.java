package com.commitwise.detection.gemini;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Minimal .env reader used by the Gemini configuration. Real environment
 * variables always take precedence; backend/.env is the developer fallback.
 * Uses plain arrays only.
 */
final class Dotenv {

    private Dotenv() {
    }

    /** Value from the .env file, or null when absent. Never reads env vars. */
    static String fromFile(Path path, String key) {
        if (!Files.exists(path)) {
            return null;
        }
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                if (trimmed.substring(0, eq).trim().equals(key)) {
                    return trimmed.substring(eq + 1).trim();
                }
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    /** Environment variable first, then .env, then the default. */
    static String resolve(Path file, String key, String fallback) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env;
        }
        String fromFile = fromFile(file, key);
        if (fromFile != null && !fromFile.isBlank()) {
            return fromFile;
        }
        return fallback;
    }
}
