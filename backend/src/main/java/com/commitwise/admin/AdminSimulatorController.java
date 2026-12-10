package com.commitwise.admin;

import com.commitwise.dto.BankAccountDtos.BankAccountDto;
import com.commitwise.dto.SimulatorDtos.AccountStateDto;
import com.commitwise.dto.SimulatorDtos.ResetDto;
import com.commitwise.dto.SimulatorDtos.PresetResultDto;
import com.commitwise.dto.SimulatorDtos.SimulatedAccountDto;
import com.commitwise.dto.SimulatorDtos.SimulatedAccountRequest;
import com.commitwise.dto.SimulatorDtos.SimulatorStatusDto;
import com.commitwise.dto.SimulatorDtos.SimulatorTransactionDto;
import com.commitwise.dto.SimulatorDtos.SimulatedTransactionDto;
import com.commitwise.dto.SimulatorDtos.SimulatedTransactionRequest;
import com.commitwise.dto.SimulatorDtos.SimulatedTransferDto;
import com.commitwise.bank.BankAccount;
import com.commitwise.bank.BankAccountFileStore;
import com.commitwise.bank.BankAccountService;
import com.commitwise.bank.InvalidBankAccountException;
import com.commitwise.commitment.CommitmentFileStore;
import com.commitwise.exception.InvalidTransactionException;
import com.commitwise.salary.SalaryDetection;
import com.commitwise.salary.SalaryDetection.Status;
import com.commitwise.salary.SalaryDetectionFileStore;
import com.commitwise.transaction.Transaction;
import com.commitwise.transaction.TransactionService;
import com.commitwise.transaction.TransactionFileStore;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Admin Simulator REST API. Every endpoint requires a valid X-Admin-Key
 * (constant-time comparison; fail-closed 503 when unconfigured), and
 * resolves the simulator user SERVER-SIDE — no request ever accepts a
 * target user id. All writes run under the shared simulator lock, so a
 * reset can never race a simulator transaction.
 */
@RestController
@RequestMapping("/api/admin/simulator")
public class AdminSimulatorController {

    private final AdminKeyGuard adminKey;
    private final SimulatorUserService simulatorUser;
    private final SimulatorResetService resetService;
    private final BankAccountService bankAccountService;
    private final BankAccountFileStore bankAccounts;
    private final TransactionService transactionService;
    private final TransactionFileStore transactions;
    private final CommitmentFileStore commitments;
    private final SalaryDetectionFileStore salaryDetections;
    private final ScenarioPresetService presetService;

    public AdminSimulatorController(
            AdminKeyGuard adminKey,
            SimulatorUserService simulatorUser,
            SimulatorResetService resetService,
            BankAccountService bankAccountService,
            BankAccountFileStore bankAccounts,
            TransactionService transactionService,
            TransactionFileStore transactions,
            CommitmentFileStore commitments,
            com.commitwise.salary.SalaryDetectionFileStore salaryDetections,
            ScenarioPresetService presetService) {
        this.adminKey = adminKey;
        this.simulatorUser = simulatorUser;
        this.resetService = resetService;
        this.bankAccountService = bankAccountService;
        this.bankAccounts = bankAccounts;
        this.transactionService = transactionService;
        this.transactions = transactions;
        this.commitments = commitments;
        this.salaryDetections = salaryDetections;
        this.presetService = presetService;
    }

    @GetMapping("/status")
    public ResponseEntity<SimulatorStatusDto> status(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader) {
        adminKey.requireAdmin(adminKeyHeader);
        Long simUserId = simulatorUser.requireSimulatorUserId();
        BankAccount[] accounts = bankAccounts.findByUserId(simUserId);
        int connected = 0;
        for (int i = 0; i < accounts.length; i++) {
            if (accounts[i].isConnected()) {
                connected++;
            }
        }
        Transaction[] txs = transactions.findByUserIdOrderByDateDesc(simUserId);
        int txCount = 0;
        for (int i = 0; i < txs.length; i++) {
            if (txs[i].getBankAccount().getUser().getId().equals(simUserId)) {
                txCount++;
            }
        }
        int commitmentCount = commitments.findByUserIdOrderByNextDueDateAsc(simUserId).length;
        SalaryDetection[] pending = salaryDetections
                .findByUserAndStatusOrderByDateDesc(simUserId, Status.PENDING_CONFIRMATION);
        SalaryDetection[] confirmed = salaryDetections
                .findByUserAndStatusOrderByDateDesc(simUserId, Status.CONFIRMED);
        return ResponseEntity.ok(new SimulatorStatusDto(
                true, simUserId, adminKey.isConfigured(), connected,
                txCount, commitmentCount, pending.length, confirmed.length));
    }

