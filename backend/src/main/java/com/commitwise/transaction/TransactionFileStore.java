package com.commitwise.transaction;

import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.exception.InvalidTransactionException;
import com.commitwise.storage.TextRecordIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Plain-array store of transactions persisted to a text file. Records
 * reference their bank account by id; loading requires the account store
 * to already be populated (component order guarantees this).
 */
@Component
public class TransactionFileStore {

    private static final Logger log = LoggerFactory.getLogger(TransactionFileStore.class);
    private static final int INITIAL_CAPACITY = 256;

    private final Path file;
    private final BankAccountFileStore accounts;
    private final Object lock = new Object();

    private Transaction[] transactions = new Transaction[INITIAL_CAPACITY];
    private int transactionCount = 0;
    private long maxId = 0;

    public TransactionFileStore(
            @Value("${commitwise.data-dir}") String dataDir,
            BankAccountFileStore accounts) {
        this.file = Path.of(dataDir, "transactions.txt");
        this.accounts = accounts;
        load();
    }

    private void load() {
        TextRecordIO.readRecords(file, line -> {
            // 7 fields is the original format (no transferRef); an 8th
            // field carries the TRANSFER pairing reference. Both load.
            String[] f = TextRecordIO.splitFields(line, 8);
            boolean legacy = false;
            if (f == null) {
                f = TextRecordIO.splitFields(line, 7);
                legacy = true;
            }
            if (f == null) {
                return;
            }
            try {
                long id = Long.parseLong(f[0].trim());
                BankAccount account = accounts.findById(Long.parseLong(f[1].trim()));
                if (account == null) {
                    log.warn("Skipping transaction {} with unknown account {}", id, f[1]);
                    return;
                }
                String transferRef = legacy ? null
                        : (f[7].isBlank() ? null : TextRecordIO.unescape(f[7]));
                Transaction tx = new Transaction(account,
                        TextRecordIO.unescape(f[2]),
                        TextRecordIO.unescape(f[3]),
                        new BigDecimal(f[4].trim()),
                        Transaction.Type.valueOf(f[5].trim()),
                        LocalDate.parse(f[6].trim()),
                        transferRef);
                tx.assignId(id);
                addInternal(tx);
            } catch (RuntimeException e) {
                log.warn("Skipping corrupt transaction record: {}", e.getMessage());
            }
        });
        log.info("Loaded {} transactions from {}", transactionCount, file);
    }

    private void addInternal(Transaction tx) {
        if (transactionCount == transactions.length) {
            Transaction[] grown = new Transaction[transactions.length * 2];
            System.arraycopy(transactions, 0, grown, 0, transactions.length);
            transactions = grown;
        }
        transactions[transactionCount++] = tx;
        if (tx.getId() != null && tx.getId() > maxId) {
            maxId = tx.getId();
        }
    }

