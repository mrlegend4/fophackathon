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
            String[] f = TextRecordIO.splitFields(line, 7);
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
                Transaction tx = new Transaction(account,
                        TextRecordIO.unescape(f[2]),
                        TextRecordIO.unescape(f[3]),
                        new BigDecimal(f[4].trim()),
                        Transaction.Type.valueOf(f[5].trim()),
                        LocalDate.parse(f[6].trim()));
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

    private void persist() {
        String[] lines = new String[transactionCount];
        for (int i = 0; i < transactionCount; i++) {
            lines[i] = TextRecordIO.join(
                    transactions[i].getId().toString(),
                    transactions[i].getBankAccount().getId().toString(),
                    transactions[i].getMerchant(),
                    transactions[i].getCategory(),
                    transactions[i].getAmount().toPlainString(),
                    transactions[i].getType().name(),
                    transactions[i].getTransactionDate().toString());
        }
        TextRecordIO.writeRecords(file, lines, transactionCount);
    }
}