    /**
     * The Simulator User's ACTIVE (non-archived) account records — the
     * Admin panel's account list. Necessary because no other endpoint
     * serves this: the normal Accounts API is user-scoped by header (a
     * client-supplied simulator id would be exactly the pattern the
     * simulator forbids), and /status returns only aggregate counts.
     * Disconnected accounts are included (they remain part of the
     * active interface); archived ones are excluded. Masked numbers
     * only — never the fingerprint or full number. Resolves the
     * simulator user server-side; requires the admin key.
     */
    @GetMapping("/accounts")
    public ResponseEntity<SimulatedAccountDto[]> listAccounts(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader) {
        adminKey.requireAdmin(adminKeyHeader);
        Long simUserId = simulatorUser.requireSimulatorUserId();
        BankAccount[] accounts = bankAccounts.findByUserId(simUserId);
        SimulatedAccountDto[] dtos = new SimulatedAccountDto[accounts.length];
        for (int i = 0; i < accounts.length; i++) {
            dtos[i] = SimulatedAccountDto.from(accounts[i]);
        }
        return ResponseEntity.ok(dtos);
    }

    @PostMapping("/accounts")
    public ResponseEntity<SimulatedAccountDto> createAccount(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader,
            @RequestBody SimulatedAccountRequest request) {
        adminKey.requireAdmin(adminKeyHeader);
        Long simUserId = simulatorUser.requireSimulatorUserId();
        // Reuses the user-facing connect pipeline: validation, HMAC
        // fingerprint, masking, duplicate detection — identical rules.
        BankAccount created = bankAccountService.connect(
                simUserId,
                request.bankName(),
                request.accountHolderName(),
                request.accountNumber(),
                request.accountType(),
                request.openingBalance());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(SimulatedAccountDto.from(created));
    }

    @PostMapping("/accounts/{id}/disconnect")
    public ResponseEntity<AccountStateDto> disconnect(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader,
            @PathVariable Long id) {
        adminKey.requireAdmin(adminKeyHeader);
        Long simUserId = simulatorUser.requireSimulatorUserId();
        requireSimulatorAccount(simUserId, id);
        BankAccount updated = bankAccountService.disconnect(simUserId, id);
        return ResponseEntity.ok(new AccountStateDto(updated.getId(), updated.isConnected()));
    }

    @PostMapping("/accounts/{id}/reconnect")
    public ResponseEntity<AccountStateDto> reconnect(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader,
            @PathVariable Long id) {
        adminKey.requireAdmin(adminKeyHeader);
        Long simUserId = simulatorUser.requireSimulatorUserId();
        requireSimulatorAccount(simUserId, id);
        BankAccount updated = bankAccountService.reconnect(simUserId, id);
        return ResponseEntity.ok(new AccountStateDto(updated.getId(), updated.isConnected()));
    }

    /**
     * The Simulator User's transactions, newest first — the admin
     * Transaction Simulator's history list. Admin-key guarded, simulator
     * user resolved server-side. See SimulatorTransactionDto for the
     * transferRef grouping field.
     */
    @GetMapping("/transactions")
    public ResponseEntity<SimulatorTransactionDto[]> listTransactions(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader) {
        adminKey.requireAdmin(adminKeyHeader);
        Long simUserId = simulatorUser.requireSimulatorUserId();
        Transaction[] txs = transactions.findByUserIdOrderByDateDesc(simUserId);
        SimulatorTransactionDto[] dtos = new SimulatorTransactionDto[txs.length];
        for (int i = 0; i < txs.length; i++) {
            dtos[i] = SimulatorTransactionDto.from(txs[i]);
        }
        return ResponseEntity.ok(dtos);
    }

