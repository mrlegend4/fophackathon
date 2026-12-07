package com.commitwise.detection;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommitmentDetectionRepository extends JpaRepository<CommitmentDetection, Long> {

    List<CommitmentDetection> findByBankAccountUserIdAndStatusOrderByLastDetectedPaymentDateDesc(
            Long userId, CommitmentDetection.Status status);

    /**
     * Duplicate prevention: a pending or confirmed detection for the same
     * merchant on the same bank account already exists.
     */
    boolean existsByBankAccountIdAndMerchantIgnoreCaseAndStatusIn(
            Long bankAccountId, String merchant, List<CommitmentDetection.Status> statuses);
}
