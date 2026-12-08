package com.commitwise.exception;

/** Thrown when a workflow operation conflicts with the record's state. */
public class CommitmentStateException extends CommitWiseException {
    public CommitmentStateException(String message) {
        super(message);
    }
}