    @PostMapping("/transactions")
    public ResponseEntity<Object> createTransaction(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader,
            @RequestBody SimulatedTransactionRequest request) {
        adminKey.requireAdmin(adminKeyHeader);
        String type = request.type() == null ? "" : request.type().trim().toUpperCase();
        switch (type) {
            case "INCOME" -> {
                var result = transactionService.createIncome(
                        request.accountId(), request.merchant(), request.category(),
                        request.amount(), request.transactionDate());
                return ResponseEntity.status(HttpStatus.CREATED)
                        .body(SimulatedTransactionDto.from(result.transaction(),
                                result.newBalance()));
            }
            case "EXPENSE" -> {
                var result = transactionService.createExpense(
                        request.accountId(), request.merchant(), request.category(),
                        request.amount(), request.transactionDate());
                return ResponseEntity.status(HttpStatus.CREATED)
                        .body(SimulatedTransactionDto.from(result.transaction(),
                                result.newBalance()));
            }
            case "TRANSFER" -> {
                var result = transactionService.createTransfer(
                        request.accountId(), request.destinationAccountId(),
                        request.amount(), request.transactionDate());
                return ResponseEntity.status(HttpStatus.CREATED)
                        .body(new SimulatedTransferDto(
                                SimulatedTransactionDto.from(result.outgoing(),
                                        result.sourceBalance()),
                                SimulatedTransactionDto.from(result.incoming(),
                                        result.destinationBalance()),
                                result.sourceBalance(), result.destinationBalance()));
            }
            default -> throw new InvalidTransactionException(
                    "type must be INCOME, EXPENSE or TRANSFER (got '" + type + "')");
        }
    }

    /**
     * Explicit admin reset: clears ALL of the Simulator User's
     * financial records and leaves the simulator EMPTY — no preset is
     * applied. Runs under the simulator lock; the EMPTY initialization
     * marker is persisted only after every deletion stage succeeded,
     * so auto-init will never rebuild data over the deliberately
     * emptied simulator. The Simulator User identity, other users'
     * records and the fingerprint key are untouched. Apply a scenario
     * preset afterwards only via its explicit admin action.
     */
    @PostMapping("/reset")
    public ResponseEntity<ResetDto> reset(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader) {
        adminKey.requireAdmin(adminKeyHeader);
        return ResponseEntity.ok(ResetDto.from(resetService.resetAndMarkEmpty()));
    }

    /**
     * Applies one of the five fixed server-owned scenario presets to the
     * Simulator User: reset-first, then a coherent set of accounts,
     * transactions, confirmed salary sources, confirmed commitments and
     * settings — all defined in Java with dates relative to the engine's
     * clock. The client only sends the preset name; never a user id or
     * any record data. The Java financial engine calculates every
     * resulting figure through the normal read APIs.
     */
    @PostMapping("/presets")
    public ResponseEntity<PresetResultDto> applyPreset(
            @RequestHeader(value = "X-Admin-Key", required = false) String adminKeyHeader,
            @RequestBody PresetRequest request) {
        adminKey.requireAdmin(adminKeyHeader);
        ScenarioPresetService.PresetResult result = presetService.apply(request.preset());
        return ResponseEntity.ok(new PresetResultDto(
                request.preset() == null ? "" : request.preset().trim().toUpperCase(),
                result.success(),
                result.failedStage(),
                result.accountsCreated(),
                result.transactionsCreated(),
                result.salaryDetectionsCreated(),
                result.salaryRecordsConfirmed(),
                result.commitmentRecordsConfirmed(),
                result.settingsSaved(),
                result.message()));
    }

    /** The only client input: the preset name. */
    public record PresetRequest(String preset) {
    }

    /** Owned, non-archived simulator account lookup (404 semantics). */
    private void requireSimulatorAccount(Long simUserId, Long accountId) {
        BankAccount account = bankAccounts.findById(accountId);
        if (account == null || account.isArchived()
                || !account.getUser().getId().equals(simUserId)) {
            throw new InvalidBankAccountException(
                    "Simulator account " + accountId + " not found");
        }
    }
}
