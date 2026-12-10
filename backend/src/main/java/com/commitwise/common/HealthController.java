package com.commitwise.common;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Anonymous liveness endpoint for platform health checks (Render's Health
 * Check Path). Deliberately minimal: no X-User-Id, no data access, no
 * external calls, and nothing about the environment is exposed — just a
 * static UP marker so a 200 unambiguously means "the application is
 * serving requests".
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    public record HealthDto(String status) {
    }

    @GetMapping
    public ResponseEntity<HealthDto> health() {
        return ResponseEntity.ok(new HealthDto("UP"));
    }
}
