package com.commitwise.salary;

import com.commitwise.dto.SalaryDtos.SalaryDetectionDto;
import com.commitwise.dto.SalaryDtos.SalaryRunDto;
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
@RequestMapping("/api/salary-detections")
public class SalaryDetectionController {

    private final SalaryDetectionService detectionService;
    private final SalaryDetectionFileStore detectionStore;
    private final CurrentUser currentUser;

    public SalaryDetectionController(
            SalaryDetectionService detectionService,
            SalaryDetectionFileStore detectionStore,
            CurrentUser currentUser) {
        this.detectionService = detectionService;
        this.detectionStore = detectionStore;
        this.currentUser = currentUser;
    }

    /** Triggers a salary detection run. 201 with the outcome, or an error status. */
    @PostMapping("/run")
    public ResponseEntity<SalaryRunDto> runDetection(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        try {
            SalaryDetectionService.DetectionOutcome outcome =
                    detectionService.runDetection(userId);
            return ResponseEntity.status(HttpStatus.CREATED).body(new SalaryRunDto(
                    outcome.candidatesAnalysed(),
                    outcome.createdCount(),
                    toDtos(outcome.created()),
                    toDtos(outcome.pending())));
        } catch (InsufficientIncomeHistoryException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** Pending salary detections awaiting user review. */
    @GetMapping("/pending")
    public ResponseEntity<SalaryDetectionDto[]> pending(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(toDtos(detectionService.findPending(userId)));
    }

    /**
     * Confirmed salary information for the current user. The only salary
     * data future financial calculations may consume; never includes
     * pending or dismissed records.
     */
    @GetMapping("/confirmed")
    public ResponseEntity<SalaryDetectionDto[]> confirmed(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(toDtos(detectionService.findConfirmed(userId)));
    }

    @PostMapping("/{detectionId}/confirm")
    public ResponseEntity<SalaryDetectionDto> confirm(
            @PathVariable Long detectionId,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(SalaryDetectionDto.from(confirm(userId, detectionId)));
    }

    @PostMapping("/{detectionId}/dismiss")
    public ResponseEntity<DismissedDto> dismiss(
            @PathVariable Long detectionId,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        dismiss(userId, detectionId);
        return ResponseEntity.ok(new DismissedDto("DISMISSED"));
    }

    /** Mirrors the commitments dismiss response shape. */
    public record DismissedDto(String status) {
    }

    private SalaryDetection confirm(Long userId, Long detectionId) {
        SalaryDetection detection = requireOwnedDetection(userId, detectionId);
        if (detection.getStatus() != SalaryDetection.Status.PENDING_CONFIRMATION) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Salary detection " + detectionId + " is already " + detection.statusLabel());
        }
        if (detectionStore.existsConfirmedForUserAndEmployerIgnoring(
                userId, detection.getEmployer(), detection.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A confirmed salary for " + detection.getEmployer()
                    + " already exists for this user");
        }
        if (detectionStore.countConfirmedSalariesForUser(userId)
                >= SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot confirm more than " + SalaryDetectionFileStore.MAX_CONFIRMED_SALARIES
                    + " salary records");
        }
        detection.confirm();
        return detectionStore.save(detection);
    }

    private void dismiss(Long userId, Long detectionId) {
        SalaryDetection detection = requireOwnedDetection(userId, detectionId);
        switch (detection.getStatus()) {
            case CONFIRMED -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Salary detection " + detectionId + " is already confirmed and cannot be dismissed");
            case DISMISSED -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Salary detection " + detectionId + " is already dismissed");
            case PENDING_CONFIRMATION -> {
                detection.dismiss();
                detectionStore.save(detection);
            }
        }
    }

    private SalaryDetection requireOwnedDetection(Long userId, Long detectionId) {
        SalaryDetection detection = detectionStore.findById(detectionId);
        if (detection == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Salary detection " + detectionId + " not found");
        }
        if (!detection.getBankAccount().getUser().getId().equals(userId)) {
            // 404, not 403: do not reveal other users' detection IDs.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Salary detection " + detectionId + " not found");
        }
        return detection;
    }

    private static SalaryDetectionDto[] toDtos(SalaryDetection[] detections) {
        SalaryDetectionDto[] result = new SalaryDetectionDto[detections.length];
        for (int i = 0; i < detections.length; i++) {
            result[i] = SalaryDetectionDto.from(detections[i]);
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
