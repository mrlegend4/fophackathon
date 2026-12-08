package com.commitwise.bank;

import com.commitwise.storage.TextRecordIO;
import com.commitwise.user.AppUser;
import com.commitwise.user.AppUserFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Plain-array store of bank accounts persisted to a text file. Account
 * records reference their user by id; loading requires the user store to
 * already be populated (component order guarantees this).
 *
 * <p>Persistence layout: 9 fields is current
 * {@code id|userId|bankName|maskedAccountNumber|accountType|holder|balance|connected|fingerprint};
 * 7-field lines are pre-holder records (holder defaults to the user's
 * display name, fingerprint blank); 5-field lines are the original
 * legacy rows (null balance, connected=false, then the guarded demo
 * migration). Only the masked number is ever written — the plaintext
 * number never reaches this file.</p>
 */
@Component
public class BankAccountFileStore {

    private static final Logger log = LoggerFactory.getLogger(BankAccountFileStore.class);
    private static final int INITIAL_CAPACITY = 32;

    private final Path file;
    private final AppUserFileStore users;
    private final Object lock = new Object();

    private BankAccount[] accounts = new BankAccount[INITIAL_CAPACITY];
    private int accountCount = 0;
    private long maxId = 0;

    public BankAccountFileStore(
            @Value("${commitwise.data-dir}") String dataDir, AppUserFileStore users) {
        this.file = Path.of(dataDir, "bank-accounts.txt");
        this.users = users;
        load();
    }

    private void load() {
        // Ids of records loaded from legacy 5-field lines: these never had
        // a connection field, so the demo migration may set connected=true.
        // 7-field records carry an explicit value the migration preserves.
        // Holder because the loader lambda must capture effectively-final
        // variables; the array inside is mutable.
        LegacyIds legacyRecordIds = new LegacyIds();
        TextRecordIO.readRecords(file, line -> {
            // 9 fields is the current layout. A 7-field line is a record
            // written before holder/fingerprint existed; a 5-field line is
            // the original legacy format.
            String[] f = TextRecordIO.splitFields(line, 9);
            int format = 9;
            if (f == null) {
                f = TextRecordIO.splitFields(line, 7);
                format = 7;
            }
            if (f == null) {
                f = TextRecordIO.splitFields(line, 5);
                format = 5;
            }
            if (f == null) {
                return;
            }
            try {
                long id = Long.parseLong(f[0].trim());
                AppUser user = users.findById(Long.parseLong(f[1].trim()));
                if (user == null) {
                    log.warn("Skipping bank account {} with unknown user {}", id, f[1]);
                    return;
                }
                // Field 4 (account number) is ALWAYS already masked in
                // every format; legacy rows arrived pre-masked and pass
                // through unchanged. It is never the full number.
                String maskedNumber = TextRecordIO.unescape(f[3]);
                String accountType = format >= 7 ? TextRecordIO.unescape(f[4]) : "";
                BigDecimal balance = null;
                boolean connected = false;
                String holder = user.getDisplayName();
                String fingerprint = "";
                if (format == 9) {
                    holder = TextRecordIO.unescape(f[5]);
                    balance = f[6].isBlank() ? null : new BigDecimal(f[6].trim());
                    connected = parseConnected(f[7]);
                    fingerprint = TextRecordIO.unescape(f[8]);
                } else if (format == 7) {
                    balance = f[5].isBlank() ? null : new BigDecimal(f[5].trim());
                    connected = parseConnected(f[6]);
                }
                BankAccount account = new BankAccount(user,
                        TextRecordIO.unescape(f[2]), maskedNumber, accountType,
                        holder, balance, connected, fingerprint);
                account.assignId(id);
                addInternal(account);
                if (format == 5) {
                    legacyRecordIds.add(id);
                }
            } catch (RuntimeException e) {
                log.warn("Skipping corrupt bank account record: {}", e.getMessage());
            }
        });
        log.info("Loaded {} bank accounts from {}", accountCount, file);
        initialiseDemoBalances(legacyRecordIds);
    }

    /** Mutable long-array holder (plain array + counter, no Collections). */
    private static final class LegacyIds {
        private long[] ids = new long[16];
        private int count = 0;

        void add(long id) {
            if (count == ids.length) {
                long[] grown = new long[ids.length * 2];
                System.arraycopy(ids, 0, grown, 0, ids.length);
                ids = grown;
            }
            ids[count++] = id;
        }

