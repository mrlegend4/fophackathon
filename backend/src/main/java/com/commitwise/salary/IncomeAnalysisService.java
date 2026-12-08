package com.commitwise.salary;

import com.commitwise.bank.BankAccount;
import com.commitwise.transaction.Transaction;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Deterministic Java pre-processing for salary detection: groups INCOME
 * transactions by sender across all connected accounts, excludes transfers
 * between the user's own accounts (same-merchant income in two accounts is
 * an internal move, not salary), and finds recurring-income candidates so
 * only a small, relevant subset is sent to Gemini. Plain arrays only.
 */
@Service
public class IncomeAnalysisService {

    /** Minimum occurrences before a sender is worth analysing. */
    static final int MIN_OCCURRENCES = 3;

    /** A sender appearing as income in multiple accounts is an own-account
     * transfer, not salary evidence. */
    private static final int OWN_TRANSFER_MARKER = -1;

    /** A recurring income candidate from one bank account. */
    public static final class IncomeCandidate {
        private final String sender;
        private final BankAccount account;
        private final Transaction[] transactions;
        private final int transactionCount;

        public IncomeCandidate(String sender, BankAccount account,
                               Transaction[] transactions, int transactionCount) {
            this.sender = sender;
            this.account = account;
            this.transactions = transactions;
            this.transactionCount = transactionCount;
        }

        public String sender() {
            return sender;
        }

        public BankAccount account() {
            return account;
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

        private static void sortAsc(BigDecimal[] array) {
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
    }

    /**
     * Finds recurring salary candidates from the user's transactions across
     * all connected accounts. Exclusions applied before Gemini sees
     * anything:
     * <ul>
     *   <li>only INCOME transactions are considered (refunds of expenses
     *       arrive as expense-side reversals or non-income types; one-time
     *       transfers are filtered by occurrence count);</li>
     *   <li>a sender whose income appears in two or more of the user's own
     *       accounts is an internal transfer between accounts, not salary
     *       (e.g. moving money Maybank → GXBank);</li>
     *   <li>fewer than {@link #MIN_OCCURRENCES} occurrences is a one-time
     *       or irregular credit, not a salary pattern;</li>
     *   <li>amounts must be consistent (bonuses vary wildly).</li>
     * </ul>
     */
    public IncomeCandidate[] findSalaryCandidates(Transaction[] transactions, int totalCount) {
        // First pass: collect every income transaction.
        Transaction[] income = new Transaction[totalCount];
        int incomeCount = 0;
        for (int i = 0; i < totalCount; i++) {
            if (transactions[i].getType() == Transaction.Type.INCOME) {
                income[incomeCount++] = transactions[i];
            }
        }
        if (incomeCount == 0) {
            return new IncomeCandidate[0];
        }

        // Group by normalised sender across accounts, tracking which
        // accounts each sender appears in to detect own-account moves.
        String[] senders = new String[incomeCount];
        Transaction[][] groups = new Transaction[incomeCount][];
        int[] groupCounts = new int[incomeCount];
        int[] groupAccounts = new int[incomeCount];
        int senderCount = 0;

        for (int i = 0; i < incomeCount; i++) {
            Transaction tx = income[i];
            String key = normalise(tx.getMerchant());
            int idx = indexOfSender(senders, senderCount, key);
            if (idx < 0) {
                senders[senderCount] = key;
                groups[senderCount] = new Transaction[incomeCount];
                groupAccounts[senderCount] = tx.getBankAccount().getId().intValue();
                idx = senderCount;
                senderCount++;
            }
            if (groupCounts[idx] == groups[idx].length) {
                Transaction[] grown = new Transaction[groups[idx].length * 2];
                System.arraycopy(groups[idx], 0, grown, 0, groups[idx].length);
                groups[idx] = grown;
            }
            groups[idx][groupCounts[idx]++] = tx;
            // Mark senders whose income lands in more than one of the
            // user's own accounts: an internal transfer pattern.
            if (groupAccounts[idx] != OWN_TRANSFER_MARKER
                    && groupAccounts[idx] != tx.getBankAccount().getId().intValue()) {
                groupAccounts[idx] = OWN_TRANSFER_MARKER;
            }
        }

        IncomeCandidate[] candidates = new IncomeCandidate[senderCount];
        int candidateCount = 0;
        for (int g = 0; g < senderCount; g++) {
            if (groupAccounts[g] == OWN_TRANSFER_MARKER) {
                continue; // sender credits multiple own accounts: internal move
            }
            if (groupCounts[g] < MIN_OCCURRENCES) {
                continue; // one-time or irregular credit
            }
            Transaction[] group = new Transaction[groupCounts[g]];
            System.arraycopy(groups[g], 0, group, 0, groupCounts[g]);
            if (!amountsConsistent(group)) {
                continue; // bonuses and irregular incentives vary wildly
            }
            candidates[candidateCount++] = new IncomeCandidate(
                    senders[g], group[0].getBankAccount(), group, groupCounts[g]);
        }
        IncomeCandidate[] exact = new IncomeCandidate[candidateCount];
        System.arraycopy(candidates, 0, exact, 0, candidateCount);
        return exact;
    }

    private static int indexOfSender(String[] senders, int senderCount, String key) {
        for (int i = 0; i < senderCount; i++) {
            if (senders[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Salary amounts are normally identical or near-identical each period;
     * bonus-like variance disqualifies a candidate.
     */
    private boolean amountsConsistent(Transaction[] group) {
        IncomeCandidate candidate = new IncomeCandidate("", group[0].getBankAccount(),
                group, group.length);
        BigDecimal median = candidate.medianAmount();
        BigDecimal tolerance = median.multiply(new BigDecimal("0.10"));
        BigDecimal min = median.subtract(tolerance);
        BigDecimal max = median.add(tolerance);
        for (Transaction t : group) {
            if (t.getAmount().compareTo(min) < 0 || t.getAmount().compareTo(max) > 0) {
                return false;
            }
        }
        return true;
    }

    private String normalise(String merchant) {
        // Same deterministic normalization as the identity checks so
        // "Acme  Corp" and "Acme Corp" group into one candidate.
        return SalaryDetection.normalizeEmployer(merchant);
    }
}
