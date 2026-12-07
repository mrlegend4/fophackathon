package com.commitwise.commitment;

import com.commitwise.dto.Dtos;
import com.commitwise.dto.Dtos.CommitmentDto;
import com.commitwise.dto.Dtos.DetectionDto;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionRepository;
import com.commitwise.user.CurrentUser;
import com.commitwise.user.UserNotAuthenticatedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/commitments")
public class CommitmentController {

    private final CommitmentService commitmentService;
    private final CommitmentDetectionRepository detectionRepository;
    private final CurrentUser currentUser;

    public CommitmentController(
            CommitmentService commitmentService,
            CommitmentDetectionRepository detectionRepository,
            CurrentUser currentUser) {
        this.commitmentService = commitmentService;
        this.detectionRepository = detectionRepository;
        this.currentUser = currentUser;
    }

    /** Confirmed active commitments. */
    @GetMapping
    public ResponseEntity<List<CommitmentDto>> active(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(
                commitmentService.findActive(userId).stream()
                        .map(CommitmentDto::from)
                        .toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<CommitmentDto> details(
            @PathVariable Long id,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(CommitmentDto.from(commitmentService.findById(userId, id)));
    }

    @PostMapping("/{detectionId}/confirm")
    public ResponseEntity<CommitmentDto> confirm(
            @PathVariable Long detectionId,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(CommitmentDto.from(commitmentService.confirm(userId, detectionId)));
    }

    @PostMapping("/{detectionId}/dismiss")
    public ResponseEntity<Map<String, String>> dismiss(
            @PathVariable Long detectionId,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        commitmentService.dismiss(userId, detectionId);
        return ResponseEntity.ok(Map.of("status", "DISMISSED"));
    }

    /** Pending detections, surfaced under the commitments resource too so
     * the frontend needs only one base path. */
    @GetMapping("/pending")
    public ResponseEntity<List<DetectionDto>> pending(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(
                detectionRepository
                        .findByBankAccountUserIdAndStatusOrderByLastDetectedPaymentDateDesc(
                                userId, CommitmentDetection.Status.PENDING_CONFIRMATION)
                        .stream()
                        .map(DetectionDto::from)
                        .toList());
    }

    private Long requireUser(String userHeader) {
        try {
            return currentUser.requireUserId();
        } catch (UserNotAuthenticatedException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
