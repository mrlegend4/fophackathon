package com.commitwise.money;

import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Read-only Money Overview aggregation over the user's ACTUAL transaction
 * history (GET /api/transactions data). TRANSFER records are excluded
 * everywhere — an own-account move is neither income nor expense.
 * Detected salary, commitment detections, confirmed commitments and
 * account opening balances are NEVER counted: they are not transactions.
 *
 * <p>All aggregation uses plain arrays with separate counters and
 * insertion/bubble sorts — no Collections Framework, no streams. All
 * monetary arithmetic is BigDecimal; percentages are HALF_UP scale 2.</p>
 */
@Service
public class MoneyOverviewService {

    private final TransactionFileStore transactions;

    public MoneyOverviewService(TransactionFileStore transactions) {
        this.transactions = transactions;
    }

    // --- Aggregated result records (mapped to DTOs by the controller) ---

    public record Summary(
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal netCashFlow,
            int transactionCount) {
    }

    public record MonthlyCashFlow(
            YearMonth month,
            BigDecimal income,
            BigDecimal expenses,
            BigDecimal netCashFlow) {
    }

    public record CategorySpend(
            String category,
            BigDecimal amount,
            BigDecimal percentage) {
    }

    public record Overview(
            Summary summary,
            MonthlyCashFlow[] monthly,
            CategorySpend[] categories) {
    }

    // --- Aggregation ---

