package com.commitwise.dto;

import com.commitwise.bank.BankAccount;

import java.math.BigDecimal;

/**
 * API response shapes for bank accounts. The full account number is
 * never serialized — only the masked display value. The fingerprint is
 * also internal-only.
 */
public final class BankAccountDtos {

    private BankAccountDtos() {
    }

    /**
     * Connection request. The account number arrives in plaintext for
     * this request only: it is masked and fingerprinted, then discarded.
     * openingBalance is manually entered demo data, not bank-verified.
     */
    public record ConnectRequest(
            String bankName,
            String accountHolderName,
            String accountNumber,
            String accountType,
            BigDecimal openingBalance) {
    }

    /** Response: everything the UI needs; nothing it must not see. */
    public record BankAccountDto(
            Long id,
            String bankName,
            String accountHolderName,
            String maskedAccountNumber,
            String accountType,
            BigDecimal availableBalance,
            boolean connected) {

        public static BankAccountDto from(BankAccount a) {
            return new BankAccountDto(
                    a.getId(),
                    a.getBankName(),
                    a.getAccountHolderName(),
                    a.getMaskedAccountNumber(),
                    a.getAccountType(),
                    a.getAvailableBalance(),
                    a.isConnected());
        }
    }
}
