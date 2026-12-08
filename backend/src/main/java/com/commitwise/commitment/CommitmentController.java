package com.commitwise.commitment;

import com.commitwise.dto.Dtos.CommitmentDto;
import com.commitwise.dto.Dtos.DetectionDto;
import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/commitments")
public class CommitmentController {

    private final CommitmentService commitmentService;
    private final CommitmentDetectionFileStore detectionStore;
    private final CurrentUser currentUser;

    public CommitmentController(
            CommitmentService commitmentService,
            CommitmentDetectionFileStore detectionStore,
            CurrentUser currentUser) {
        this.commitmentService = commitmentService;
        this.detectionStore = detectionStore;
        this.currentUser = currentUser;
    }

    /** Confirmed active commitments. */
    @GetMapping
    public ResponseEntity<CommitmentDto[]> active(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        Commitment[] commitments = commitmentService.findActive(userId);
        CommitmentDto[] result = new CommitmentDto[commitments.length];
        for (int i = 0; i < commitments.length; i++) {
            result[i] = CommitmentDto.from(commitments[i]);
        }
        return ResponseEntity.ok(result);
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
    public ResponseEntity<DismissedDto> dismiss(
            @PathVariable Long detectionId,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        commitmentService.dismiss(userId, detectionId);
        return ResponseEntity.ok(new DismissedDto("DISMISSED"));
    }

    /** Pending detections, surfaced under the commitments resource too so
     * the frontend needs only one base path. */
    @GetMapping("/pending")
    public ResponseEntity<DetectionDto[]> pending(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        CommitmentDetection[] pending =
                detectionStore.findByUserAndStatusOrderByDateDesc(
                        userId, CommitmentDetection.Status.PENDING_CONFIRMATION);
        DetectionDto[] result = new DetectionDto[pending.length];
        for (int i = 0; i < pending.length; i++) {
            result[i] = DetectionDto.from(pending[i]);
        }
        return ResponseEntity.ok(result);
    }

    /** Mirrors the previous Map.of("status", "DISMISSED") shape. */
    public record DismissedDto(String status) {
    }

    private Long requireUser(String userHeader) {
        try {
            return currentUser.requireUserId();
        } catch (com.commitwise.user.UserNotAuthenticatedException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
