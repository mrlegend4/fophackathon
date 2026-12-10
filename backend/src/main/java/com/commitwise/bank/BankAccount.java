package com.commitwise.bank;

import com.commitwise.user.AppUser;

import java.math.BigDecimal;

/**
 * A bank account linked to a user. Held in a plain array by
 * BankAccountFileStore; identity is assigned by the store.
 *
 * <p>Immutable design: balance and connection changes produce a
 * replacement object with the same identity fields, replaced in the store
 * via {@code save()}. A null balance means the account's balance has not
 * been configured; connected=false excludes the account from future
 * balance aggregation.</p>
 *
 * <p>Account numbers are never stored or exposed in plaintext: the model
 * holds only the masked display value plus a keyed fingerprint used for
 * duplicate detection. Field 4 in {@code bank-accounts.txt} is always
 * already masked (legacy rows arrived pre-masked and pass through).</p>
 */
public class BankAccount {

    private Long id;
    private final AppUser user;
    private final String bankName;
    private final String maskedAccountNumber;
    private final String accountType;
    private final String accountHolderName;
    private final BigDecimal availableBalance;
    private final boolean connected;
    private final String accountFingerprint;
    private final boolean archived;

    /** Legacy constructor (pre-holder-name era): holder defaults to the
     *  user's display name. Preserved for SeedData and existing tests. */
    public BankAccount(AppUser user, String bankName, String maskedAccountNumber, String accountType) {
        this(user, bankName, maskedAccountNumber, accountType,
                user.getDisplayName(), null, false, null);
    }

    /** Full legacy constructor (pre-holder-name era). */
    public BankAccount(AppUser user, String bankName, String maskedAccountNumber,
                       String accountType, BigDecimal availableBalance, boolean connected) {
        this(user, bankName, maskedAccountNumber, accountType,
                user.getDisplayName(), availableBalance, connected, null);
    }

    /** Constructor from persistence (pre-archival formats): archived
     *  defaults to false. */
    public BankAccount(AppUser user, String bankName, String maskedAccountNumber,
                       String accountType, String accountHolderName,
                       BigDecimal availableBalance, boolean connected, String accountFingerprint) {
        this(user, bankName, maskedAccountNumber, accountType, accountHolderName,
                availableBalance, connected, accountFingerprint, false);
    }

    /** Full constructor including the lifecycle flag. Fingerprint may be
     *  null for legacy records (conservative duplicate policy applies
     *  to them). */
    public BankAccount(AppUser user, String bankName, String maskedAccountNumber,
                       String accountType, String accountHolderName,
                       BigDecimal availableBalance, boolean connected, String accountFingerprint,
                       boolean archived) {
        if (user == null) {
            throw new InvalidBankAccountException("user must not be null");
        }
        if (bankName == null || bankName.isBlank()) {
            throw new InvalidBankAccountException("bankName must not be blank");
        }
        if (accountHolderName == null || accountHolderName.isBlank()) {
            throw new InvalidBankAccountException("accountHolderName must not be blank");
        }
        if (availableBalance != null && availableBalance.signum() < 0) {
            throw new InvalidBankAccountException("availableBalance must not be negative");
        }
        this.user = user;
        this.bankName = bankName;
        this.maskedAccountNumber = maskedAccountNumber == null ? "" : maskedAccountNumber;
        this.accountType = accountType == null ? "" : accountType;
        this.accountHolderName = accountHolderName;
        this.availableBalance = availableBalance;
        this.connected = connected;
        this.accountFingerprint = accountFingerprint == null ? "" : accountFingerprint;
        this.archived = archived;
    }

    // --- Account number canonicalization ---

