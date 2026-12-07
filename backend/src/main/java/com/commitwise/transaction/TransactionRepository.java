package com.commitwise.transaction;

import com.commitwise.bank.BankAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {
    List<Transaction> findByBankAccountInOrderByTransactionDateDesc(List<BankAccount> accounts);
}
