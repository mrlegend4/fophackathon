package com.commitwise.bank;

import com.commitwise.dto.BankAccountDtos.BankAccountDto;
import com.commitwise.detection.CommitmentDetectionFileStore;
import com.commitwise.exception.CommitmentNotFoundException;
import com.commitwise.exception.CommitmentStateException;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.transaction.TransactionFileStore;
import com.commitwise.user.AppUserFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Account lifecycle: connect (mock — the opening balance is manually
 * entered demo data, never bank-verified), disconnect (record retained,
 * excluded from Safe to Spend), reconnect (same record re-enabled), and
 * guarded remove. All operations are scoped to the requesting user and
 * the full account number never leaves the connect request.
 */
@Service
public class BankAccountService {

    private static final Logger log = LoggerFactory.getLogger(BankAccountService.class);

    private static final String TYPE_SAVINGS = "Savings Account";
    private static final String TYPE_CURRENT = "Current Account";

    private final AppUserFileStore users;
    private final BankAccountFileStore accounts;
    private final TransactionFileStore transactions;
    private final CommitmentDetectionFileStore detections;
    private final SalaryDetectionFileStore salaryDetections;
    private final AccountFingerprintKey fingerprintKey;

    public BankAccountService(
            AppUserFileStore users,
            BankAccountFileStore accounts,
            TransactionFileStore transactions,
            CommitmentDetectionFileStore detections,
            SalaryDetectionFileStore salaryDetections,
            AccountFingerprintKey fingerprintKey) {
        this.users = users;
        this.accounts = accounts;
        this.transactions = transactions;
        this.detections = detections;
        this.salaryDetections = salaryDetections;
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
        if (accountType == null
                || !(TYPE_SAVINGS.equals(accountType) || TYPE_CURRENT.equals(accountType))) {
            throw new InvalidBankAccountException(
                    "accountType must be '" + TYPE_SAVINGS + "' or '" + TYPE_CURRENT + "'");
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

    /** Disconnects: the record is retained but excluded from Safe to
     *  Spend aggregation (the engine skips non-connected accounts). */
    public BankAccount disconnect(Long userId, Long accountId) {
        BankAccount account = requireOwned(userId, accountId);
        if (!account.isConnected()) {
            throw new CommitmentStateException(
                    "Account " + accountId + " is already disconnected");
        }
        BankAccount updated = accounts.save(account.withConnected(false));
        log.info("Disconnected bank account {} for user {}", accountId, userId);
        return updated;
    }

    /** Reconnects the existing account record. */
    public BankAccount reconnect(Long userId, Long accountId) {
        BankAccount account = requireOwned(userId, accountId);
        if (account.isConnected()) {
            throw new CommitmentStateException(
                    "Account " + accountId + " is already connected");
        }
        BankAccount updated = accounts.save(account.withConnected(true));
        log.info("Reconnected bank account {} for user {}", accountId, userId);
        return updated;
    }

    /**
     * Permanently removes the account — only when no historical records
     * reference it. Transactions, commitment detections and salary
     * detections all block removal (their file records would be orphaned,
     * since those stores skip records with unknown account references on
     * load). Confirmed commitments are covered transitively: every
     * commitment references a detection, which references the account.
     */
    public void remove(Long userId, Long accountId) {
        BankAccount account = requireOwned(userId, accountId);

        int transactionCount = transactions.countByAccountId(accountId);
        int detectionCount = detections.countByAccountId(accountId);
        int salaryCount = salaryDetections.countByAccountId(accountId);
        if (transactionCount + detectionCount + salaryCount > 0) {
            StringBuilder blockers = new StringBuilder();
            String separator = "";
            if (transactionCount > 0) {
                blockers.append(transactionCount).append(" transaction")
                        .append(transactionCount == 1 ? "" : "s");
                separator = ", ";
            }
            if (detectionCount > 0) {
                blockers.append(separator).append(detectionCount).append(" commitment detection")
                        .append(detectionCount == 1 ? "" : "s");
                separator = ", ";
            }
            if (salaryCount > 0) {
                blockers.append(separator).append(salaryCount).append(" salary detection")
                        .append(salaryCount == 1 ? "" : "s");
            }
            throw new AccountInUseException(
                    "Account " + accountId + " (" + account.getBankName() + " "
                    + account.getMaskedAccountNumber() + ") has " + blockers
                    + " referencing it and cannot be removed");
        }
        accounts.removeById(accountId);
        log.info("Removed bank account {} for user {}", accountId, userId);
    }

    /** Owned lookup: 404 for both missing ids and other users' ids, so
     *  other users' account ids are never revealed. */
    private BankAccount requireOwned(Long userId, Long accountId) {
        BankAccount account = accounts.findById(accountId);
        if (account == null || !account.getUser().getId().equals(userId)) {
            throw new CommitmentNotFoundException("Bank account " + accountId + " not found");
        }
        return account;
    }
}
