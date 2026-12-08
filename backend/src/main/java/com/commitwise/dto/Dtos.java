package com.commitwise.dto;

import com.commitwise.commitment.Commitment;
import com.commitwise.detection.CommitmentDetection;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * API response shapes. The JSON contracts match the pre-refactor API so
 * the frontend is unaffected: arrays serialise exactly like the Lists
 * they replaced.
 */
public final class Dtos {

    private Dtos() {
    }

    public record DetectionDto(
            Long id,
            String merchant,
            String category,
            BigDecimal estimatedAmount,
            String estimatedFrequency,
            LocalDate lastDetectedPaymentDate,
            LocalDate nextEstimatedPaymentDate,
            String bankName,
            Integer confidence,
            long[] supportingTransactionIds,
            String explanation,
            String status) {

        public static DetectionDto from(CommitmentDetection d) {
            return new DetectionDto(
                    d.getId(),
                    d.getMerchant(),
                    d.getCategory().name(),
                    d.getEstimatedAmount(),
                    d.getEstimatedFrequency().name(),
                    d.getLastDetectedPaymentDate(),
                    d.getNextEstimatedPaymentDate(),
                    d.getBankAccount().getBankName(),
                    d.getConfidence(),
                    d.getSupportingTransactionIds(),
                    d.getExplanation(),
                    d.getStatus().name());
        }
    }

    public record CommitmentDto(
            Long id,
            Long detectionId,
            String merchant,
            String bankName,
            BigDecimal amount,
            String frequency,
            LocalDate nextDueDate) {

        public static CommitmentDto from(Commitment c) {
            return new CommitmentDto(
                    c.getId(),
                    c.getDetection().getId(),
                    c.getMerchant(),
                    c.getBankName(),
                    c.getAmount(),
                    c.getFrequency().name(),
                    c.nextDueDate());
        }
    }

    public record DetectionRunDto(
            int candidatesAnalysed,
            int newDetections,
            DetectionDto[] created,
            DetectionDto[] pending) {
    }
}
