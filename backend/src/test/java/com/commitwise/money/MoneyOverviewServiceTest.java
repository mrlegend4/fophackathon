package com.commitwise.money;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deterministic Money Overview aggregation tests with isolated temp-dir
 * fixtures: summary math, TRANSFER exclusion, monthly grouping/order,
 * category breakdown with percentages, archived-account inclusion, and
 * empty history. No production data is touched.
 */
class MoneyOverviewServiceTest {

    @TempDir
    Path tempDir;

    private AppUserFileStore users;
    private AppUser user;
    private AppUser stranger;
    private BankAccountFileStore accounts;
    private TransactionFileStore transactions;
    private MoneyOverviewService service;

    @BeforeEach
    void setUp() {
        users = new AppUserFileStore(tempDir.toString());
        user = users.save(new AppUser("owner@example.com", "Aisyah Rahman"));
        stranger = users.save(new AppUser("stranger@example.com", "Someone Else"));
        accounts = new BankAccountFileStore(tempDir.toString(), users);
        transactions = new TransactionFileStore(tempDir.toString(), accounts);
        service = new MoneyOverviewService(transactions);
    }

    private BankAccount account(Long userId, String bankName) {
        return accounts.save(new BankAccount(users.findById(userId), bankName,
                "**** 1111", "Savings Account", "Holder",
                new BigDecimal("1000"), true, null));
    }

    private void tx(BankAccount account, String merchant, String category,
                    String amount, Transaction.Type type, LocalDate date) {
        transactions.save(new Transaction(account, merchant, category,
                new BigDecimal(amount), type, date));
    }

    // --- Summary ---

