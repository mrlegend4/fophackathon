package com.commitwise.dto;

import com.commitwise.salary.SalaryDetection;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * API response shapes for salary detection. Array fields serialise exactly
 * like the Lists they replaced elsewhere, keeping the response contracts
 * consistent with the commitment detection DTOs.
 */
public final class SalaryDtos {

    private SalaryDtos() {
    }

    public record SalaryDetectionDto(
            Long id,
            String employer,
            BigDecimal amount,
            String payFrequency,
            LocalDate lastReceivedDate,
            LocalDate nextPayday,
            String bankName,
            Integer confidence,
            long[] supportingTransactionIds,
            String explanation,
            String irregularities,
            String incomeType,
            String status) {

        public static SalaryDetectionDto from(SalaryDetection d) {
            return new SalaryDetectionDto(
                    d.getId(),
                    d.getEmployer(),
                    d.getAmount(),
                    d.getPayFrequency().name(),
                    d.getLastReceivedDate(),
                    d.getNextPayday(),
                    d.getBankAccount().getBankName(),
                    d.getConfidence(),
                    d.getSupportingTransactionIds(),
                    d.getExplanation(),
                    d.getIrregularities(),
                    d.getIncomeType().name(),
                    d.getStatus().name());
        }
    }

    public record SalaryRunDto(
            int candidatesAnalysed,
            int newDetections,
            SalaryDetectionDto[] created,
            SalaryDetectionDto[] pending) {
    }
}
