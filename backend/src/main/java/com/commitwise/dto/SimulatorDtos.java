package com.commitwise.dto;

import com.commitwise.admin.SimulatorResetService.ResetResult;
import com.commitwise.bank.BankAccount;
import com.commitwise.transaction.Transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * API request/response shapes for the admin simulator endpoints. Only
 * masked account numbers are ever serialized; internal models, the
 * fingerprint and the admin key never appear.
 */
public final class SimulatorDtos {

    private SimulatorDtos() {
    }

    // --- Status ---

    public record SimulatorStatusDto(
            boolean simulatorUserExists,
            Long simulatorUserId,
            boolean adminKeyConfigured,
            int connectedAccounts,
            int transactions,
            int commitments,
            int pendingIncomeDetections,
            int confirmedIncomeDetections) {
    }

    // --- Account creation (mirrors the user-facing connect request) ---

    public record SimulatedAccountRequest(
            String bankName,
            String accountHolderName,
            String accountNumber,
            String accountType,
            BigDecimal openingBalance) {
    }

    public record SimulatedAccountDto(
            Long id,
            String bankName,
            String accountHolderName,
            String maskedAccountNumber,
            String accountType,
            BigDecimal availableBalance,
            boolean connected) {

        public static SimulatedAccountDto from(BankAccount a) {
            return new SimulatedAccountDto(
                    a.getId(),
                    a.getBankName(),
                    a.getAccountHolderName(),
                    a.getMaskedAccountNumber(),
                    a.getAccountType(),
                    a.getAvailableBalance(),
                    a.isConnected());
        }
    }

    public record AccountStateDto(
            Long id,
            boolean connected) {
    }

    // --- Transactions ---

    /**
     * The Simulator User's transaction history for the admin history
     * list. Necessary for the same reason as /accounts: the normal
     * Transactions API is scoped by a client-supplied X-User-Id, which
     * the simulator forbids for admin access. Includes transferRef so
     * the two legs of one transfer can be grouped reliably (never by
     * guessing merchant/amount/date). Masked account numbers only.
     */
    public record SimulatorTransactionDto(
            Long id,
            String merchant,
            String category,
            BigDecimal amount,
            String type,
            LocalDate transactionDate,
            Long bankAccountId,
            String bankName,
            String maskedAccountNumber,
            String transferRef) {

        public static SimulatorTransactionDto from(Transaction tx) {
            return new SimulatorTransactionDto(
                    tx.getId(),
                    tx.getMerchant(),
                    tx.getCategory(),
                    tx.getAmount(),
                    tx.getType().name(),
                    tx.getTransactionDate(),
                    tx.getBankAccount().getId(),
                    tx.getBankAccount().getBankName(),
                    tx.getBankAccount().getMaskedAccountNumber(),
                    tx.getTransferRef());
        }
    }

    public record SimulatedTransactionRequest(
            String type,
            Long accountId,
            Long destinationAccountId,
            String merchant,
            String category,
            BigDecimal amount,
            LocalDate transactionDate) {
    }

    public record SimulatedTransactionDto(
            Long id,
            String merchant,
            String category,
            BigDecimal amount,
            String type,
            LocalDate transactionDate,
            Long bankAccountId,
            String bankName,
            String maskedAccountNumber,
            String transferRef,
            BigDecimal resultingBalance) {

        public static SimulatedTransactionDto from(Transaction tx, BigDecimal balance) {
            return new SimulatedTransactionDto(
                    tx.getId(),
                    tx.getMerchant(),
                    tx.getCategory(),
                    tx.getAmount(),
                    tx.getType().name(),
                    tx.getTransactionDate(),
                    tx.getBankAccount().getId(),
                    tx.getBankAccount().getBankName(),
                    tx.getBankAccount().getMaskedAccountNumber(),
                    tx.getTransferRef(),
                    balance);
        }
    }

    /** TRANSFER response: both legs plus both resulting balances. */
    public record SimulatedTransferDto(
            SimulatedTransactionDto outgoing,
            SimulatedTransactionDto incoming,
            BigDecimal sourceBalance,
            BigDecimal destinationBalance) {
    }

    // --- Reset ---

    public record ResetDto(
            int salaryDetectionsDeleted,
            int commitmentDetectionsDeleted,
            int commitmentsDeleted,
            int transactionsDeleted,
            int bankAccountsDeleted,
            boolean settingsDeleted,
            boolean reinitialized,
            String rebuildStage,
            String message) {

        public static ResetDto from(ResetResult r) {
            return new ResetDto(
                    r.salaryDetectionsDeleted(),
                    r.commitmentDetectionsDeleted(),
                    r.commitmentsDeleted(),
                    r.transactionsDeleted(),
                    r.bankAccountsDeleted(),
                    r.settingsDeleted(),
                    false, null,
                    "Simulator data cleared. The simulator user is kept; "
                    + "other users' records were not touched.");
        }

        /** Full reset-with-rebuild outcome: the default dataset is
         *  recreated after the clear. */
        public static ResetDto from(ResetResult r,
                                    com.commitwise.admin.ScenarioPresetService.PresetResult rebuilt) {
            boolean ok = rebuilt.success();
            String stage = rebuilt.failedStage();
            String message = ok
                    ? "Simulator data cleared and the default dataset was "
                    + "rebuilt (" + rebuilt.accountsCreated() + " accounts, "
                    + rebuilt.transactionsCreated() + " transactions, "
                    + rebuilt.salaryRecordsConfirmed() + " confirmed salary records, "
                    + rebuilt.commitmentRecordsConfirmed() + " commitments). "
                    + "The simulator user is kept; other users' records "
                    + "were not touched."
                    : "Simulator data cleared, but rebuilding the default "
                    + "dataset failed at stage '" + stage + "'. "
                    + "Re-run the reset to retry the rebuild. Other users' "
                    + "records were not touched.";
            return new ResetDto(
                    r.salaryDetectionsDeleted(),
                    r.commitmentDetectionsDeleted(),
                    r.commitmentsDeleted(),
                    r.transactionsDeleted(),
                    r.bankAccountsDeleted(),
                    r.settingsDeleted(),
                    ok,
                    stage,
                    message);
        }
    }

    // --- Scenario presets ---

    /** The five server-owned presets. The client may only send this name. */
    public enum PresetId {
        HEALTHY_FINANCES,
        LOW_BALANCE_BEFORE_PAYDAY,
        MULTIPLE_INCOME_SOURCES,
        COMMITMENT_PRESSURE,
        CLUSTERED_REPAYMENT_DATES
    }

    /**
     * Honest preset application result: per-stage counts, and — on
     * failure — the exact stage that failed plus completed-so-far
     * counts. Presets are reset-first, so a partial application is
     * recovered by running Reset Simulator then reapplying.
     */
    public record PresetResultDto(
            String preset,
            boolean success,
            String failedStage,
            int accountsCreated,
            int transactionsCreated,
            int salaryDetectionsCreated,
            int salaryRecordsConfirmed,
            int commitmentRecordsConfirmed,
            boolean settingsSaved,
            String message) {
    }
}
