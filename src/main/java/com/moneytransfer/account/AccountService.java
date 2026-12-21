package com.moneytransfer.account;

import java.util.UUID;

import com.moneytransfer.audit.AuditAction;
import com.moneytransfer.audit.AuditOutcome;
import com.moneytransfer.audit.AuditService;
import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.common.web.PageResponse;
import com.moneytransfer.ledger.LedgerEntryRepository;
import com.moneytransfer.security.CurrentUser;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * Customers see only their own accounts, operations users see all of them. The check lives here because
 * URL rules can answer "which role" but not "which record".
 */
@Service
public class AccountService {

    private final AccountRepository accounts;
    private final LedgerEntryRepository entries;
    private final AuditService audit;

    AccountService(AccountRepository accounts, LedgerEntryRepository entries, AuditService audit) {
        this.accounts = accounts;
        this.entries = entries;
        this.audit = audit;
    }

    public PageResponse<AccountResponse> list(CurrentUser user, PageRequest page) {
        audit.record(user, AuditAction.ACCOUNT_LIST, AuditOutcome.SUCCESS, null, null);
        if (user.isOperation()) {
            return PageResponse.of(
                    accounts.findByType(AccountType.CUSTOMER, page.withSort(Sort.by("iban"))), AccountResponse::from);
        }
        // A customer has a handful of accounts; paging is not needed.
        return PageResponse.of(new PageImpl<>(accounts.findByOwnerSubjectOrderByIban(user.subject())),
                AccountResponse::from);
    }

    public AccountResponse get(CurrentUser user, UUID accountId) {
        Account account = findVisible(user, accountId, AuditAction.ACCOUNT_VIEW);
        audit.record(user, AuditAction.ACCOUNT_VIEW, AuditOutcome.SUCCESS, accountId.toString(), null);
        return AccountResponse.from(account);
    }

    public PageResponse<LedgerEntryResponse> entries(CurrentUser user, UUID accountId, PageRequest page) {
        findVisible(user, accountId, AuditAction.ACCOUNT_ENTRIES_VIEW);
        audit.record(user, AuditAction.ACCOUNT_ENTRIES_VIEW, AuditOutcome.SUCCESS, accountId.toString(), null);
        return PageResponse.of(entries.findByAccountIdOrderByIdDesc(accountId, page), LedgerEntryResponse::from);
    }

    private Account findVisible(CurrentUser user, UUID accountId, AuditAction action) {
        Account account = accounts.findWithOwnerById(accountId).orElseThrow(AccountService::notFound);
        if (!user.isOperation() && !account.isOwnedBy(user.subject())) {
            audit.record(user, action, AuditOutcome.DENIED, accountId.toString(), null);
            // 404 rather than 403: we do not even reveal that someone else's account exists.
            throw notFound();
        }
        return account;
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found.");
    }
}
