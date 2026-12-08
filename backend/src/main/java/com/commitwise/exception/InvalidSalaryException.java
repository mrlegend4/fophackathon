package com.commitwise.exception;

/** Thrown when a salary detection record or workflow state is invalid. */
public class InvalidSalaryException extends CommitWiseException {
    public InvalidSalaryException(String message) {
        super(message);
    }
}
