package com.commitwise.salary;

/** Thrown when there is not enough income history to analyse. */
public class InsufficientIncomeHistoryException extends RuntimeException {
    public InsufficientIncomeHistoryException(String message) {
        super(message);
    }
}
