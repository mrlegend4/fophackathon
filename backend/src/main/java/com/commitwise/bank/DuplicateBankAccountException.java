package com.commitwise.bank;

import com.commitwise.exception.CommitWiseException;

/**
 * An account already exists for this user at the given bank. Exact
 * (fingerprint) matches and conservative legacy (bank + last-four)
 * matches both surface here; the message names which kind fired.
 */
public class DuplicateBankAccountException extends CommitWiseException {

    public DuplicateBankAccountException(String message) {
        super(message);
    }
}