    @Test
    void incomeOnlySummary() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Salary", "Income", "4000.00", Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalIncome()).isEqualByComparingTo("4000.00");
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("0");
        assertThat(o.summary().netCashFlow()).isEqualByComparingTo("4000.00");
        assertThat(o.summary().transactionCount()).isEqualTo(1);
    }

    @Test
    void expensesOnlySummary() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Grab", "Transport", "18.50", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalIncome()).isEqualByComparingTo("0");
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("18.50");
        assertThat(o.summary().netCashFlow()).isEqualByComparingTo("-18.50");
        assertThat(o.summary().transactionCount()).isEqualTo(1);
    }

    @Test
    void bothIncomeAndExpensesNetCashFlow() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Salary", "Income", "4000.00", Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));
        tx(acc, "Grab", "Transport", "18.50", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        tx(acc, "Netflix", "Subscriptions", "55.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 3));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalIncome()).isEqualByComparingTo("4000.00");
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("73.50");
        assertThat(o.summary().netCashFlow()).isEqualByComparingTo("3926.50");
        assertThat(o.summary().transactionCount()).isEqualTo(3);
    }

    @Test
    void emptyHistoryReturnsZerosAndEmptyArrays() {
        account(user.getId(), "Maybank");
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalIncome()).isEqualByComparingTo("0");
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("0");
        assertThat(o.summary().netCashFlow()).isEqualByComparingTo("0");
        assertThat(o.summary().transactionCount()).isEqualTo(0);
        assertThat(o.monthly()).isEmpty();
        assertThat(o.categories()).isEmpty();
    }

    // --- Transaction types ---

    @Test
    void transferExcludedFromEverything() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Bank Transfer", "Transfer", "250.00", Transaction.Type.TRANSFER, LocalDate.of(2026, 12, 1));
        tx(acc, "Salary", "Income", "1000.00", Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalIncome()).isEqualByComparingTo("1000.00");
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("0");
        assertThat(o.summary().netCashFlow()).isEqualByComparingTo("1000.00");
        // TRANSFER not counted in the transaction count either.
        assertThat(o.summary().transactionCount()).isEqualTo(1);
        // The month exists (income present) but carries no transfer value.
        assertThat(o.monthly()).hasSize(1);
        assertThat(o.monthly()[0].income()).isEqualByComparingTo("1000.00");
    }

    @Test
    void mixedTypesProduceCorrectResults() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Salary", "Income", "4000.00", Transaction.Type.INCOME, LocalDate.of(2026, 11, 1));
        tx(acc, "Transfer Out", "Transfer", "300.00", Transaction.Type.TRANSFER, LocalDate.of(2026, 11, 5));
        tx(acc, "Transfer In", "Transfer", "300.00", Transaction.Type.TRANSFER, LocalDate.of(2026, 12, 5));
        tx(acc, "Grab", "Transport", "20.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 6));
        tx(acc, "Foodpanda", "Food", "30.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 7));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalIncome()).isEqualByComparingTo("4000.00");
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("50.00");
        assertThat(o.summary().netCashFlow()).isEqualByComparingTo("3950.00");
        assertThat(o.summary().transactionCount()).isEqualTo(3);
        // November has income only; December has expenses only. Neither
        // contains transfer values.
        assertThat(o.monthly()).hasSize(2);
        assertThat(o.monthly()[0].month().toString()).isEqualTo("2026-11");
        assertThat(o.monthly()[0].income()).isEqualByComparingTo("4000.00");
        assertThat(o.monthly()[0].expenses()).isEqualByComparingTo("0");
        assertThat(o.monthly()[1].month().toString()).isEqualTo("2026-12");
        assertThat(o.monthly()[1].income()).isEqualByComparingTo("0");
        assertThat(o.monthly()[1].expenses()).isEqualByComparingTo("50.00");
    }

    // --- Monthly aggregation ---

    @Test
    void sameMonthTransactionsAggregate() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Salary 1", "Income", "2000.00", Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));
        tx(acc, "Salary 2", "Income", "2000.00", Transaction.Type.INCOME, LocalDate.of(2026, 12, 15));
        tx(acc, "Grab", "Transport", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 20));
        tx(acc, "Netflix", "Subscriptions", "55.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 28));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.monthly()).hasSize(1);
        assertThat(o.monthly()[0].income()).isEqualByComparingTo("4000.00");
        assertThat(o.monthly()[0].expenses()).isEqualByComparingTo("65.00");
        assertThat(o.monthly()[0].netCashFlow()).isEqualByComparingTo("3935.00");
    }

    @Test
    void monthsInChronologicalOrderOldestFirst() {
        BankAccount acc = account(user.getId(), "Maybank");
        // Insert newest-first (the store returns date-desc order anyway).
        tx(acc, "Dec Tx", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(acc, "Oct Tx", "Food", "20.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 10, 1));
        tx(acc, "Nov Tx", "Food", "30.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 11, 1));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.monthly()).hasSize(3);
        assertThat(o.monthly()[0].month().toString()).isEqualTo("2026-10");
        assertThat(o.monthly()[1].month().toString()).isEqualTo("2026-11");
        assertThat(o.monthly()[2].month().toString()).isEqualTo("2026-12");
    }

    @Test
    void noArtificialMonthsGenerated() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Only Tx", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 6, 15));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        // Exactly one month — the month with data. No 12-month fabrication.
        assertThat(o.monthly()).hasSize(1);
        assertThat(o.monthly()[0].month().toString()).isEqualTo("2026-06");
    }

    @Test
    void archivedAccountTransactionsRemainIncluded() {
        BankAccount active = account(user.getId(), "Maybank");
        BankAccount archived = account(user.getId(), "GXBank");
        tx(active, "Active Tx", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(archived, "Archived Tx", "Food", "90.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        // Archive: history must still count.
        accounts.save(archived.withArchived(true));
        // ...but the account list excludes it (sanity).
        assertThat(accounts.findByUserId(user.getId())).hasSize(1);

        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("100.00");
        assertThat(o.summary().transactionCount()).isEqualTo(2);
        assertThat(o.categories()).hasSize(1);
        assertThat(o.categories()[0].amount()).isEqualByComparingTo("100.00");
    }

    @Test
    void disconnectedAccountTransactionsRemainIncluded() {
        BankAccount active = account(user.getId(), "Maybank");
        BankAccount disconnected = account(user.getId(), "CIMB");
        tx(active, "Active Tx", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(disconnected, "Disconnected Tx", "Transport", "40.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        accounts.save(disconnected.withConnected(false));

        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("50.00");
    }

    // --- Spending breakdown ---

    @Test
    void sameCategoryExpensesAggregate() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Grab 1", "Transport", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(acc, "Grab 2", "Transport", "15.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        tx(acc, "Grab 3", "Transport", "25.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 3));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.categories()).hasSize(1);
        assertThat(o.categories()[0].category()).isEqualTo("Transport");
        assertThat(o.categories()[0].amount()).isEqualByComparingTo("50.00");
        assertThat(o.categories()[0].percentage()).isEqualByComparingTo("100.00");
    }

    @Test
    void categoriesSeparatedAndSortedDescending() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Food 1", "Food", "30.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(acc, "Transport 1", "Transport", "60.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        tx(acc, "Food 2", "Food", "30.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 3));
        tx(acc, "Shopping 1", "Shopping", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 4));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.categories()).hasSize(3);
        // Sorted by amount DESCENDING: 60, 60, 10. Food and Transport tie
        // at 60 (their relative order is unspecified for equal amounts);
        // Shopping is strictly last. Assert the amount sequence and the
        // set of categories, not the tie order.
        assertThat(o.categories()[0].amount()).isEqualByComparingTo("60.00");
        assertThat(o.categories()[1].amount()).isEqualByComparingTo("60.00");
        assertThat(o.categories()[2].category()).isEqualTo("Shopping");
        assertThat(o.categories()[2].amount()).isEqualByComparingTo("10.00");
        // Both 60-amount categories present, aggregated correctly.
        BigDecimal food = null;
        BigDecimal transport = null;
        for (int i = 0; i < o.categories().length; i++) {
            if (o.categories()[i].category().equals("Food")) {
                food = o.categories()[i].amount();
            }
            if (o.categories()[i].category().equals("Transport")) {
                transport = o.categories()[i].amount();
            }
        }
        assertThat(food).isEqualByComparingTo("60.00");
        assertThat(transport).isEqualByComparingTo("60.00");
    }

    @Test
    void percentagesSumToAbout100() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "A", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(acc, "B", "Transport", "30.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        tx(acc, "C", "Shopping", "60.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 3));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < o.categories().length; i++) {
            sum = sum.add(o.categories()[i].percentage());
        }
        // HALF_UP at 2dp per category; the total is within one cent.
        assertThat(sum).isCloseTo(new BigDecimal("100.00"),
                org.assertj.core.data.Offset.offset(new BigDecimal("0.01")));
    }

    @Test
    void zeroExpensesNoDivisionByZero() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Salary", "Income", "4000.00", Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.categories()).isEmpty();
    }

    @Test
    void percentageRoundingIsHalfUpScale2() {
        BankAccount acc = account(user.getId(), "Maybank");
        // 1/3 of expenses: 33.333...% -> 33.33.
        tx(acc, "A", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(acc, "B", "Transport", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 2));
        tx(acc, "C", "Shopping", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 3));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.categories()[0].percentage()).isEqualByComparingTo("33.33");
        assertThat(o.categories()[1].percentage()).isEqualByComparingTo("33.33");
        assertThat(o.categories()[2].percentage()).isEqualByComparingTo("33.33");
    }

    // --- Security ---

    @Test
    void strangerTransactionsNotAggregated() {
        BankAccount mine = account(user.getId(), "Maybank");
        BankAccount theirs = account(stranger.getId(), "CIMB");
        tx(mine, "Mine", "Food", "10.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(theirs, "Theirs", "Food", "999.00", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(theirs, "Their Salary", "Income", "5000.00", Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));

        MoneyOverviewService.Overview mineOverview = service.overview(user.getId());
        assertThat(mineOverview.summary().totalExpenses()).isEqualByComparingTo("10.00");
        assertThat(mineOverview.summary().totalIncome()).isEqualByComparingTo("0");
        assertThat(mineOverview.summary().transactionCount()).isEqualTo(1);

        MoneyOverviewService.Overview theirsOverview = service.overview(stranger.getId());
        assertThat(theirsOverview.summary().totalExpenses()).isEqualByComparingTo("999.00");
        assertThat(theirsOverview.summary().totalIncome()).isEqualByComparingTo("5000.00");
    }

    @Test
    void bigDecimalPrecisionPreserved() {
        BankAccount acc = account(user.getId(), "Maybank");
        tx(acc, "Precise", "Food", "1234.56", Transaction.Type.EXPENSE, LocalDate.of(2026, 12, 1));
        tx(acc, "Precise Income", "Income", "4000.01", Transaction.Type.INCOME, LocalDate.of(2026, 12, 1));
        MoneyOverviewService.Overview o = service.overview(user.getId());
        assertThat(o.summary().totalExpenses()).isEqualByComparingTo("1234.56");
        assertThat(o.summary().totalIncome()).isEqualByComparingTo("4000.01");
        assertThat(o.summary().netCashFlow()).isEqualByComparingTo("2765.45");
    }
}
