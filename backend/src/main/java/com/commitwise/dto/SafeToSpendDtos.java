package com.commitwise.dto;

import com.commitwise.safetospend.SafeToSpendService.DssResult;
import com.commitwise.safetospend.SafeToSpendService.EarliestSafeDateResult;
import com.commitwise.safetospend.SafeToSpendService.PurchaseCheckResult;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * API response/request shapes for the Safe to Spend endpoints. Field names
 * follow the approved Stage 3e contracts; the records map 1:1 from the
 * service-layer results with no calculation logic — the controller owns
 * only auth and DTO mapping.
 */
public final class SafeToSpendDtos {

    private SafeToSpendDtos() {
    }

    public record DssDto(
            LocalDate asOf,
            BigDecimal startingBalance,
            BigDecimal upcomingCommitments,
            BigDecimal minimumSafetyBuffer,
            long daysUntilNextPayday,
            LocalDate nextPayday,
            BigDecimal expectedIncomeOnNextPayday,
            BigDecimal dailySafeToSpend,
            boolean overCommitted,
            int connectedAccountCount,
            int eligibleSalaryCount) {

        public static DssDto from(DssResult result) {
            return new DssDto(
                    result.asOf(),
                    result.balanceB(),
                    result.commitmentsC(),
                    result.bufferS(),
                    result.daysToPaydayD(),
                    result.nextPayday(),
                    result.expectedIncomeOnNextPayday(),
                    result.dailySafeToSpend(),
                    result.overCommitted(),
                    result.connectedAccounts(),
                    result.eligibleSalaries());
        }
    }

    public record PurchaseCheckRequest(
            BigDecimal amount,
            LocalDate purchaseDate) {
    }

    public record PurchaseCheckDto(
            LocalDate asOf,
            BigDecimal amount,
            LocalDate purchaseDate,
            BigDecimal projectedBalanceBefore,
            BigDecimal projectedBalanceAfter,
            BigDecimal safetyMargin,
            boolean safe) {

        public static PurchaseCheckDto from(PurchaseCheckResult result) {
            return new PurchaseCheckDto(
                    result.asOf(),
                    result.amount(),
                    result.purchaseDate(),
                    result.projectedBalanceBefore(),
                    result.projectedBalanceAfter(),
                    result.safetyMargin(),
                    result.safe());
        }
    }

    public record EarliestSafeDateRequest(
            BigDecimal amount) {
    }

    public record EarliestSafeDateDto(
            LocalDate asOf,
            BigDecimal amount,
            boolean found,
            LocalDate earliestSafeDate,
            BigDecimal safetyMarginOnDate,
            int horizonDays) {

        public static EarliestSafeDateDto from(EarliestSafeDateResult result) {
            return new EarliestSafeDateDto(
                    result.asOf(),
                    result.amount(),
                    result.found(),
                    result.earliestSafeDate(),
                    result.safetyMarginOnDate(),
                    result.horizonDays());
        }
    }
}
