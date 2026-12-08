package com.commitwise.bank;

/** Thrown when a bank account record fails validation. */
public class InvalidBankAccountException extends RuntimeException {
    public InvalidBankAccountException(String message) {
        super(message);
    }
}
