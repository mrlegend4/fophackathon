package com.commitwise.detection;

import com.commitwise.transaction.Transaction;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Deterministic Java pre-processing: groups transactions by merchant and
 * finds recurring-payment candidates so only a small, relevant subset is
 * sent to Gemini. Candidates need at least 3 occurrences with a roughly
 * consistent amount and a roughly regular interval. Grouping uses plain
 * arrays only — no Collections.
 */
@Service
public class TransactionAnalysisService {

    /** Minimum occurrences before a merchant is worth analysing. */
    static final int MIN_OCCURRENCES = 3;

    /** Allowed relative deviation of each amount from the median. */
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.10");

    /** Coefficient of variation threshold for interval regularity. */
    private static final double INTERVAL_CV_THRESHOLD = 0.5;

    /** A merchant group of transactions. */
    public static final class Candidate {
        private final String merchant;
        private final Transaction[] transactions;
        private final int transactionCount;

        public Candidate(String merchant, Transaction[] transactions, int transactionCount) {
            this.merchant = merchant;
            this.transactions = transactions;
            this.transactionCount = transactionCount;
        }

        public String merchant() {
            return merchant;
        }

        public Transaction[] transactions() {
            return transactions;
        }

        public int transactionCount() {
            return transactionCount;
        }

        public BigDecimal medianAmount() {
            BigDecimal[] amounts = new BigDecimal[transactionCount];
            for (int i = 0; i < transactionCount; i++) {
                amounts[i] = transactions[i].getAmount();
            }
            sortAsc(amounts);
            int mid = transactionCount / 2;
            if (transactionCount % 2 == 1) {
                return amounts[mid];
            }
            return amounts[mid - 1].add(amounts[mid])
                    .divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        }

        public long medianIntervalDays() {
            LocalDate[] dates = sortedDates();
            int gapCount = transactionCount - 1;
            if (gapCount <= 0) {
                return 0;
            }
            long[] gaps = new long[gapCount];
            for (int i = 0; i < gapCount; i++) {
                gaps[i] = ChronoUnit.DAYS.between(dates[i], dates[i + 1]);
            }
            sortAsc(gaps);
            return gaps[gapCount / 2];
        }

        public LocalDate latestDate() {
            LocalDate latest = null;
            for (int i = 0; i < transactionCount; i++) {
                LocalDate date = transactions[i].getTransactionDate();
                if (latest == null || date.isAfter(latest)) {
                    latest = date;
                }
            }
            return latest;
        }

        private LocalDate[] sortedDates() {
            LocalDate[] dates = new LocalDate[transactionCount];
            for (int i = 0; i < transactionCount; i++) {
                dates[i] = transactions[i].getTransactionDate();
            }
            for (int i = 1; i < transactionCount; i++) {
                LocalDate key = dates[i];
                int j = i - 1;
                while (j >= 0 && dates[j].isAfter(key)) {
                    dates[j + 1] = dates[j];
                    j--;
                }
                dates[j + 1] = key;
            }
            return dates;
        }

        static void sortAsc(BigDecimal[] array) {
            for (int i = 1; i < array.length; i++) {
                BigDecimal key = array[i];
                int j = i - 1;
                while (j >= 0 && array[j].compareTo(key) > 0) {
                    array[j + 1] = array[j];
                    j--;
                }
                array[j + 1] = key;
            }
        }

        static void sortAsc(long[] array) {
            for (int i = 1; i < array.length; i++) {
                long key = array[i];
                int j = i - 1;
                while (j >= 0 && array[j] > key) {
                    array[j + 1] = array[j];
                    j--;
                }
                array[j + 1] = key;
            }
        }
    }

