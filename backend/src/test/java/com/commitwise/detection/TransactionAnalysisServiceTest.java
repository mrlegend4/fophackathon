package com.commitwise.detection;

import com.commitwise.detection.TransactionAnalysisService.Candidate;
import com.commitwise.transaction.Transaction;
import com.commitwise.bank.BankAccount;
import com.commitwise.user.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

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
        Transaction[] transactions = {
                tx("Netflix", "55.00", base),
                tx("Netflix", "55.00", base.plusMonths(1)),
                tx("Netflix", "55.00", base.plusMonths(2)),
                tx("Netflix", "55.00", base.plusMonths(3))};

        Candidate[] candidates = service.findRecurringCandidates(transactions, transactions.length);

        assertThat(candidates).hasSize(1);
        assertThat(candidates[0].merchant()).isEqualTo("netflix");
        assertThat(candidates[0].medianAmount()).isEqualByComparingTo(new BigDecimal("55.00"));
        assertThat(candidates[0].medianIntervalDays()).isEqualTo(30);
    }

    @Test
    void excludesVaryingAmountsLikeDining() {
        Transaction[] transactions = {
                tx("Foodpanda", "32.00", LocalDate.of(2026, 11, 1)),
                tx("Foodpanda", "75.50", LocalDate.of(2026, 11, 5)),
                tx("Foodpanda", "18.00", LocalDate.of(2026, 11, 12)),
                tx("Foodpanda", "51.20", LocalDate.of(2026, 11, 20))};

        assertThat(service.findRecurringCandidates(transactions, transactions.length)).isEmpty();
    }

    @Test
    void excludesIrregularIntervals() {
        LocalDate base = LocalDate.of(2026, 9, 1);
        Transaction[] transactions = {
                tx("Some Shop", "50.00", base),
                tx("Some Shop", "50.00", base.plusDays(2)),
                tx("Some Shop", "50.00", base.plusDays(50)),
                tx("Some Shop", "50.00", base.plusDays(120))};

        assertThat(service.findRecurringCandidates(transactions, transactions.length)).isEmpty();
    }

    @Test
    void excludesIncomeAndBelowMinimumOccurrences() {
        // Only 2 occurrences: not enough.
        Transaction[] two = {
                tx("Netflix", "55.00", LocalDate.of(2026, 11, 1)),
                tx("Netflix", "55.00", LocalDate.of(2026, 12, 1))};
        assertThat(service.findRecurringCandidates(two, two.length)).isEmpty();

        // Income is never a commitment even with perfect regularity.
        Transaction[] salary = {
                new Transaction(account, "Salary", "Income", new BigDecimal("4000"),
                        Transaction.Type.INCOME, LocalDate.of(2026, 9, 28)),
                new Transaction(account, "Salary", "Income", new BigDecimal("4000"),
                        Transaction.Type.INCOME, LocalDate.of(2026, 10, 28)),
                new Transaction(account, "Salary", "Income", new BigDecimal("4000"),
                        Transaction.Type.INCOME, LocalDate.of(2026, 11, 28))};
        assertThat(service.findRecurringCandidates(salary, salary.length)).isEmpty();
    }

    @Test
    void toleratesSmallAmountVariationLikeUtilityBills() {
        LocalDate base = LocalDate.of(2026, 9, 3);
        Transaction[] transactions = {
                tx("TNB Electricity", "120.00", base),
                tx("TNB Electricity", "118.50", base.plusMonths(1)),
                tx("TNB Electricity", "122.00", base.plusMonths(2))};

        assertThat(service.findRecurringCandidates(transactions, transactions.length)).hasSize(1);
    }
}
