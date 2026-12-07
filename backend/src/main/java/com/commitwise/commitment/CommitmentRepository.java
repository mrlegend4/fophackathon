package com.commitwise.commitment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CommitmentRepository extends JpaRepository<Commitment, Long> {

    List<Commitment> findByUserIdOrderByNextDueDateAsc(Long userId);

    Optional<Commitment> findByDetectionId(Long detectionId);

    boolean existsByUserIdAndMerchantIgnoreCase(Long userId, String merchant);
}