    public Candidate[] findRecurringCandidates(Transaction[] transactions, int totalCount) {
        // Group by normalised merchant using plain arrays: merchants holds
        // the distinct keys, groups the per-merchant transactions.
        String[] merchants = new String[totalCount];
        Transaction[][] groups = new Transaction[totalCount][];
        int[] groupCounts = new int[totalCount];
        int merchantCount = 0;

        for (int i = 0; i < totalCount; i++) {
            Transaction tx = transactions[i];
            if (tx.getType() != Transaction.Type.EXPENSE
                    && tx.getType() != Transaction.Type.TRANSFER) {
                continue;
            }
            String key = normalise(tx.getMerchant());
            int groupIndex = indexOfMerchant(merchants, merchantCount, key);
            if (groupIndex < 0) {
                merchants[merchantCount] = key;
                groups[merchantCount] = new Transaction[totalCount];
                groupIndex = merchantCount;
                merchantCount++;
            }
            if (groupCounts[groupIndex] == groups[groupIndex].length) {
                Transaction[] grown = new Transaction[groups[groupIndex].length * 2];
                System.arraycopy(groups[groupIndex], 0, grown, 0, groups[groupIndex].length);
                groups[groupIndex] = grown;
            }
            groups[groupIndex][groupCounts[groupIndex]++] = tx;
        }

        Candidate[] candidates = new Candidate[merchantCount];
        int candidateCount = 0;
        for (int g = 0; g < merchantCount; g++) {
            Transaction[] group = new Transaction[groupCounts[g]];
            System.arraycopy(groups[g], 0, group, 0, groupCounts[g]);
            if (groupCounts[g] < MIN_OCCURRENCES) {
                continue;
            }
            if (!amountsConsistent(group) || !intervalsRegular(group)) {
                continue;
            }
            candidates[candidateCount++] = new Candidate(merchants[g], group, groupCounts[g]);
        }
        Candidate[] exact = new Candidate[candidateCount];
        System.arraycopy(candidates, 0, exact, 0, candidateCount);
        return exact;
    }

    private static int indexOfMerchant(String[] merchants, int merchantCount, String key) {
        for (int i = 0; i < merchantCount; i++) {
            if (merchants[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Rejects "commitments" where amounts vary wildly (dining, groceries).
     * Commitment amounts are normally identical instalments.
     */
    private boolean amountsConsistent(Transaction[] group) {
        BigDecimal[] amounts = new BigDecimal[group.length];
        for (int i = 0; i < group.length; i++) {
            amounts[i] = group[i].getAmount();
        }
        Candidate.sortAsc(amounts);
        int mid = amounts.length / 2;
        BigDecimal median = amounts.length % 2 == 1
                ? amounts[mid]
                : amounts[mid - 1].add(amounts[mid])
                        .divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        BigDecimal tolerance = median.multiply(AMOUNT_TOLERANCE);
        BigDecimal min = median.subtract(tolerance);
        BigDecimal max = median.add(tolerance);
        for (Transaction t : group) {
            if (t.getAmount().compareTo(min) < 0 || t.getAmount().compareTo(max) > 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Rejects groups whose gaps between payments are irregular. Recurring
     * obligations have roughly even spacing.
     */
    private boolean intervalsRegular(Transaction[] group) {
        LocalDate[] dates = new LocalDate[group.length];
        for (int i = 0; i < group.length; i++) {
            dates[i] = group[i].getTransactionDate();
        }
        for (int i = 1; i < dates.length; i++) {
            LocalDate key = dates[i];
            int j = i - 1;
            while (j >= 0 && dates[j].isAfter(key)) {
                dates[j + 1] = dates[j];
                j--;
            }
            dates[j + 1] = key;
        }
        int gapCount = dates.length - 1;
        if (gapCount <= 0) {
            return false;
        }
        double sum = 0;
        for (int i = 0; i < gapCount; i++) {
            sum += ChronoUnit.DAYS.between(dates[i], dates[i + 1]);
        }
        double mean = sum / gapCount;
        if (mean <= 0) {
            return false;
        }
        double sqSum = 0;
        for (int i = 0; i < gapCount; i++) {
            double gap = ChronoUnit.DAYS.between(dates[i], dates[i + 1]);
            sqSum += (gap - mean) * (gap - mean);
        }
        double cv = Math.sqrt(sqSum / gapCount) / mean;
        return cv <= INTERVAL_CV_THRESHOLD;
    }

    private String normalise(String merchant) {
        return merchant == null ? "" : merchant.trim().toLowerCase();
    }
}
