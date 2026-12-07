package com.commitwise.detection;

public class InsufficientHistoryException extends RuntimeException {
    public InsufficientHistoryException(String message) {
        super(message);
    }
}
