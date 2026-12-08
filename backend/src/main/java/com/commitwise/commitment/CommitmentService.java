package com.commitwise.commitment;

import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.CommitmentNotFoundException;
import com.commitwise.exception.CommitmentStateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Handles the user confirmation workflow and persistence of active
 * commitments. Duplicate prevention runs polymorphically over
 * RecurringObligation (both detections and commitments answer
 * matchesMerchant).
 */
@Service
public class CommitmentService {

    private static final Logger log = LoggerFactory.getLogger(CommitmentService.class);

    private final CommitmentDetectionFileStore detectionStore;
    private final CommitmentFileStore commitmentStore;

    public CommitmentService(
            CommitmentDetectionFileStore detectionStore,
            CommitmentFileStore commitmentStore) {
        this.detectionStore = detectionStore;
        this.commitmentStore = commitmentStore;
    }

    public Commitment confirm(Long userId, Long detectionId) {
        CommitmentDetection detection = requireOwnedDetection(userId, detectionId);
        if (detection.getStatus() != CommitmentDetection.Status.PENDING_CONFIRMATION) {
            throw new CommitmentStateException(
                    "Detection " + detectionId + " is already " + detection.statusLabel());
        }
        if (commitmentStore.existsByUserIdAndMerchantIgnoreCase(userId, detection.getMerchant())) {
            throw new CommitmentStateException(
                    "An active commitment for " + detection.getMerchant() + " already exists");
        }
        detection.confirm();
        detectionStore.save(detection);
        Commitment commitment = commitmentStore.save(
                new Commitment(detection.getBankAccount().getUser(), detection));
        log.info("Confirmed obligation: {}", commitment.describe());
        return commitment;
    }

    public void dismiss(Long userId, Long detectionId) {
        CommitmentDetection detection = requireOwnedDetection(userId, detectionId);
        switch (detection.getStatus()) {
            case CONFIRMED -> throw new CommitmentStateException(
                    "Detection " + detectionId + " is already confirmed and cannot be dismissed");
            case DISMISSED -> throw new CommitmentStateException(
                    "Detection " + detectionId + " is already dismissed");
            case PENDING_CONFIRMATION -> {
                detection.dismiss();
                detectionStore.save(detection);
                log.info("Dismissed obligation: {}", detection.describe());
            }
        }
    }

    public Commitment[] findActive(Long userId) {
        return commitmentStore.findByUserIdOrderByNextDueDateAsc(userId);
    }

    public Commitment findById(Long userId, Long commitmentId) {
        Commitment commitment = commitmentStore.findById(commitmentId);
        if (commitment == null || !commitment.getUser().getId().equals(userId)) {
            throw new CommitmentNotFoundException(
                    "Commitment " + commitmentId + " not found");
        }
        return commitment;
    }

    private CommitmentDetection requireOwnedDetection(Long userId, Long detectionId) {
        CommitmentDetection detection = detectionStore.findById(detectionId);
        if (detection == null) {
            throw new CommitmentNotFoundException("Detection " + detectionId + " not found");
        }
        if (!detection.getBankAccount().getUser().getId().equals(userId)) {
            // 404, not 403: do not reveal other users' detection IDs.
            throw new CommitmentNotFoundException("Detection " + detectionId + " not found");
        }
        return detection;
    }
}
