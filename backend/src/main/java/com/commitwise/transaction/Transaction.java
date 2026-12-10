package com.commitwise.transaction;

import com.commitwise.bank.BankAccount;
import com.commitwise.exception.InvalidTransactionException;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A bank transaction. Storage is a plain array in
 * TransactionFileStore; identity is assigned by the store.
 */
public class Transaction {

    public enum Type {
        INCOME, EXPENSE, TRANSFER
    }

    private Long id;
    private final BankAccount bankAccount;
    private final String merchant;
    private final String category;
    private final BigDecimal amount;
    private final Type type;
    private final LocalDate transactionDate;
    /**
     * Shared reference pairing the two legs of one TRANSFER operation
     * (same value on the outgoing and incoming records). Null for every
     * non-transfer record — pairing is never overloaded onto merchant or
     * category. Persisted as an optional 8th field; records without it
     * keep the original 7-field format.
     */
    private final String transferRef;

    public Transaction(BankAccount bankAccount, String merchant, String category,
                       BigDecimal amount, Type type, LocalDate transactionDate) {
        this(bankAccount, merchant, category, amount, type, transactionDate, null);
    }

    public Transaction(BankAccount bankAccount, String merchant, String category,
                       BigDecimal amount, Type type, LocalDate transactionDate,
                       String transferRef) {
        if (bankAccount == null) {
            throw new InvalidTransactionException("bankAccount must not be null");
        }
        if (merchant == null || merchant.isBlank()) {
            throw new InvalidTransactionException("merchant must not be blank");
        }
        if (amount == null || amount.signum() < 0) {
            throw new InvalidTransactionException("amount must be zero or positive");
        }
        if (type == null) {
            throw new InvalidTransactionException("type must not be null");
        }
        if (transactionDate == null) {
            throw new InvalidTransactionException("transactionDate must not be null");
        }
        if (type != Type.TRANSFER && transferRef != null) {
            throw new InvalidTransactionException(
                    "transferRef is only valid on TRANSFER records");
        }
        this.bankAccount = bankAccount;
        this.merchant = merchant;
        this.category = category == null ? "" : category;
        this.amount = amount;
        this.type = type;
        this.transactionDate = transactionDate;
        this.transferRef = transferRef == null || transferRef.isBlank()
                ? null : transferRef;
    }

    public Long getId() {
        return id;
    }

    public void assignId(Long id) {
        this.id = id;
    }

    public BankAccount getBankAccount() {
        return bankAccount;
    }

    public String getMerchant() {
        return merchant;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Type getType() {
        return type;
    }

    public LocalDate getTransactionDate() {
        return transactionDate;
    }

    /**
     * Pairing reference shared by the two legs of a TRANSFER, or null.
     * Only TRANSFER records may carry a value.
     */
    public String getTransferRef() {
        return transferRef;
    }
}
