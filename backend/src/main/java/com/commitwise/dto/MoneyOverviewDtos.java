package com.commitwise.dto;

import com.commitwise.money.MoneyOverviewService;

import java.math.BigDecimal;

/**
 * API response shape for the Money Overview aggregation. Every figure is
 * derived from ACTUAL transactions (TRANSFER excluded); nothing from
 * salary/commitment detection or account balances is included, and no
 * account numbers (full or masked) are exposed — the overview is account
 * agnostic by design.
 */
public final class MoneyOverviewDtos {

    private MoneyOverviewDtos() {
    }

    public record SummaryDto(
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal netCashFlow,
            int transactionCount) {

        public static SummaryDto from(MoneyOverviewService.Summary s) {
            return new SummaryDto(s.totalIncome(), s.totalExpenses(),
                    s.netCashFlow(), s.transactionCount());
        }
    }

    /** One month of actual income/expense activity. `month` is "YYYY-MM". */
    public record MonthlyCashFlowDto(
            String month,
            BigDecimal income,
            BigDecimal expenses,
            BigDecimal netCashFlow) {

        public static MonthlyCashFlowDto from(MoneyOverviewService.MonthlyCashFlow m) {
            return new MonthlyCashFlowDto(m.month().toString(), m.income(),
                    m.expenses(), m.netCashFlow());
        }
    }

    /** One expense category: amount and its share of total expenses. */
    public record CategorySpendDto(
            String category,
            BigDecimal amount,
            BigDecimal percentage) {

        public static CategorySpendDto from(MoneyOverviewService.CategorySpend c) {
            return new CategorySpendDto(c.category(), c.amount(), c.percentage());
        }
    }

    public record MoneyOverviewDto(
            SummaryDto summary,
            MonthlyCashFlowDto[] monthly,
            CategorySpendDto[] categories) {

        public static MoneyOverviewDto from(MoneyOverviewService.Overview o) {
            MonthlyCashFlowDto[] monthly = new MonthlyCashFlowDto[o.monthly().length];
            for (int i = 0; i < monthly.length; i++) {
                monthly[i] = MonthlyCashFlowDto.from(o.monthly()[i]);
            }
            CategorySpendDto[] categories = new CategorySpendDto[o.categories().length];
            for (int i = 0; i < categories.length; i++) {
                categories[i] = CategorySpendDto.from(o.categories()[i]);
            }
            return new MoneyOverviewDto(SummaryDto.from(o.summary()), monthly, categories);
        }
    }
}
