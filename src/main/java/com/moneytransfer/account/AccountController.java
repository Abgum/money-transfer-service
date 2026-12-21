package com.moneytransfer.account;

import java.util.UUID;

import com.moneytransfer.common.web.PageResponse;
import com.moneytransfer.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** URLs carry the account id, not the IBAN: URLs end up unmasked in proxy and access logs. */
@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts")
class AccountController {

    private final AccountService accountService;

    AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    @Operation(summary = "Lists the customer's own accounts, or every account for operations users")
    PageResponse<AccountResponse> list(
            Authentication authentication,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return accountService.list(CurrentUser.from(authentication), PageRequest.of(page, size));
    }

    @GetMapping("/{accountId}")
    @Operation(summary = "Account and balance")
    AccountResponse get(Authentication authentication, @PathVariable UUID accountId) {
        return accountService.get(CurrentUser.from(authentication), accountId);
    }

    @GetMapping("/{accountId}/entries")
    @Operation(summary = "Account statement (ledger entries), newest first")
    PageResponse<LedgerEntryResponse> entries(
            Authentication authentication,
            @PathVariable UUID accountId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return accountService.entries(CurrentUser.from(authentication), accountId, PageRequest.of(page, size));
    }
}
