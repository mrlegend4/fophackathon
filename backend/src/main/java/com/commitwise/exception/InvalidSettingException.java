package com.commitwise.exception;

/** Thrown when user settings data fails validation. */
public class InvalidSettingException extends CommitWiseException {
    public InvalidSettingException(String message) {
        super(message);
    }
}
