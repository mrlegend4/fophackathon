package com.commitwise.detection.gemini;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal .env reader used by the Gemini configuration. Real environment
 * variables always take precedence; backend/.env is the developer fallback.
 */
final class Dotenv {

    private Dotenv() {
    }

    static Map<String, String> load(Path path) {
        Map<String, String> values = new HashMap<>();
        if (!Files.exists(path)) {
            return values;
        }
        try {
            for (String line : Files.readAllLines(path)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                values.put(trimmed.substring(0, eq).trim(), trimmed.substring(eq + 1).trim());
            }
        } catch (IOException e) {
            return values;
        }
        return values;
    }

    /** Environment variable first, then .env, then the default. */
    static String resolve(String key, String dotenvValue, String fallback) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env;
        }
        if (dotenvValue != null && !dotenvValue.isBlank()) {
            return dotenvValue;
        }
        return fallback;
    }
}
