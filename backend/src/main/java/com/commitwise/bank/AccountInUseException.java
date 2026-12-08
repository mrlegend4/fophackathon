package com.commitwise.bank;

import com.commitwise.exception.CommitWiseException;

/**
 * The account cannot be removed because other persisted records still
 * reference it (transactions, commitment detections, salary detections).
 * Removal would orphan those records' file references.
 */
public class AccountInUseException extends CommitWiseException {

    public AccountInUseException(String message) {
        super(message);
    }
}
