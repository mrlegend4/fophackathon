package com.commitwise.user;

/** Thrown when a user record fails validation. */
public class InvalidUserException extends RuntimeException {
    public InvalidUserException(String message) {
        super(message);
    }
}
