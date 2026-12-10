package com.commitwise.bank;

import com.commitwise.dto.BankAccountDtos.BankAccountDto;
import com.commitwise.exception.CommitmentNotFoundException;
import com.commitwise.exception.CommitmentStateException;
import com.commitwise.user.AppUserFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Account lifecycle: connect (mock — the opening balance is manually
 * entered demo data, never bank-verified), disconnect (record retained,
 * excluded from Safe to Spend), reconnect (same record re-enabled), and
 * remove (archives the record — historical transactions keep their
 * references, the account vanishes from the active interface, and a
 * future Connect of the same real-world account creates a NEW record).
 * All operations are scoped to the requesting user and the full account
 * number never leaves the connect request.
 */
@Service
public class BankAccountService {

    private static final Logger log = LoggerFactory.getLogger(BankAccountService.class);

    private static final String TYPE_SAVINGS = "Savings Account";
    private static final String TYPE_CURRENT = "Current Account";
    private static final String TYPE_EWALLET = "eWallet Account";
    private static final String TYPE_DUITNOW = "DuitNow Account";

    private final AppUserFileStore users;
    private final BankAccountFileStore accounts;
    private final AccountFingerprintKey fingerprintKey;

    public BankAccountService(
            AppUserFileStore users,
            BankAccountFileStore accounts,
            AccountFingerprintKey fingerprintKey) {
        this.users = users;
        this.accounts = accounts;
        this.fingerprintKey = fingerprintKey;
    }

    /** Connects a new (mock) account. The account number is used only
     *  within this call: validated, normalized, fingerprinted and masked;
     *  never stored or returned in plaintext. */
    public BankAccount connect(Long userId, String bankName, String accountHolderName,
                               String rawAccountNumber, String accountType,
                               BigDecimal openingBalance) {
        // --- Validation (never echoes the account number) ---
        if (bankName == null || bankName.isBlank()) {
            throw new InvalidBankAccountException("bankName must not be blank");
        }
        if (accountHolderName == null || accountHolderName.isBlank()) {
            throw new InvalidBankAccountException("accountHolderName must not be blank");
        }
        String normalized = BankAccount.normalizeAccountNumber(rawAccountNumber);
        if (normalized == null || normalized.isBlank()) {
            throw new InvalidBankAccountException("accountNumber must not be blank");
        }
        if (normalized.length() < 6 || normalized.length() > 20) {
            throw new InvalidBankAccountException(
                    "accountNumber must be 6-20 characters after normalization");
        }
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (!Character.isLetterOrDigit(c)) {
                throw new InvalidBankAccountException(
                        "accountNumber may contain only letters, digits, spaces and hyphens");
            }
        }
        if (accountType == null || !isAcceptedAccountType(accountType)) {
            throw new InvalidBankAccountException(
                    "accountType must be '" + TYPE_SAVINGS + "', '" + TYPE_CURRENT
                    + "', '" + TYPE_EWALLET + "' or '" + TYPE_DUITNOW + "'");
        }
        if (openingBalance == null) {
            throw new InvalidBankAccountException(
                    "openingBalance is required (manually entered demo data, "
                    + "not bank-verified)");
        }
        if (openingBalance.signum() < 0) {
            throw new InvalidBankAccountException("openingBalance must not be negative");
        }

        // --- Duplicate detection (exact, then conservative legacy) ---
        String fingerprint = fingerprintKey.fingerprint(userId, normalized);
        String lastFour = BankAccount.lastFourOf(normalized);
        String conflict = accounts.findDuplicate(userId, bankName, fingerprint,
                lastFour, fingerprintKey);
        if (conflict != null) {
            throw new DuplicateBankAccountException(conflict);
        }

        // --- Persistence (masked number + fingerprint only) ---
        var user = users.findById(userId);
        if (user == null) {
            throw new InvalidBankAccountException("user " + userId + " does not exist");
        }
        BankAccount created = accounts.save(new BankAccount(user, bankName,
                BankAccount.maskAccountNumber(normalized), accountType,
                accountHolderName, openingBalance, true, fingerprint));
        log.info("Connected bank account {} ({} {}) for user {}",
                created.getId(), created.getBankName(),
                created.getMaskedAccountNumber(), userId);
        return created;
    }

    /** All accounts of the user, newest first. */
    public BankAccount[] list(Long userId) {
        return accounts.findByUserId(userId);
    }

    /** The account types the connect flow accepts: the two classic bank
     *  types plus the e-wallet and payment-network labels used for
     *  non-bank financial providers. Existing persisted values are never
     *  re-validated, so older records stay loadable unchanged. */
    private static boolean isAcceptedAccountType(String accountType) {
        return TYPE_SAVINGS.equals(accountType)
                || TYPE_CURRENT.equals(accountType)
                || TYPE_EWALLET.equals(accountType)
                || TYPE_DUITNOW.equals(accountType);
    }

    /** Disconnects: the record is retained but excluded from Safe to
     *  Spend aggregation (the engine skips non-connected accounts).
     *  Archived accounts cannot be disconnected (they are already
     *  removed from the interface). */
    public BankAccount disconnect(Long userId, Long accountId) {
        BankAccount account = requireActive(userId, accountId);
        if (!account.isConnected()) {
            throw new CommitmentStateException(
                    "Account " + accountId + " is already disconnected");
        }
        BankAccount updated = accounts.save(account.withConnected(false));
        log.info("Disconnected bank account {} for user {}", accountId, userId);
        return updated;
    }

    /** Reconnects the existing account record. Archived accounts are not
     *  reconnectable — a removed account comes back only through a new
     *  Connect flow (new record, new id). */
    public BankAccount reconnect(Long userId, Long accountId) {
        BankAccount account = requireActive(userId, accountId);
        if (account.isConnected()) {
            throw new CommitmentStateException(
                    "Account " + accountId + " is already connected");
        }
        BankAccount updated = accounts.save(account.withConnected(true));
        log.info("Reconnected bank account {} for user {}", accountId, userId);
        return updated;
    }

    /**
     * Removes the account from the active interface by ARCHIVING it.
     * The record stays persisted (with its id) so historical
     * transactions, commitment detections and salary detections keep
     * their references — nothing is physically deleted. Archived
     * accounts are invisible to the user, excluded from Safe to Spend,
     * counts and duplicate detection, and can never be reconnected;
     * ids are never reused. Re-connecting the same real-world account
     * goes through Connect again and creates a NEW record.
     */
    public void remove(Long userId, Long accountId) {
        BankAccount account = requireActive(userId, accountId);
        accounts.save(account.withArchived(true));
        log.info("Archived (removed) bank account {} for user {} — historical records preserved",
                accountId, userId);
    }

    /** Owned lookup restricted to ACTIVE accounts: 404 for missing ids,
     *  other users' ids, and archived ids — a removed account behaves
     *  exactly like a nonexistent one to its former owner. */
    private BankAccount requireActive(Long userId, Long accountId) {
        BankAccount account = accounts.findById(accountId);
        if (account == null || account.isArchived()
                || !account.getUser().getId().equals(userId)) {
            throw new CommitmentNotFoundException("Bank account " + accountId + " not found");
        }
        return account;
    }
}
