package com.commitwise.money;

import com.commitwise.dto.MoneyOverviewDtos.MoneyOverviewDto;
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
 * Money Overview aggregation REST API. The user is resolved exclusively
 * from the X-User-Id header via CurrentUser — ownership never comes from
 * the request path or body. The aggregation spans the user's FULL
 * transaction history (archived and disconnected accounts included),
 * excludes TRANSFER records, and never touches persistence.
 */
@RestController
@RequestMapping("/api/money")
public class MoneyOverviewController {

    private final MoneyOverviewService overviewService;
    private final CurrentUser currentUser;

    public MoneyOverviewController(
            MoneyOverviewService overviewService,
            CurrentUser currentUser) {
        this.overviewService = overviewService;
        this.currentUser = currentUser;
    }

    /**
     * Summary (income/expenses/net/count), monthly cash flow and
     * spending-by-category — all from actual transactions only.
     */
    @GetMapping("/overview")
    public ResponseEntity<MoneyOverviewDto> overview(
            @RequestHeader(value = "X-User-Id", required = false) String userHeader) {
        Long userId = requireUserId();
        return ResponseEntity.ok(MoneyOverviewDto.from(overviewService.overview(userId)));
    }

    private Long requireUserId() {
        try {
            return currentUser.requireUserId();
        } catch (UserNotAuthenticatedException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
