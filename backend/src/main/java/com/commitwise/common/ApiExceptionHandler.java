package com.commitwise.common;

import com.commitwise.detection.gemini.GeminiException;
import com.commitwise.detection.gemini.GeminiNotConfiguredException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(GeminiNotConfiguredException.class)
    public ResponseEntity<Map<String, String>> handleNotConfigured(GeminiNotConfiguredException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of(
                        "error", "GEMINI_NOT_CONFIGURED",
                        "message", e.getMessage()));
    }

    @ExceptionHandler(GeminiException.class)
    public ResponseEntity<Map<String, String>> handleGemini(GeminiException e) {
        log.error("Gemini integration failure: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of(
                        "error", "AI_SERVICE_UNAVAILABLE",
                        "message", "Gemini commitment detection failed. "
                                + "No results were saved. Please retry shortly."));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleResponseStatus(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(Map.of(
                        "error", e.getStatusCode().toString(),
                        "message", e.getReason() == null ? "Request failed" : e.getReason()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleUnexpected(Exception e) {
        log.error("Unexpected server error: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of(
                        "error", "INTERNAL_ERROR",
                        "message", "An unexpected error occurred."));
    }
}
