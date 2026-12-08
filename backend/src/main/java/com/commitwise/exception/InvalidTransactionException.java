package com.commitwise.exception;

/** Thrown when transaction data fails validation. */
public class InvalidTransactionException extends CommitWiseException {
    public InvalidTransactionException(String message) {
        super(message);
    }
}
