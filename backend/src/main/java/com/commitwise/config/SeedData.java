package com.commitwise.config;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountRepository;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionRepository;
import com.commitwise.user.AppUser;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Seeds the demo user (id 1) with bank accounts and a transaction history
 * that contains realistic recurring commitments (Netflix, TNB, SPayLater,
 * loan) alongside discretionary spending (Foodpanda, Grab) so detection has
 * genuine evidence to work with.
 */
@Configuration
public class SeedData {

    @Bean
    CommandLineRunner seed(
            com.commitwise.user.AppUserRepository userRepository,
            BankAccountRepository bankAccountRepository,
            TransactionRepository transactionRepository) {
        return args -> {
            if (userRepository.count() > 0) {
                return;
            }
            AppUser demo = userRepository.save(new AppUser("aisyah@example.com", "Aisyah Rahman"));
            BankAccount maybank = bankAccountRepository.save(
                    new BankAccount(demo, "Maybank", "**** 1542", "Savings Account"));
            BankAccount cimb = bankAccountRepository.save(
                    new BankAccount(demo, "CIMB", "**** 8830", "Current Account"));
            BankAccount gxbank = bankAccountRepository.save(
                    new BankAccount(demo, "GXBank", "**** 7201", "Main Account"));

            LocalDate today = LocalDate.now();
            List<Transaction> transactions = List.of(
                    // Recurring: Netflix via GXBank
                    tx(gxbank, "Netflix", "Subscriptions", "55.00", Transaction.Type.EXPENSE, today.minusDays(1)),
                    tx(gxbank, "Netflix", "Subscriptions", "55.00", Transaction.Type.EXPENSE, today.minusMonths(1).minusDays(1)),
                    tx(gxbank, "Netflix", "Subscriptions", "55.00", Transaction.Type.EXPENSE, today.minusMonths(2).minusDays(1)),
                    tx(gxbank, "Netflix", "Subscriptions", "55.00", Transaction.Type.EXPENSE, today.minusMonths(3).minusDays(1)),
                    // Recurring: TNB via Maybank
                    tx(maybank, "TNB Electricity", "Utilities", "120.00", Transaction.Type.EXPENSE, today.minusDays(3)),
                    tx(maybank, "TNB Electricity", "Utilities", "118.50", Transaction.Type.EXPENSE, today.minusMonths(1).minusDays(3)),
                    tx(maybank, "TNB Electricity", "Utilities", "122.00", Transaction.Type.EXPENSE, today.minusMonths(2).minusDays(3)),
                    // Recurring: SPayLater via Maybank
                    tx(maybank, "SPayLater", "BNPL", "450.00", Transaction.Type.EXPENSE, today.minusDays(5)),
                    tx(maybank, "SPayLater", "BNPL", "450.00", Transaction.Type.EXPENSE, today.minusMonths(1).minusDays(5)),
                    tx(maybank, "SPayLater", "BNPL", "450.00", Transaction.Type.EXPENSE, today.minusMonths(2).minusDays(5)),
                    // Recurring: Car loan via Maybank
                    tx(maybank, "Car Loan Repayment", "Loans", "800.00", Transaction.Type.EXPENSE, today.minusDays(8)),
                    tx(maybank, "Car Loan Repayment", "Loans", "800.00", Transaction.Type.EXPENSE, today.minusMonths(1).minusDays(8)),
                    tx(maybank, "Car Loan Repayment", "Loans", "800.00", Transaction.Type.EXPENSE, today.minusMonths(2).minusDays(8)),
                    // Discretionary: should NOT be detected
                    tx(cimb, "Foodpanda", "Food & Dining", "32.00", Transaction.Type.EXPENSE, today.minusDays(1)),
                    tx(cimb, "Foodpanda", "Food & Dining", "45.50", Transaction.Type.EXPENSE, today.minusDays(4)),
                    tx(cimb, "Foodpanda", "Food & Dining", "28.00", Transaction.Type.EXPENSE, today.minusDays(9)),
                    tx(cimb, "Foodpanda", "Food & Dining", "51.20", Transaction.Type.EXPENSE, today.minusDays(14)),
                    tx(maybank, "Grab", "Transport", "18.50", Transaction.Type.EXPENSE, today.minusDays(2)),
                    tx(maybank, "Grab", "Transport", "24.00", Transaction.Type.EXPENSE, today.minusDays(7)),
                    tx(maybank, "Grab", "Transport", "15.00", Transaction.Type.EXPENSE, today.minusDays(12)),
                    // Salary (income, never a commitment)
                    tx(maybank, "Salary Credit", "Income", "4000.00", Transaction.Type.INCOME, today.minusDays(1)),
                    tx(maybank, "Salary Credit", "Income", "4000.00", Transaction.Type.INCOME, today.minusMonths(1).minusDays(1)),
                    tx(maybank, "Salary Credit", "Income", "4000.00", Transaction.Type.INCOME, today.minusMonths(2).minusDays(1)));
            transactionRepository.saveAll(transactions);
        };
    }

    private Transaction tx(BankAccount account, String merchant, String category,
                           String amount, Transaction.Type type, LocalDate date) {
        return new Transaction(account, merchant, category, new BigDecimal(amount), type, date);
    }
}
