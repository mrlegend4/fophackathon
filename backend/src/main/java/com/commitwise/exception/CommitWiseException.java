package com.commitwise.exception;

/**
 * Base class for CommitWise custom exceptions. Services throw these to
 * signal domain failures; the API layer maps them to HTTP statuses.
 */
public abstract class CommitWiseException extends RuntimeException {

    protected CommitWiseException(String message) {
        super(message);
    }
}
