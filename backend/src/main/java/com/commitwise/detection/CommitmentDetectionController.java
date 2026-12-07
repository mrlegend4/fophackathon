package com.commitwise.detection;

import com.commitwise.dto.Dtos;
import com.commitwise.dto.Dtos.DetectionDto;
import com.commitwise.dto.Dtos.DetectionRunDto;
import com.commitwise.user.CurrentUser;
import com.commitwise.user.UserNotAuthenticatedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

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
                    outcome.created().size(),
                    outcome.created().stream().map(DetectionDto::from).toList(),
                    outcome.pending().stream().map(DetectionDto::from).toList()));
        } catch (InsufficientHistoryException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** Pending detections awaiting user review. */
    @GetMapping("/pending")
    public ResponseEntity<List<DetectionDto>> pending(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(
                detectionService.findPending(userId).stream()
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
