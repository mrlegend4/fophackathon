package com.commitwise.exception;

/** Thrown when a commitment or detection cannot be found for the caller. */
public class CommitmentNotFoundException extends CommitWiseException {
    public CommitmentNotFoundException(String message) {
        super(message);
    }
}