    /**
     * The single canonical account-number normalization, used identically
     * for validation, fingerprinting and duplicate comparison:
     * trim, remove spaces and hyphens, uppercase (Locale.ROOT), keep all
     * remaining alphanumeric characters. {@code null} returns null.
     * Letters are preserved, so two numbers differing only in separators
     * or case normalize identically, while genuinely different numbers
     * remain different.
     */
    public static String normalizeAccountNumber(String raw) {
        if (raw == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == ' ' || c == '-') {
                continue;
            }
            sb.append(Character.toUpperCase(c));
        }
        return sb.toString().trim();
    }

    /**
     * Masked display value for a full account number: last four
     * characters of the canonical form, prefixed with asterisks. Used
     * when a connection request supplies the plaintext number; the
     * plaintext is never kept.
     */
    public static String maskAccountNumber(String normalizedNumber) {
        if (normalizedNumber == null || normalizedNumber.isEmpty()) {
            return "";
        }
        int length = normalizedNumber.length();
        int tail = Math.min(4, length);
        return "**** " + normalizedNumber.substring(length - tail);
    }

    /**
     * The final four canonical alphanumeric characters of a stored masked
     * value (or any value), for the conservative legacy/key-rotated
     * duplicate policy. Letters are preserved — the canonical account
     * number is alphanumeric, so {@code **** ABCD} yields {@code ABCD},
     * matching how {@link #maskAccountNumber(String)} masks alphanumeric
     * numbers. Blank when the value has fewer than four alphanumeric
     * characters.
     */
    public static String lastFourOf(String storedMaskedValue) {
        if (storedMaskedValue == null) {
            return "";
        }
        String normalized = normalizeAccountNumber(storedMaskedValue);
        int alnumCount = 0;
        for (int i = 0; i < normalized.length(); i++) {
            if (Character.isLetterOrDigit(normalized.charAt(i))) {
                alnumCount++;
            }
        }
        if (alnumCount < 4) {
            return "";
        }
        StringBuilder tail = new StringBuilder(4);
        int taken = 0;
        for (int i = normalized.length() - 1; i >= 0 && taken < 4; i--) {
            char c = normalized.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                tail.insert(0, c);
                taken++;
            }
        }
        return tail.toString();
    }

    public Long getId() {
        return id;
    }

    public void assignId(Long id) {
        this.id = id;
    }

    public AppUser getUser() {
        return user;
    }

    public String getBankName() {
        return bankName;
    }

    /** The masked display value; never the full account number. */
    public String getMaskedAccountNumber() {
        return maskedAccountNumber;
    }

    public String getAccountType() {
        return accountType;
    }

    public String getAccountHolderName() {
        return accountHolderName;
    }

    /** Null when the account's balance has not been configured. */
    public BigDecimal getAvailableBalance() {
        return availableBalance;
    }

    /** Whether the account is connected and eligible for balance
     *  aggregation (when its balance is also configured). */
    public boolean isConnected() {
        return connected;
    }

    /** Keyed fingerprint for duplicate detection; blank for legacy
     *  records. Tagged with the producing key's id. */
    public String getAccountFingerprint() {
        return accountFingerprint;
    }

    /**
     * Whether the account has been removed from the active interface.
     * Archived accounts are invisible to the user (list, counts, Safe to
     * Spend) but remain in the file so historical transactions keep their
     * account references. Ids are never reused; reconnecting happens
     * only through a brand-new Connect flow.
     */
    public boolean isArchived() {
        return archived;
    }

    /**
     * Replacement copy with a new balance; identity fields, connection
     * status, holder, fingerprint and archival state carry over. The
     * store replaces the old object on save.
     */
    public BankAccount withAvailableBalance(BigDecimal newBalance) {
        BankAccount replacement = new BankAccount(user, bankName, maskedAccountNumber,
                accountType, accountHolderName, newBalance, connected, accountFingerprint,
                archived);
        replacement.assignId(id);
        return replacement;
    }

    /**
     * Replacement copy with a new connection status; identity fields,
     * balance, holder, fingerprint and archival state carry over.
     */
    public BankAccount withConnected(boolean newConnected) {
        BankAccount replacement = new BankAccount(user, bankName, maskedAccountNumber,
                accountType, accountHolderName, availableBalance, newConnected,
                accountFingerprint, archived);
        replacement.assignId(id);
        return replacement;
    }

    /**
     * Replacement copy with a new archival state. Archiving keeps every
     * other field intact (historical references remain meaningful).
     */
    public BankAccount withArchived(boolean newArchived) {
        BankAccount replacement = new BankAccount(user, bankName, maskedAccountNumber,
                accountType, accountHolderName, availableBalance, connected,
                accountFingerprint, newArchived);
        replacement.assignId(id);
        return replacement;
    }
}
