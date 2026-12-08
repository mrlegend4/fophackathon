package com.commitwise.exception;

/** Thrown when commitment data fails validation. */
public class InvalidCommitmentException extends CommitWiseException {
    public InvalidCommitmentException(String message) {
        super(message);
    }
}
