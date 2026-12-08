package com.commitwise.bank;

import com.commitwise.dto.BankAccountDtos.BankAccountDto;
import com.commitwise.dto.BankAccountDtos.ConnectRequest;
import com.commitwise.user.CurrentUser;
import com.commitwise.user.UserNotAuthenticatedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bank account lifecycle REST API. Every endpoint resolves the user from
 * the X-User-Id header (CurrentUser) — user identity never comes from the
 * request body. The full account number exists only inside the connect
 * request; responses carry the masked value only.
 */
@RestController
@RequestMapping("/api/bank-accounts")
public class BankAccountController {

    private final BankAccountService accountService;
    private final CurrentUser currentUser;

    public BankAccountController(
            BankAccountService accountService,
            CurrentUser currentUser) {
        this.accountService = accountService;
        this.currentUser = currentUser;
    }

    /** The user's accounts, newest first. */
    @GetMapping
    public ResponseEntity<BankAccountDto[]> list() {
        Long userId = requireUserId();
        BankAccount[] accounts = accountService.list(userId);
        BankAccountDto[] result = new BankAccountDto[accounts.length];
        for (int i = 0; i < accounts.length; i++) {
            result[i] = BankAccountDto.from(accounts[i]);
        }
        return ResponseEntity.ok(result);
    }

    /**
     * Connects a mock bank account. The submitted account number is used
     * only for masking/fingerprinting inside this request and is never
     * persisted or returned. openingBalance is manually entered demo
     * data, not bank-verified.
     */
    @PostMapping
    public ResponseEntity<BankAccountDto> connect(@RequestBody ConnectRequest request) {
        Long userId = requireUserId();
        BankAccount created = accountService.connect(userId,
                request.bankName(), request.accountHolderName(), request.accountNumber(),
                request.accountType(), request.openingBalance());
        return ResponseEntity.status(HttpStatus.CREATED).body(BankAccountDto.from(created));
    }

    /** Disconnects: record retained, excluded from Safe to Spend. */
    @PostMapping("/{id}/disconnect")
    public ResponseEntity<BankAccountDto> disconnect(@PathVariable Long id) {
        Long userId = requireUserId();
        return ResponseEntity.ok(BankAccountDto.from(accountService.disconnect(userId, id)));
    }

    /** Reconnects the existing account record. */
    @PostMapping("/{id}/reconnect")
    public ResponseEntity<BankAccountDto> reconnect(@PathVariable Long id) {
        Long userId = requireUserId();
        return ResponseEntity.ok(BankAccountDto.from(accountService.reconnect(userId, id)));
    }

    /** Permanently removes the account when no records reference it. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> remove(@PathVariable Long id) {
        Long userId = requireUserId();
        accountService.remove(userId, id);
        return ResponseEntity.noContent().build();
    }

    private Long requireUserId() {
        try {
            return currentUser.requireUserId();
        } catch (UserNotAuthenticatedException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
