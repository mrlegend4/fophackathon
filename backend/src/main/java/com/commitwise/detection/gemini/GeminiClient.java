package com.commitwise.detection.gemini;

import com.google.genai.Client;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.GenerateContentConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.Map;

/**
 * Thin wrapper around the official Google Gen AI Java SDK. Constructed with
 * whatever configuration is present; if the API key is missing the first
 * call fails loudly with a configuration error. Never falls back to mock
 * output.
 */
@Service
public class GeminiClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiClient.class);

    private final String apiKey;
    private final String model;
    private volatile Client client;

    public GeminiClient() {
        Map<String, String> dotenv = Dotenv.load(Path.of(".env"));
        this.apiKey = Dotenv.resolve("GEMINI_API_KEY", dotenv.get("GEMINI_API_KEY"), "");
        this.model = Dotenv.resolve("GEMINI_MODEL", dotenv.get("GEMINI_MODEL"),
                "gemini-2.0-flash");
        if (!this.apiKey.isEmpty()) {
            log.info("Gemini client configured with model {}", this.model);
        } else {
            log.warn("GEMINI_API_KEY is not set; commitment detection will return a "
                    + "configuration error until it is configured.");
        }
    }

    private Client client() {
        Client local = client;
        if (local == null) {
            synchronized (this) {
                local = client;
                if (local == null) {
                    if (apiKey.isEmpty()) {
                        throw new GeminiNotConfiguredException(
                                "GEMINI_API_KEY is not configured. Commitment detection "
                                + "requires a real Gemini connection; no mock results are "
                                + "produced. Set GEMINI_API_KEY in the environment or "
                                + "backend/.env and restart.");
                    }
                    local = Client.builder().apiKey(apiKey).build();
                    client = local;
                }
            }
        }
        return local;
    }

    /**
     * Sends the prompt and returns the raw text. JSON output is enforced
     * through the response-mime-type config; parsing and validation happen
     * in the calling service.
     */
    public String generateJson(String systemPrompt, String userPrompt) {
        try {
            GenerateContentConfig config = GenerateContentConfig.builder()
                    .responseMimeType("application/json")
                    .maxOutputTokens(4096)
                    .temperature(0.1f)
                    .build();
            GenerateContentResponse response = client().models.generateContent(
                    model,
                    systemPrompt + "\n\n" + userPrompt,
                    config);
            String text = response.text();
            if (text == null || text.isBlank()) {
                throw new GeminiException("Gemini returned an empty response");
            }
            return text;
        } catch (GeminiNotConfiguredException | GeminiException e) {
            throw e;
        } catch (Exception e) {
            // Covers API failures, rate limits and transport errors without
            // leaking request contents into logs.
            log.error("Gemini API call failed: {}", e.getMessage());
            throw new GeminiException("Gemini API call failed: " + e.getMessage(), e);
        }
    }
}
