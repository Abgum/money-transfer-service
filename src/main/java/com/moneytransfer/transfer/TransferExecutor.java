package com.moneytransfer.transfer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.moneytransfer.account.Account;
import com.moneytransfer.account.AccountRepository;
import com.moneytransfer.audit.AuditAction;
import com.moneytransfer.audit.AuditOutcome;
import com.moneytransfer.audit.AuditService;
import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.ledger.LedgerEntryRepository;
import com.moneytransfer.outbox.OutboxService;
import com.moneytransfer.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database part of a transfer. The key, the transfer, both ledger entries, the balances, the outbox event and
 * the audit record share one transaction: either all of them are written or none.
 *
 * <p>It has to be a separate class from TransferService: @Transactional works through a proxy, and a call from
 * within the same class bypasses that proxy, so no transaction would be opened.
 */
@Component
class TransferExecutor {

    private final AccountRepository accounts;
    private final TransferRepository transfers;
    private final LedgerEntryRepository ledger;
    private final IdempotencyStore idempotency;
    private final OutboxService outbox;
    private final AuditService audit;

    TransferExecutor(AccountRepository accounts, TransferRepository transfers, LedgerEntryRepository ledger,
                     IdempotencyStore idempotency, OutboxService outbox, AuditService audit) {
        this.accounts = accounts;
        this.transfers = transfers;
        this.ledger = ledger;
        this.idempotency = idempotency;
        this.outbox = outbox;
        this.audit = audit;
    }

    /**
     * READ COMMITTED is enough because correctness comes from the row lock, not from the isolation level: whoever
     * holds the lock reads the latest committed balance, and nobody else can change the row until they commit.
     * Under REPEATABLE READ, a transaction waiting for the lock would fail with "could not serialize access".
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransferResult execute(CurrentUser user, String idempotencyKey, TransferRequest request) {
        UUID transferId = UUID.randomUUID();

        Optional<UUID> alreadyProcessed =
                idempotency.claim(user.subject(), idempotencyKey, request.fingerprint(), transferId);
        if (alreadyProcessed.isPresent()) {
            return replay(user, alreadyProcessed.get());
        }

        UUID toAccountId = accounts.findIdByIban(request.toIban())
                .orElseThrow(() -> new BusinessException(ErrorCode.RECIPIENT_NOT_FOUND, "Recipient account not found."));
        if (toAccountId.equals(request.fromAccountId())) {
            throw new BusinessException(ErrorCode.SAME_ACCOUNT, "Sender and recipient accounts must be different.");
        }

        // Checks come after the lock: if we checked first and locked later, the balance could change in between.
        Map<UUID, Account> locked = accounts.findAllForUpdate(List.of(request.fromAccountId(), toAccountId)).stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
        Account from = locked.get(request.fromAccountId());
        Account to = locked.get(toAccountId);
        verify(user, request, from, to);

        Transfer transfer = transfers.save(new Transfer(transferId, from, to, request.normalizedAmount(),
                request.description(), user.subject()));
        ledger.save(from.debit(transfer));
        ledger.save(to.credit(transfer));

        TransferCompletedEvent event = TransferCompletedEvent.of(transfer);
        outbox.append(event.eventId(), TransferCompletedEvent.TOPIC, event.senderCustomerId().toString(), event);

        audit.record(user, AuditAction.TRANSFER_CREATE, AuditOutcome.SUCCESS, transferId.toString(),
                "%s %s".formatted(transfer.getAmount(), transfer.getCurrency()));
        return new TransferResult(TransferResponse.from(transfer), false);
    }

    private TransferResult replay(CurrentUser user, UUID transferId) {
        Transfer original = transfers.findWithAccountsById(transferId).orElseThrow();
        audit.record(user, AuditAction.TRANSFER_REPLAY, AuditOutcome.SUCCESS, transferId.toString(), null);
        return new TransferResult(TransferResponse.from(original), true);
    }

    private static void verify(CurrentUser user, TransferRequest request, Account from, Account to) {
        if (from == null || !from.isOwnedBy(user.subject())) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, "Account not found.");
        }
        if (!from.isActive() || !to.isActive()) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE, "One of the accounts is not active.");
        }
        if (!from.getCurrency().equals(request.currency()) || !to.getCurrency().equals(request.currency())) {
            throw new BusinessException(ErrorCode.CURRENCY_MISMATCH, "The account currency does not match the request.");
        }
    }
}
