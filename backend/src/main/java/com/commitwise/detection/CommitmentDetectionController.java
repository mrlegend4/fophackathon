package com.commitwise.detection;

import com.commitwise.dto.Dtos.DetectionDto;
import com.commitwise.dto.Dtos.DetectionRunDto;
import com.commitwise.user.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/commitment-detections")
public class CommitmentDetectionController {

    private final CommitmentDetectionService detectionService;
    private final CurrentUser currentUser;

    public CommitmentDetectionController(
            CommitmentDetectionService detectionService,
            CurrentUser currentUser) {
        this.detectionService = detectionService;
        this.currentUser = currentUser;
    }

    /** Triggers a detection run. 201 with the outcome, or an error status. */
    @PostMapping("/run")
    public ResponseEntity<DetectionRunDto> runDetection(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        try {
            CommitmentDetectionService.DetectionOutcome outcome =
                    detectionService.runDetection(userId);
            return ResponseEntity.status(HttpStatus.CREATED).body(new DetectionRunDto(
                    outcome.candidatesAnalysed(),
                    outcome.createdCount(),
                    toDtos(outcome.created()),
                    toDtos(outcome.pending())));
        } catch (InsufficientHistoryException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** Pending detections awaiting user review. */
    @GetMapping("/pending")
    public ResponseEntity<DetectionDto[]> pending(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(toDtos(detectionService.findPending(userId)));
    }

    private static DetectionDto[] toDtos(CommitmentDetection[] detections) {
        DetectionDto[] result = new DetectionDto[detections.length];
        for (int i = 0; i < detections.length; i++) {
            result[i] = DetectionDto.from(detections[i]);
        }
        return result;
    }

    private Long requireUser(String userHeader) {
        try {
            return currentUser.requireUserId();
        } catch (com.commitwise.user.UserNotAuthenticatedException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
