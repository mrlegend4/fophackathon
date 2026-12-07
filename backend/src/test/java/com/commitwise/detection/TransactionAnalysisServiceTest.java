package com.commitwise.detection;

import com.commitwise.bank.BankAccount;
import com.commitwise.transaction.Transaction;
import com.commitwise.user.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TransactionAnalysisServiceTest {

    private final TransactionAnalysisService service = new TransactionAnalysisService();
    private BankAccount account;

    @BeforeEach
    void setUp() {
        account = new BankAccount(new AppUser("t@example.com", "T"), "Maybank", "**** 1", "Savings");
    }

    private Transaction tx(String merchant, String amount, LocalDate date) {
        return new Transaction(account, merchant, "Cat", new BigDecimal(amount),
                Transaction.Type.EXPENSE, date);
    }

    @Test
    void identifiesConsistentMonthlyPayments() {
        LocalDate base = LocalDate.of(2026, 9, 1);
        List<Transaction> transactions = List.of(
                tx("Netflix", "55.00", base),
                tx("Netflix", "55.00", base.plusMonths(1)),
                tx("Netflix", "55.00", base.plusMonths(2)),
                tx("Netflix", "55.00", base.plusMonths(3)));

        List<TransactionAnalysisService.Candidate> candidates =
                service.findRecurringCandidates(transactions);

        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).merchant()).isEqualTo("netflix");
        assertThat(candidates.get(0).medianAmount()).isEqualByComparingTo(new BigDecimal("55.00"));
        assertThat(candidates.get(0).medianIntervalDays()).isEqualTo(30);
    }

    @Test
    void excludesVaryingAmountsLikeDining() {
        List<Transaction> transactions = List.of(
                tx("Foodpanda", "32.00", LocalDate.of(2026, 11, 1)),
                tx("Foodpanda", "75.50", LocalDate.of(2026, 11, 5)),
                tx("Foodpanda", "18.00", LocalDate.of(2026, 11, 12)),
                tx("Foodpanda", "51.20", LocalDate.of(2026, 11, 20)));

        assertThat(service.findRecurringCandidates(transactions)).isEmpty();
    }

    @Test
    void excludesIrregularIntervals() {
        LocalDate base = LocalDate.of(2026, 9, 1);
        List<Transaction> transactions = List.of(
                tx("Some Shop", "50.00", base),
                tx("Some Shop", "50.00", base.plusDays(2)),
                tx("Some Shop", "50.00", base.plusDays(50)),
                tx("Some Shop", "50.00", base.plusDays(120)));

        assertThat(service.findRecurringCandidates(transactions)).isEmpty();
    }

    @Test
    void excludesIncomeAndBelowMinimumOccurrences() {
        List<Transaction> transactions = new ArrayList<>(List.of(
                tx("Netflix", "55.00", LocalDate.of(2026, 11, 1)),
                tx("Netflix", "55.00", LocalDate.of(2026, 12, 1))));
        // Only 2 occurrences: not enough.
        assertThat(service.findRecurringCandidates(transactions)).isEmpty();

        // Income is never a commitment even with perfect regularity.
        List<Transaction> salary = List.of(
                new Transaction(account, "Salary", "Income", new BigDecimal("4000"),
                        Transaction.Type.INCOME, LocalDate.of(2026, 9, 28)),
                new Transaction(account, "Salary", "Income", new BigDecimal("4000"),
                        Transaction.Type.INCOME, LocalDate.of(2026, 10, 28)),
                new Transaction(account, "Salary", "Income", new BigDecimal("4000"),
                        Transaction.Type.INCOME, LocalDate.of(2026, 11, 28)));
        assertThat(service.findRecurringCandidates(salary)).isEmpty();
    }

    @Test
    void toleratesSmallAmountVariationLikeUtilityBills() {
        LocalDate base = LocalDate.of(2026, 9, 3);
        List<Transaction> transactions = List.of(
                tx("TNB Electricity", "120.00", base),
                tx("TNB Electricity", "118.50", base.plusMonths(1)),
                tx("TNB Electricity", "122.00", base.plusMonths(2)));

        assertThat(service.findRecurringCandidates(transactions)).hasSize(1);
    }
}
