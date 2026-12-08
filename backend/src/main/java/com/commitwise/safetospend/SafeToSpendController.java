package com.commitwise.safetospend;

import com.commitwise.dto.SafeToSpendDtos.DssDto;
import com.commitwise.dto.SafeToSpendDtos.EarliestSafeDateDto;
import com.commitwise.dto.SafeToSpendDtos.EarliestSafeDateRequest;
import com.commitwise.dto.SafeToSpendDtos.PurchaseCheckDto;
import com.commitwise.dto.SafeToSpendDtos.PurchaseCheckRequest;
import com.commitwise.user.CurrentUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * REST layer for the Safe to Spend engine. Auth-only responsibility: the
 * user id comes exclusively from CurrentUser (never the body); every
 * calculation and validation lives in SafeToSpendService and its
 * calculators. No financial data is modified by any endpoint.
 */
@RestController
@RequestMapping("/api/safetospend")
public class SafeToSpendController {

    private final SafeToSpendService service;
    private final CurrentUser currentUser;

    public SafeToSpendController(SafeToSpendService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    /** Formula 1: the current Daily Safe to Spend with its breakdown. */
    @GetMapping
    public ResponseEntity<DssDto> currentDss(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        return ResponseEntity.ok(DssDto.from(service.getCurrentDss(userId)));
    }

    /** Formula 2: purchase safety margin and verdict. */
    @PostMapping("/purchase-check")
    public ResponseEntity<PurchaseCheckDto> purchaseCheck(
            @RequestBody PurchaseCheckRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        BigDecimal amount = request == null ? null : request.amount();
        LocalDate purchaseDate = request == null ? null : request.purchaseDate();
        return ResponseEntity.ok(PurchaseCheckDto.from(
                service.checkPurchase(userId, amount, purchaseDate)));
    }

    /** Formula 3: the earliest safe purchase date within 30 days. */
    @PostMapping("/earliest-safe-date")
    public ResponseEntity<EarliestSafeDateDto> earliestSafeDate(
            @RequestBody EarliestSafeDateRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUser(userHeader);
        BigDecimal amount = request == null ? null : request.amount();
        return ResponseEntity.ok(EarliestSafeDateDto.from(
                service.findEarliestSafeDate(userId, amount)));
    }

    private Long requireUser(String userHeader) {
        try {
            return currentUser.requireUserId();
        } catch (com.commitwise.user.UserNotAuthenticatedException e) {
            throw new ResponseStatusException(
                    org.springframework.http.HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
