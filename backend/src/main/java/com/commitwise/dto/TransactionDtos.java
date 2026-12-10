package com.commitwise.dto;

import com.commitwise.transaction.Transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * API response shape for the Money feature's transaction history.
 * Only fields supported by the existing Transaction model — time of day,
 * reference numbers, notes and payment status do not exist on the model
 * and are therefore not invented here. The bank account is projected to
 * its id, bank name and MASKED account number; the full account number
 * is never exposed and the complete BankAccount object never leaves the
 * service layer.
 */
public final class TransactionDtos {

    private TransactionDtos() {
    }

    public record TransactionDto(
            Long id,
            String merchant,
            String category,
            BigDecimal amount,
            String type,
            LocalDate transactionDate,
            Long bankAccountId,
            String bankName,
            String maskedAccountNumber) {

        public static TransactionDto from(Transaction tx) {
            return new TransactionDto(
                    tx.getId(),
                    tx.getMerchant(),
                    tx.getCategory(),
                    tx.getAmount(),
                    tx.getType().name(),
                    tx.getTransactionDate(),
                    tx.getBankAccount().getId(),
                    tx.getBankAccount().getBankName(),
                    tx.getBankAccount().getMaskedAccountNumber());
        }
    }
}
