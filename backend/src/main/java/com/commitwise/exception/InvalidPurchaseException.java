package com.commitwise.exception;

/** Thrown when a purchase-check request carries an invalid amount or date. */
public class InvalidPurchaseException extends CommitWiseException {
    public InvalidPurchaseException(String message) {
        super(message);
    }
}
