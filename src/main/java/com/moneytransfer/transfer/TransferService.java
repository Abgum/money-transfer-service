package com.moneytransfer.transfer;

import java.util.Locale;
import java.util.UUID;

import com.moneytransfer.audit.AuditAction;
import com.moneytransfer.audit.AuditOutcome;
import com.moneytransfer.audit.AuditService;
import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.security.CurrentUser;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

/** The flow around the transaction: execute, record a rejection, count. */
@Service
public class TransferService {

    private final TransferExecutor executor;
    private final TransferRepository transfers;
    private final AuditService audit;
    private final MeterRegistry metrics;

    TransferService(TransferExecutor executor, TransferRepository transfers, AuditService audit,
                    MeterRegistry metrics) {
        this.executor = executor;
        this.transfers = transfers;
        this.audit = audit;
        this.metrics = metrics;
    }

    /**
     * Deliberately not @Transactional. A rejection recorded inside the transfer transaction would be rolled back with it.
     * REQUIRES_NEW is no solution either: it asks the pool for a second connection while the first one and the account
     * locks are still held; under load, everyone waiting for a second one locks up the pool. Here the first has ended.
     */
    public TransferResult transfer(CurrentUser user, String idempotencyKey, TransferRequest request) {
        try {
            TransferResult result = executor.execute(user, idempotencyKey, request);
            count(result.replayed() ? "replayed" : "completed");
            return result;
        } catch (BusinessException ex) {
            audit.record(user, AuditAction.TRANSFER_CREATE, AuditOutcome.REJECTED,
                    request.fromAccountId().toString(), ex.code().name());
            count(ex.code().name().toLowerCase(Locale.ROOT));
            throw ex;
        }
    }

    public TransferResponse get(CurrentUser user, UUID transferId) {
        Transfer transfer = transfers.findWithAccountsById(transferId).orElseThrow(TransferService::notFound);
        if (!user.isOperation() && !transfer.involves(user.subject())) {
            audit.record(user, AuditAction.TRANSFER_VIEW, AuditOutcome.DENIED, transferId.toString(), null);
            throw notFound();
        }
        audit.record(user, AuditAction.TRANSFER_VIEW, AuditOutcome.SUCCESS, transferId.toString(), null);
        return TransferResponse.from(transfer);
    }

    private void count(String outcome) {
        metrics.counter("transfers", "outcome", outcome).increment();
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.TRANSFER_NOT_FOUND, "Transfer not found.");
    }
}
