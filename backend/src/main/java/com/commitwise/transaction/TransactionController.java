package com.commitwise.transaction;

import com.commitwise.dto.TransactionDtos.TransactionDto;
import com.commitwise.user.CurrentUser;
import com.commitwise.user.UserNotAuthenticatedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Transaction history REST API. The user is resolved exclusively from the
 * X-User-Id header via CurrentUser — ownership never comes from the
 * request path or body, so one user can never read another's history.
 *
 * <p>The returned history spans ALL of the user's accounts: connected,
 * disconnected AND archived. Archival removes an account from the active
 * interface, never its historical records.</p>
 */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionFileStore transactions;
    private final CurrentUser currentUser;

    public TransactionController(
            TransactionFileStore transactions,
            CurrentUser currentUser) {
        this.transactions = transactions;
        this.currentUser = currentUser;
    }

    /**
     * The authenticated user's complete transaction history, newest date
     * first (same-date entries ordered by id, newest id first). Each DTO
     * carries only model-supported fields plus the bank's id, name and
     * masked account number.
     */
    @GetMapping
    public ResponseEntity<TransactionDto[]> list(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUserId();
        Transaction[] result = transactions.findByUserIdOrderByDateDesc(userId);
        TransactionDto[] dtos = new TransactionDto[result.length];
        for (int i = 0; i < result.length; i++) {
            dtos[i] = TransactionDto.from(result[i]);
        }
        return ResponseEntity.ok(dtos);
    }

    private Long requireUserId() {
        try {
            return currentUser.requireUserId();
        } catch (UserNotAuthenticatedException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
