package com.commitwise.dto;

import com.commitwise.commitment.Commitment;
import com.commitwise.detection.CommitmentDetection;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
            List<Long> supportingTransactionIds,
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
                    c.getNextDueDate());
        }
    }

    public record DetectionRunDto(
            int candidatesAnalysed,
            int newDetections,
            List<DetectionDto> created,
            List<DetectionDto> pending) {
    }
}
