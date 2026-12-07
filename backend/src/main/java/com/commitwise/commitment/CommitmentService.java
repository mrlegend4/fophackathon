package com.commitwise.commitment;

import com.commitwise.detection.CommitmentDetection;
import com.commitwise.detection.CommitmentDetectionRepository;
import com.commitwise.user.AppUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Handles the user confirmation workflow and persistence of active
 * commitments.
 */
@Service
public class CommitmentService {

    private final CommitmentDetectionRepository detectionRepository;
    private final CommitmentRepository commitmentRepository;

    public CommitmentService(
            CommitmentDetectionRepository detectionRepository,
            CommitmentRepository commitmentRepository) {
        this.detectionRepository = detectionRepository;
        this.commitmentRepository = commitmentRepository;
    }

    @Transactional
    public Commitment confirm(Long userId, Long detectionId) {
        CommitmentDetection detection = requireOwnedDetection(userId, detectionId);
        if (detection.getStatus() != CommitmentDetection.Status.PENDING_CONFIRMATION) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Detection " + detectionId + " is already " + detection.getStatus());
        }
        if (commitmentRepository.existsByUserIdAndMerchantIgnoreCase(
                userId, detection.getMerchant())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An active commitment for " + detection.getMerchant() + " already exists");
        }
        detection.confirm();
        AppUser user = detection.getBankAccount().getUser();
        return commitmentRepository.save(new Commitment(user, detection));
    }

    @Transactional
    public void dismiss(Long userId, Long detectionId) {
        CommitmentDetection detection = requireOwnedDetection(userId, detectionId);
        switch (detection.getStatus()) {
            case CONFIRMED -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Detection " + detectionId + " is already confirmed and cannot be dismissed");
            case DISMISSED -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Detection " + detectionId + " is already dismissed");
            case PENDING_CONFIRMATION -> detection.dismiss();
        }
    }

    public List<Commitment> findActive(Long userId) {
        return commitmentRepository.findByUserIdOrderByNextDueDateAsc(userId);
    }

    public Commitment findById(Long userId, Long commitmentId) {
        Commitment commitment = commitmentRepository.findById(commitmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Commitment " + commitmentId + " not found"));
        if (!commitment.getUser().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Commitment " + commitmentId + " not found");
        }
        return commitment;
    }

    private CommitmentDetection requireOwnedDetection(Long userId, Long detectionId) {
        CommitmentDetection detection = detectionRepository.findById(detectionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Detection " + detectionId + " not found"));
        if (!detection.getBankAccount().getUser().getId().equals(userId)) {
            // 404, not 403: do not reveal other users' detection IDs.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Detection " + detectionId + " not found");
        }
        return detection;
    }
}