        boolean contains(Long id) {
            if (id == null) {
                return false;
            }
            for (int i = 0; i < count; i++) {
                if (ids[i] == id) {
                    return true;
                }
            }
            return false;
        }
    }

    /** "true"/"false" only; anything else is a corrupt record. */
    private static boolean parseConnected(String field) {
        String trimmed = field.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return true;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return false;
        }
        throw new IllegalArgumentException("invalid connected value: " + field);
    }

    /**
     * Duplicate detection, two layers:
     *
     * <p><b>Exact (trusted):</b> the submitted fingerprint (tagged with
     * the active key's id) equals a stored fingerprint whose key-id tag
     * also matches the active key. Key-loss/rotation safety: a stored
     * fingerprint under a foreign key id is never trusted for exact
     * matching against an active-key submission.</p>
     *
     * <p><b>Conservative (legacy and key-rotated):</b> for stored records
     * whose fingerprint is blank or was produced under a foreign key,
     * duplicates are detected by normalized bank-name equality plus the
     * same last four digits. Deliberately over-strict — a false block is
     * a moment's confusion, a missed duplicate is corrupted financial
     * data. Exact detection is impossible for legacy pre-masked rows and
     * this layer is not claimed to be equivalent to it.</p>
     *
     * @param activeKey the active fingerprint key (for key-id comparison)
     * @return a human-facing description of the conflicting existing
     * account, or null when no conflict exists.
     */
    public String findDuplicate(Long userId, String normalizedBankName,
                                 String submittedFingerprint, String lastFour,
                                 AccountFingerprintKey activeKey) {
        String normalizedBank = normalizeBank(normalizedBankName);
        String submittedLastFour = lastFour == null ? "" : lastFour;
        synchronized (lock) {
            for (int i = 0; i < accountCount; i++) {
                BankAccount account = accounts[i];
                if (!account.getUser().getId().equals(userId)) {
                    continue;
                }
                String storedFingerprint = account.getAccountFingerprint();
                boolean storedIsTrusted = activeKey.matchesActiveKey(storedFingerprint);

                // Layer 1 — exact: both fingerprints under the active key.
                if (storedIsTrusted
                        && submittedFingerprint != null && !submittedFingerprint.isBlank()
                        && storedFingerprint.equals(submittedFingerprint)) {
                    return "Exact match with an existing " + account.getBankName()
                            + " account (" + account.getMaskedAccountNumber() + ")";
                }

                // Layer 2 — conservative: only for records whose
                // fingerprint is untrusted (blank or foreign key id). It
                // also catches old-vs-old duplicates after key loss,
                // where two records share a foreign-key fingerprint but
                // neither can be exact-matched against the active key.
                if (!storedIsTrusted
                        && !submittedLastFour.isBlank()
                        && normalizeBank(account.getBankName()).equals(normalizedBank)
                        && BankAccount.lastFourOf(account.getMaskedAccountNumber())
                                .equals(submittedLastFour)) {
                    return "An existing " + account.getBankName() + " account ("
                            + account.getMaskedAccountNumber()
                            + ") could not be fingerprint-matched (legacy or rotated "
                            + "key) and shares this bank and the same last four "
                            + "digits; it may be the same account — reconnect it "
                            + "instead of adding it again";
                }
            }
        }
        return null;
    }

    /** Canonical bank-name comparison key: trim, collapse whitespace,
     *  uppercase (Locale.ROOT). */
    static String normalizeBank(String bankName) {
        if (bankName == null) {
            return "";
        }
        return bankName.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    /** Permanently removes the account. Plain-array compaction, no id
     *  reuse (maxId never decreases). Callers must verify no historical
     *  references exist first. */
    public void removeById(Long id) {
        synchronized (lock) {
            int index = -1;
            for (int i = 0; i < accountCount; i++) {
                if (accounts[i].getId().equals(id)) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                return;
            }
            BankAccount[] shrunk = new BankAccount[accounts.length];
            System.arraycopy(accounts, 0, shrunk, 0, index);
            System.arraycopy(accounts, index + 1, shrunk, index, accountCount - index - 1);
            accounts = shrunk;
            accountCount--;
            persist();
        }
    }

    /**
     * One-time initialisation of the three approved demo balances. Matches
     * the exact demo accounts by (userId=1, accountId, bankName) together —
     * never bank name alone — and only fills a NULL balance, so:
     * restart never resets user-modified values, other users and unknown
     * banks are untouched, and re-running is a no-op. Completion is tracked
     * implicitly by the data itself: an initialised account has a non-null
     * balance on disk, which both blocks re-initialisation and lets an
     * interrupted migration resume safely (the next start re-checks and
     * fills only what is still null). No separate flag file, no repeated
     * defaults per load — the loop below finds nothing to do after the
     * first successful persist. Only accounts loaded from legacy 5-field
     * lines (no connection field ever written) receive connected=true;
     * 7-field records keep their explicitly written connection status.
     */
    private void initialiseDemoBalances(LegacyIds legacy) {
        boolean changed = false;
        for (int i = 0; i < accountCount; i++) {
            BankAccount account = accounts[i];
            if (account.getAvailableBalance() != null) {
                continue; // already configured (by migration or the user)
            }
            BigDecimal approved = approvedDemoBalance(
                    account.getUser().getId(), account.getId(), account.getBankName());
            if (approved == null) {
                continue; // not one of the three demo accounts
            }
            BankAccount replacement = account.withAvailableBalance(approved);
            if (legacy.contains(account.getId())) {
                replacement = replacement.withConnected(true);
            }
            accounts[i] = replacement;
            changed = true;
        }
        if (changed) {
            persist();
            log.info("Initialised demo balances for the three seeded accounts");
        }
    }

    /** The approved initial balances, matched by user 1 + account id +
     * bank name together. Null for anything else. */
    private static BigDecimal approvedDemoBalance(Long userId, Long accountId, String bankName) {
        if (userId == null || userId != 1L) {
            return null;
        }
        if (accountId == null) {
            return null;
        }
        switch (bankName.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "maybank":
                return accountId == 1L ? new BigDecimal("12450.80") : null;
            case "cimb":
                return accountId == 2L ? new BigDecimal("6320.42") : null;
            case "gxbank":
                return accountId == 3L ? new BigDecimal("2185.36") : null;
            default:
                return null;
        }
    }

    private void addInternal(BankAccount account) {
        if (accountCount == accounts.length) {
            BankAccount[] grown = new BankAccount[accounts.length * 2];
            System.arraycopy(accounts, 0, grown, 0, accounts.length);
            accounts = grown;
        }
        accounts[accountCount++] = account;
        if (account.getId() != null && account.getId() > maxId) {
            maxId = account.getId();
        }
    }

    public BankAccount save(BankAccount account) {
        synchronized (lock) {
            if (account.getId() == null) {
                account.assignId(++maxId);
            }
            boolean replaced = false;
            for (int i = 0; i < accountCount; i++) {
                if (accounts[i].getId().equals(account.getId())) {
                    accounts[i] = account;
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                addInternal(account);
            }
            persist();
            return account;
        }
    }

    public BankAccount findById(Long id) {
        synchronized (lock) {
            for (int i = 0; i < accountCount; i++) {
                if (accounts[i].getId().equals(id)) {
                    return accounts[i];
                }
            }
        }
        return null;
    }

    /** Number of stored accounts. */
    public int count() {
        synchronized (lock) {
            return accountCount;
        }
    }

    /** Accounts of one user, newest id first. */
    public BankAccount[] findByUserId(Long userId) {
        BankAccount[] result = new BankAccount[accountCount];
        int found = 0;
        synchronized (lock) {
            for (int i = 0; i < accountCount; i++) {
                if (accounts[i].getUser().getId().equals(userId)) {
                    result[found++] = accounts[i];
                }
            }
        }
        // newest first, insertion order within same id impossible
        for (int i = 1; i < found; i++) {
            BankAccount key = result[i];
            int j = i - 1;
            while (j >= 0 && result[j].getId() < key.getId()) {
                result[j + 1] = result[j];
                j--;
            }
            result[j + 1] = key;
        }
        BankAccount[] exact = new BankAccount[found];
        System.arraycopy(result, 0, exact, 0, found);
        return exact;
    }

    private void persist() {
        String[] lines = new String[accountCount];
        for (int i = 0; i < accountCount; i++) {
            BankAccount a = accounts[i];
            lines[i] = TextRecordIO.join(
                    a.getId().toString(),
                    a.getUser().getId().toString(),
                    a.getBankName(),
                    a.getMaskedAccountNumber(),
                    a.getAccountType(),
                    a.getAccountHolderName(),
                    a.getAvailableBalance() == null ? ""
                            : a.getAvailableBalance().toPlainString(),
                    a.isConnected() ? "true" : "false",
                    a.getAccountFingerprint() == null ? "" : a.getAccountFingerprint());
        }
        TextRecordIO.writeRecords(file, lines, accountCount);
    }
}
