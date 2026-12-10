package com.commitwise.transaction;

import com.commitwise.admin.SimulatorLock;
import com.commitwise.admin.SimulatorUserService;
import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.exception.FileStorageException;
import com.commitwise.exception.InvalidTransactionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Orchestrates simulated transaction creation together with the account
 * balance updates it implies — the gap this service closes. All writes
 * happen under the shared simulator lock, so a simulator reset can never
 * race an in-progress transaction, and every operation targets the
 * server-resolved simulator user only (a client-supplied user id is
 * never accepted).
 *
 * <p><b>Failure model — honest, not atomic.</b> There is no multi-file
 * transaction manager: the account file and transaction file are
 * separate atomic writes. The sequence is validation-first (no file is
 * touched until every rule passes), then balance save, then transaction
 * save, with an explicit compensating re-save of the original balance
 * when the transaction save fails. If compensation itself fails, the
 * inconsistent state is reported loudly and the simulator transaction
 * and account ids are logged — never any secret. Transfer failures roll
 * back both balances and every already-persisted transfer leg.</p>
 */
@Service
public class TransactionService {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

    private final TransactionFileStore transactions;
    private final BankAccountFileStore accounts;
    private final SimulatorUserService simulatorUser;
    private final SimulatorLock simulatorLock;

    public TransactionService(
            TransactionFileStore transactions,
            BankAccountFileStore accounts,
            SimulatorUserService simulatorUser,
            SimulatorLock simulatorLock) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.simulatorUser = simulatorUser;
        this.simulatorLock = simulatorLock;
    }

    // --- Result shape: the persisted transaction and the new balance. ---

    public record IncomeResult(Transaction transaction, BigDecimal newBalance) {
    }

    public record ExpenseResult(Transaction transaction, BigDecimal newBalance) {
    }

    public record TransferResult(Transaction outgoing, Transaction incoming,
                                 BigDecimal sourceBalance, BigDecimal destinationBalance) {
    }

    /** Creates one INCOME transaction and increases the account balance. */
    public IncomeResult createIncome(Long accountId, String merchant, String category,
                                     BigDecimal amount, LocalDate date) {
        return simulatorLock.withLock(() -> {
            Long simUserId = simulatorUser.requireSimulatorUserId();
            BankAccount account = requireSimulatorAccount(simUserId, accountId);
            requireAmount(amount);
            requireDate(date);
            requireMerchant(merchant);

            BankAccount preImage = account;
            BankAccount updated = accounts.save(
                    account.withAvailableBalance(account.getAvailableBalance().add(amount)));
            Transaction tx;
            try {
                tx = transactions.save(new Transaction(
                        updated, merchant, category, amount,
                        Transaction.Type.INCOME, date));
            } catch (RuntimeException e) {
                compensate(preImage, "INCOME");
                throw e;
            }
            log.info("Simulator INCOME {} {} for account {}",
                    tx.getId(), amount, accountId);
            return new IncomeResult(tx, updated.getAvailableBalance());
        });
    }

    /** Creates one EXPENSE transaction and decreases the account balance. */
    public ExpenseResult createExpense(Long accountId, String merchant, String category,
                                       BigDecimal amount, LocalDate date) {
        return simulatorLock.withLock(() -> {
            Long simUserId = simulatorUser.requireSimulatorUserId();
            BankAccount account = requireSimulatorAccount(simUserId, accountId);
            requireAmount(amount);
            requireDate(date);
            requireMerchant(merchant);
            if (account.getAvailableBalance().compareTo(amount) < 0) {
                throw new InvalidTransactionException(
                        "Insufficient funds: balance "
                        + account.getAvailableBalance().toPlainString()
                        + " is less than " + amount.toPlainString());
            }

            BankAccount preImage = account;
            BankAccount updated = accounts.save(
                    account.withAvailableBalance(account.getAvailableBalance().subtract(amount)));
            Transaction tx;
            try {
                tx = transactions.save(new Transaction(
                        updated, merchant, category, amount,
                        Transaction.Type.EXPENSE, date));
            } catch (RuntimeException e) {
                compensate(preImage, "EXPENSE");
                throw e;
            }
            log.info("Simulator EXPENSE {} {} for account {}",
                    tx.getId(), amount, accountId);
            return new ExpenseResult(tx, updated.getAvailableBalance());
        });
    }

    /**
     * Creates one TRANSFER as two paired records (the model carries a
     * single account reference, so one record cannot represent both
     * sides): the outgoing leg on the source account and the incoming
     * leg on the destination account, both tagged with the same
     * transferRef. Money Overview excludes TRANSFER from income and
     * expenses, so neither leg affects those totals.
     */
    public TransferResult createTransfer(Long sourceAccountId, Long destinationAccountId,
                                         BigDecimal amount, LocalDate date) {
        return simulatorLock.withLock(() -> {
            Long simUserId = simulatorUser.requireSimulatorUserId();
            BankAccount source = requireSimulatorAccount(simUserId, sourceAccountId);
            BankAccount destination = requireSimulatorAccount(simUserId, destinationAccountId);
            requireAmount(amount);
            requireDate(date);
            if (sourceAccountId.equals(destinationAccountId)) {
                throw new InvalidTransactionException(
                        "Source and destination accounts must differ");
            }
            if (source.getAvailableBalance().compareTo(amount) < 0) {
                throw new InvalidTransactionException(
                        "Insufficient funds: balance "
                        + source.getAvailableBalance().toPlainString()
                        + " is less than " + amount.toPlainString());
            }

            BankAccount sourcePreImage = source;
            BankAccount destinationPreImage = destination;
            String transferRef = "TRF-" + UUID.randomUUID();

            // Both balances first (pre-images retained).
            BankAccount updatedSource = accounts.save(source.withAvailableBalance(
                    source.getAvailableBalance().subtract(amount)));
            BankAccount updatedDestination;
            try {
                updatedDestination = accounts.save(destination.withAvailableBalance(
                        destination.getAvailableBalance().add(amount)));
            } catch (RuntimeException e) {
                compensate(sourcePreImage, "TRANSFER source");
                throw e;
            }

            // Then both transaction legs; any failure rolls everything back.
            Transaction outgoing = null;
            Transaction incoming = null;
            try {
                outgoing = transactions.save(new Transaction(
                        updatedSource, "Transfer out", "Transfer", amount,
                        Transaction.Type.TRANSFER, date, transferRef));
                incoming = transactions.save(new Transaction(
                        updatedDestination, "Transfer in", "Transfer", amount,
                        Transaction.Type.TRANSFER, date, transferRef));
            } catch (RuntimeException failure) {
                rollbackTransfer(outgoing, incoming, sourcePreImage, destinationPreImage,
                        failure, transferRef);
            }
            log.info("Simulator TRANSFER {} {} from account {} to {} ({})",
                    transferRef, amount, sourceAccountId, destinationAccountId,
                    outgoing.getId() + "/" + incoming.getId());
            return new TransferResult(outgoing, incoming,
                    updatedSource.getAvailableBalance(),
                    updatedDestination.getAvailableBalance());
        });
    }

    // --- Validation (all rules pass before any file is modified) ---

    private BankAccount requireSimulatorAccount(Long simUserId, Long accountId) {
        if (accountId == null) {
            throw new InvalidTransactionException("accountId must not be null");
        }
        BankAccount account = accounts.findById(accountId);
        if (account == null) {
            throw new InvalidTransactionException(
                    "Account " + accountId + " does not exist");
        }
        if (!account.getUser().getId().equals(simUserId)) {
            throw new InvalidTransactionException(
                    "Account " + accountId + " does not belong to the simulator user");
        }
        if (!account.isConnected()) {
            throw new InvalidTransactionException(
                    "Account " + accountId + " is not connected");
        }
        if (account.getAvailableBalance() == null) {
            throw new InvalidTransactionException(
                    "Account " + accountId + " has no available balance");
        }
        return account;
    }

    private static void requireAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidTransactionException(
                    "amount must be strictly greater than zero");
        }
    }

    private static void requireDate(LocalDate date) {
        if (date == null) {
            throw new InvalidTransactionException("transactionDate must not be null");
        }
    }

    private static void requireMerchant(String merchant) {
        if (merchant == null || merchant.isBlank()) {
            throw new InvalidTransactionException("merchant must not be blank");
        }
    }

    // --- Compensation ---

    /**
     * Restores the pre-update account balance after a failed transaction
     * save. A compensation failure is surfaced loudly as a storage
     * error naming the affected ids — never swallowed.
     */
    private void compensate(BankAccount preImage, String operation) {
        try {
            accounts.save(preImage.withAvailableBalance(preImage.getAvailableBalance()));
        } catch (RuntimeException compensationFailure) {
            log.error("SIMULATOR INCONSISTENCY: {} compensation failed for account {}; "
                            + "the balance may not match the transaction history. "
                            + "Run simulator reset to recover.",
                    operation, preImage.getId(), compensationFailure);
            throw new FileStorageException(
                    "Simulator data is inconsistent (account " + preImage.getId()
                    + "); run simulator reset to recover",
                    "bank-accounts.txt", compensationFailure);
        }
    }

    /**
     * Full transfer rollback: delete every persisted leg, restore both
     * pre-image balances, then rethrow the original failure. A rollback
     * failure is reported as an explicit server error naming the
     * transferRef and account ids.
     */
    private void rollbackTransfer(Transaction outgoing, Transaction incoming,
                                  BankAccount sourcePreImage,
                                  BankAccount destinationPreImage,
                                  RuntimeException originalFailure,
                                  String transferRef) {
        try {
            if (outgoing != null) {
                transactions.deleteById(outgoing.getId());
            }
            if (incoming != null) {
                transactions.deleteById(incoming.getId());
            }
            accounts.save(sourcePreImage.withAvailableBalance(
                    sourcePreImage.getAvailableBalance()));
            accounts.save(destinationPreImage.withAvailableBalance(
                    destinationPreImage.getAvailableBalance()));
        } catch (RuntimeException rollbackFailure) {
            log.error("SIMULATOR INCONSISTENCY: transfer {} rollback failed "
                            + "(accounts {}, {}); a transfer leg or balance may remain. "
                            + "Run simulator reset to recover.",
                    transferRef, sourcePreImage.getId(), destinationPreImage.getId(),
                    rollbackFailure);
            throw new FileStorageException(
                    "Simulator transfer rollback failed for " + transferRef
                    + "; run simulator reset to recover",
                    "bank-accounts.txt", rollbackFailure);
        }
        throw originalFailure;
    }
}