    public Overview overview(Long userId) {
        Transaction[] history = transactions.findByUserIdOrderByDateDesc(userId);

        BigDecimal totalIncome = BigDecimal.ZERO;
        BigDecimal totalExpenses = BigDecimal.ZERO;
        int eligibleCount = 0;

        // Monthly buckets: parallel arrays with counters, grown by
        // doubling. Months are collected as found, then sorted
        // chronologically at the end.
        int capacity = 8;
        YearMonth[] monthKeys = new YearMonth[capacity];
        BigDecimal[] monthIncome = new BigDecimal[capacity];
        BigDecimal[] monthExpenses = new BigDecimal[capacity];
        int monthCount = 0;

        // Category buckets: parallel arrays, same growth strategy.
        String[] categoryKeys = new String[capacity];
        BigDecimal[] categoryAmounts = new BigDecimal[capacity];
        int categoryCount = 0;

        for (int i = 0; i < history.length; i++) {
            Transaction tx = history[i];
            // TRANSFER is excluded from EVERYTHING in the overview.
            if (tx.getType() == Transaction.Type.TRANSFER) {
                continue;
            }
            eligibleCount++;
            BigDecimal amount = tx.getAmount();
            // Model invariant: amount is non-negative; the type alone
            // determines direction. No sign manipulation needed.
            LocalDate date = tx.getTransactionDate();
            YearMonth month = YearMonth.from(date);

            int monthIndex = indexOfMonth(monthKeys, monthCount, month);
            if (monthIndex < 0) {
                if (monthCount == monthKeys.length) {
                    capacity = monthKeys.length * 2;
                    monthKeys = growMonths(monthKeys, capacity);
                    monthIncome = growAmounts(monthIncome, capacity);
                    monthExpenses = growAmounts(monthExpenses, capacity);
                }
                monthIndex = monthCount;
                monthKeys[monthIndex] = month;
                monthIncome[monthIndex] = BigDecimal.ZERO;
                monthExpenses[monthIndex] = BigDecimal.ZERO;
                monthCount++;
            }

            if (tx.getType() == Transaction.Type.INCOME) {
                totalIncome = totalIncome.add(amount);
                monthIncome[monthIndex] = monthIncome[monthIndex].add(amount);
            } else {
                totalExpenses = totalExpenses.add(amount);
                monthExpenses[monthIndex] = monthExpenses[monthIndex].add(amount);

                String category = tx.getCategory();
                int categoryIndex = indexOfCategory(categoryKeys, categoryCount, category);
                if (categoryIndex < 0) {
                    if (categoryCount == categoryKeys.length) {
                        categoryKeys = growStrings(categoryKeys, capacity);
                        categoryAmounts = growAmounts(categoryAmounts, capacity);
                    }
                    categoryIndex = categoryCount;
                    categoryKeys[categoryIndex] = category;
                    categoryAmounts[categoryIndex] = BigDecimal.ZERO;
                    categoryCount++;
                }
                categoryAmounts[categoryIndex] = categoryAmounts[categoryIndex].add(amount);
            }
        }

        BigDecimal net = totalIncome.subtract(totalExpenses);

        // Chronological months, oldest first (simple selection sort over
        // the parallel arrays — the month count is small).
        for (int i = 0; i < monthCount - 1; i++) {
            int min = i;
            for (int j = i + 1; j < monthCount; j++) {
                if (monthKeys[j].isBefore(monthKeys[min])) {
                    min = j;
                }
            }
            if (min != i) {
                YearMonth tm = monthKeys[i];
                monthKeys[i] = monthKeys[min];
                monthKeys[min] = tm;
                BigDecimal ti = monthIncome[i];
                monthIncome[i] = monthIncome[min];
                monthIncome[min] = ti;
                BigDecimal te = monthExpenses[i];
                monthExpenses[i] = monthExpenses[min];
                monthExpenses[min] = te;
            }
        }

        MonthlyCashFlow[] monthly = new MonthlyCashFlow[monthCount];
        for (int i = 0; i < monthCount; i++) {
            monthly[i] = new MonthlyCashFlow(
                    monthKeys[i], monthIncome[i], monthExpenses[i],
                    monthIncome[i].subtract(monthExpenses[i]));
        }

        // Categories sorted by amount DESCENDING (selection sort over the
        // parallel arrays).
        for (int i = 0; i < categoryCount - 1; i++) {
            int max = i;
            for (int j = i + 1; j < categoryCount; j++) {
                if (categoryAmounts[j].compareTo(categoryAmounts[max]) > 0) {
                    max = j;
                }
            }
            if (max != i) {
                String tc = categoryKeys[i];
                categoryKeys[i] = categoryKeys[max];
                categoryKeys[max] = tc;
                BigDecimal ta = categoryAmounts[i];
                categoryAmounts[i] = categoryAmounts[max];
                categoryAmounts[max] = ta;
            }
        }

        // Percentages: category / totalExpenses * 100, HALF_UP scale 2.
        // Zero total expenses -> zero percentages (no division).
        CategorySpend[] categories = new CategorySpend[categoryCount];
        for (int i = 0; i < categoryCount; i++) {
            BigDecimal percentage = BigDecimal.ZERO;
            if (totalExpenses.signum() > 0) {
                percentage = categoryAmounts[i]
                        .multiply(new BigDecimal("100"))
                        .divide(totalExpenses, 2, RoundingMode.HALF_UP);
            }
            categories[i] = new CategorySpend(categoryKeys[i], categoryAmounts[i], percentage);
        }

        return new Overview(
                new Summary(totalIncome, totalExpenses, net, eligibleCount),
                monthly, categories);
    }

    // --- Parallel-array helpers (plain arrays + counters) ---

    private static int indexOfMonth(YearMonth[] keys, int count, YearMonth key) {
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOfCategory(String[] keys, int count, String key) {
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    private static YearMonth[] growMonths(YearMonth[] original, int capacity) {
        YearMonth[] grown = new YearMonth[capacity];
        System.arraycopy(original, 0, grown, 0, original.length);
        return grown;
    }

    private static String[] growStrings(String[] original, int capacity) {
        String[] grown = new String[capacity];
        System.arraycopy(original, 0, grown, 0, original.length);
        return grown;
    }

    private static BigDecimal[] growAmounts(BigDecimal[] original, int capacity) {
        BigDecimal[] grown = new BigDecimal[capacity];
        System.arraycopy(original, 0, grown, 0, original.length);
        return grown;
    }
}
