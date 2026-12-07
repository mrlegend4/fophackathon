package com.commitwise.detection;

import com.commitwise.transaction.Transaction;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Deterministic Java pre-processing: groups transactions by merchant and
 * finds recurring-payment candidates so only a small, relevant subset is
 * sent to Gemini. Candidates need at least 3 occurrences with a roughly
 * consistent amount and a roughly regular interval.
 */
@Service
public class TransactionAnalysisService {

    /** Minimum occurrences before a merchant is worth analysing. */
    static final int MIN_OCCURRENCES = 3;

    /** Allowed relative deviation of each amount from the median. */
    private static final BigDecimal AMOUNT_TOLERANCE = new BigDecimal("0.10");

    /** Coefficient of variation threshold for interval regularity. */
    private static final double INTERVAL_CV_THRESHOLD = 0.5;

    public record Candidate(String merchant, List<Transaction> transactions) {
        public BigDecimal medianAmount() {
            List<BigDecimal> sorted = transactions.stream()
                    .map(Transaction::getAmount)
                    .sorted()
                    .toList();
            int mid = sorted.size() / 2;
            if (sorted.size() % 2 == 1) {
                return sorted.get(mid);
            }
            return sorted.get(mid - 1).add(sorted.get(mid))
                    .divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        }

        public long medianIntervalDays() {
            List<LocalDate> dates = transactions.stream()
                    .map(Transaction::getTransactionDate)
                    .sorted()
                    .toList();
            List<Long> gaps = new ArrayList<>();
            for (int i = 1; i < dates.size(); i++) {
                gaps.add(ChronoUnit.DAYS.between(dates.get(i - 1), dates.get(i)));
            }
            if (gaps.isEmpty()) {
                return 0;
            }
            List<Long> sorted = gaps.stream().sorted().toList();
            return sorted.get(sorted.size() / 2);
        }

        public LocalDate latestDate() {
            return transactions.stream()
                    .map(Transaction::getTransactionDate)
                    .max(Comparator.naturalOrder())
                    .orElseThrow();
        }
    }

    public List<Candidate> findRecurringCandidates(List<Transaction> transactions) {
        // Only expenses and transfers can be commitments; income never is.
        Map<String, List<Transaction>> byMerchant = transactions.stream()
                .filter(t -> t.getType() == Transaction.Type.EXPENSE || t.getType() == Transaction.Type.TRANSFER)
                .collect(Collectors.groupingBy(
                        t -> normalise(t.getMerchant()),
                        Collectors.toList()));

        List<Candidate> candidates = new ArrayList<>();
        for (Map.Entry<String, List<Transaction>> entry : byMerchant.entrySet()) {
            List<Transaction> group = entry.getValue();
            if (group.size() < MIN_OCCURRENCES) {
                continue;
            }
            if (!amountsConsistent(group) || !intervalsRegular(group)) {
                continue;
            }
            candidates.add(new Candidate(entry.getKey(), group));
        }
        return candidates;
    }

    /**
     * Rejects "commitments" where amounts vary wildly (dining, groceries).
     * Commitment amounts are normally identical instalments.
     */
    private boolean amountsConsistent(List<Transaction> group) {
        List<BigDecimal> sorted = group.stream()
                .map(Transaction::getAmount)
                .sorted()
                .toList();
        int mid = sorted.size() / 2;
        BigDecimal median = sorted.size() % 2 == 1
                ? sorted.get(mid)
                : sorted.get(mid - 1).add(sorted.get(mid))
                        .divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        BigDecimal tolerance = median.multiply(AMOUNT_TOLERANCE);
        BigDecimal min = median.subtract(tolerance);
        BigDecimal max = median.add(tolerance);
        return group.stream()
                .allMatch(t -> t.getAmount().compareTo(min) >= 0 && t.getAmount().compareTo(max) <= 0);
    }

    /**
     * Rejects groups whose gaps between payments are irregular. Recurring
     * obligations have roughly even spacing.
     */
    private boolean intervalsRegular(List<Transaction> group) {
        List<LocalDate> dates = group.stream()
                .map(Transaction::getTransactionDate)
                .sorted()
                .toList();
        List<Long> gaps = new ArrayList<>();
        for (int i = 1; i < dates.size(); i++) {
            gaps.add(ChronoUnit.DAYS.between(dates.get(i - 1), dates.get(i)));
        }
        if (gaps.isEmpty()) {
            return false;
        }
        double mean = gaps.stream().mapToLong(Long::longValue).average().orElse(0);
        if (mean <= 0) {
            return false;
        }
        double variance = gaps.stream()
                .mapToDouble(g -> (g - mean) * (g - mean))
                .average()
                .orElse(0);
        double cv = Math.sqrt(variance) / mean;
        return cv <= INTERVAL_CV_THRESHOLD;
    }

    private String normalise(String merchant) {
        return merchant == null ? "" : merchant.trim().toLowerCase();
    }
}