    public Transaction save(Transaction tx) {
        synchronized (lock) {
            if (tx.getId() == null) {
                tx.assignId(++maxId);
            }
            boolean replaced = false;
            for (int i = 0; i < transactionCount; i++) {
                if (transactions[i].getId().equals(tx.getId())) {
                    transactions[i] = tx;
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                addInternal(tx);
            }
            persist();
            return tx;
        }
    }

    public void saveAll(Transaction[] toSave, int count) {
        synchronized (lock) {
            for (int i = 0; i < count; i++) {
                Transaction tx = toSave[i];
                if (tx.getId() == null) {
                    tx.assignId(++maxId);
                }
                boolean replaced = false;
                for (int j = 0; j < transactionCount; j++) {
                    if (transactions[j].getId().equals(tx.getId())) {
                        transactions[j] = tx;
                        replaced = true;
                        break;
                    }
                }
                if (!replaced) {
                    addInternal(tx);
                }
            }
            persist();
        }
    }

    /** Transactions of the given accounts, newest date first. */
    public Transaction[] findByAccountsOrderByDateDesc(BankAccount[] accounts, int accountCount) {
        Transaction[] result = new Transaction[transactionCount];
        int found = 0;
        synchronized (lock) {
            for (int i = 0; i < transactionCount; i++) {
                Transaction tx = transactions[i];
                for (int a = 0; a < accountCount; a++) {
                    if (tx.getBankAccount().getId().equals(accounts[a].getId())) {
                        result[found++] = tx;
                        break;
                    }
                }
            }
        }
        sortByDateDesc(result, found);
        Transaction[] exact = new Transaction[found];
        System.arraycopy(result, 0, exact, 0, found);
        return exact;
    }

    /**
     * ALL transactions of one user â€” including transactions belonging to
     * disconnected AND archived accounts. Archival removes an account
     * from the active interface, never its historical records; this
     * query resolves the user's full account set (including archived)
     * and returns the complete history.
     *
     * <p>Ordering: transactionDate descending; transactions on the same
     * date are ordered by id descending (a deterministic, stable
     * tie-breaker â€” newer records carry higher ids).</p>
     */
    public Transaction[] findByUserIdOrderByDateDesc(Long userId) {
        BankAccount[] userAccounts = accounts.findByUserIdIncludingArchived(userId);
        Transaction[] result = new Transaction[transactionCount];
        int found = 0;
        synchronized (lock) {
            for (int i = 0; i < transactionCount; i++) {
                Transaction tx = transactions[i];
                for (int a = 0; a < userAccounts.length; a++) {
                    if (tx.getBankAccount().getId().equals(userAccounts[a].getId())) {
                        result[found++] = tx;
                        break;
                    }
                }
            }
        }
        sortByDateDescThenIdDesc(result, found);
        Transaction[] exact = new Transaction[found];
        System.arraycopy(result, 0, exact, 0, found);
        return exact;
    }

    /** Date desc; same-date entries ordered by id desc (deterministic). */
    private static void sortByDateDescThenIdDesc(Transaction[] array, int count) {
        for (int i = 1; i < count; i++) {
            Transaction key = array[i];
            int j = i - 1;
            // Shift while the left element sorts strictly AFTER the key
            // (older date, or same date with a lower id): the key lands
            // before everything older, leaving newest/highest-id first.
            while (j >= 0 && compareDesc(array[j], key) < 0) {
                array[j + 1] = array[j];
                j--;
            }
            array[j + 1] = key;
        }
    }

    /**
     * Positive when a is newer than b (later transactionDate), or on
     * equal dates when a has the higher id. Negative in the opposite
     * cases, zero only for identical date and id.
     */
    private static int compareDesc(Transaction a, Transaction b) {
        int byDate = a.getTransactionDate().compareTo(b.getTransactionDate());
        if (byDate != 0) {
            return byDate;
        }
        return a.getId().compareTo(b.getId());
    }

    private static void sortByDateDesc(Transaction[] array, int count) {
        for (int i = 1; i < count; i++) {
            Transaction key = array[i];
            int j = i - 1;
            while (j >= 0 && array[j].getTransactionDate().isBefore(key.getTransactionDate())) {
                array[j + 1] = array[j];
                j--;
            }
            array[j + 1] = key;
        }
    }

    public int count() {
        synchronized (lock) {
            return transactionCount;
        }
    }

    /** Number of transactions referencing the given account (remove guard). */
    public int countByAccountId(Long accountId) {
        int count = 0;
        synchronized (lock) {
            for (int i = 0; i < transactionCount; i++) {
                if (transactions[i].getBankAccount().getId().equals(accountId)) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Deletes one transaction by id (simulator rollback support).
     * Compacts the array in place, updates the counter and persists
     * through the existing mechanism. No-op when the id is unknown.
     */
    public void deleteById(Long id) {
        synchronized (lock) {
            int index = -1;
            for (int i = 0; i < transactionCount; i++) {
                if (transactions[i].getId().equals(id)) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                return;
            }
            for (int i = index; i < transactionCount - 1; i++) {
                transactions[i] = transactions[i + 1];
            }
            transactions[transactionCount - 1] = null;
            transactionCount--;
            persist();
        }
    }

    /**
     * Deletes every transaction whose account belongs to the given user.
     * Array compaction inside the store lock, then one persist. Other
     * users' records are preserved byte-for-byte (the file format and
     * writer are unchanged). Returns the number of deleted records.
     */
    public int deleteAllByUserId(Long userId) {
        synchronized (lock) {
            Transaction[] kept = new Transaction[Math.max(1, transactionCount)];
            int keptCount = 0;
            int deleted = 0;
            for (int i = 0; i < transactionCount; i++) {
                if (transactions[i].getBankAccount().getUser().getId().equals(userId)) {
                    deleted++;
                } else {
                    kept[keptCount++] = transactions[i];
                }
            }
            transactions = kept;
            transactionCount = keptCount;
            if (deleted > 0) {
                persist();
            }
            return deleted;
        }
    }

    private void persist() {
        String[] lines = new String[transactionCount];
        for (int i = 0; i < transactionCount; i++) {
            // Non-transfer and unpaired records keep the original
            // 7-field line; TRANSFER legs append their shared reference
            // as an optional 8th field so existing files stay
            // byte-compatible.
            String[] fields = new String[transactions[i].getTransferRef() == null ? 7 : 8];
            fields[0] = transactions[i].getId().toString();
            fields[1] = transactions[i].getBankAccount().getId().toString();
            fields[2] = transactions[i].getMerchant();
            fields[3] = transactions[i].getCategory();
            fields[4] = transactions[i].getAmount().toPlainString();
            fields[5] = transactions[i].getType().name();
            fields[6] = transactions[i].getTransactionDate().toString();
            if (fields.length == 8) {
                fields[7] = transactions[i].getTransferRef();
            }
            lines[i] = TextRecordIO.join(fields);
        }
        TextRecordIO.writeRecords(file, lines, transactionCount);
    }
}
