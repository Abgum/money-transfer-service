package com.moneytransfer.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

import com.moneytransfer.audit.AuditAction;
import com.moneytransfer.audit.AuditOutcome;
import com.moneytransfer.audit.AuditService;
import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.security.CurrentUser;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class TransferServiceTest {

    private static final String KEY = "key-00000001";

    private final TransferExecutor executor = mock(TransferExecutor.class);
    private final AuditService audit = mock(AuditService.class);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final TransferService service =
            new TransferService(executor, mock(TransferRepository.class), audit, metrics);

    private final CurrentUser ayse = new CurrentUser("ayse", Set.of(CurrentUser.ROLE_CUSTOMER));

    @Test
    void rejectedTransferIsAuditedAfterItsTransactionEnds() {
        TransferRequest request = request("100", "dinner");
        when(executor.execute(ayse, KEY, request))
                .thenThrow(new BusinessException(ErrorCode.INSUFFICIENT_FUNDS, "Insufficient funds."));

        assertThatThrownBy(() -> service.transfer(ayse, KEY, request)).isInstanceOf(BusinessException.class);

        InOrder order = inOrder(executor, audit);
        order.verify(executor).execute(ayse, KEY, request);
        order.verify(audit).record(ayse, AuditAction.TRANSFER_CREATE, AuditOutcome.REJECTED,
                request.fromAccountId().toString(), "INSUFFICIENT_FUNDS");
        assertThat(metrics.counter("transfers", "outcome", "insufficient_funds").count()).isEqualTo(1);
    }

    @Test
    void successIsNotAuditedHereBecauseExecutorDoesItInTheSameTransaction() {
        TransferRequest request = request("100", null);
        when(executor.execute(ayse, KEY, request)).thenReturn(new TransferResult(null, false));

        service.transfer(ayse, KEY, request);

        verifyNoInteractions(audit);
        assertThat(metrics.counter("transfers", "outcome", "completed").count()).isEqualTo(1);
    }

    @Test
    void fingerprintIgnoresFormattingButNotContent() {
        UUID from = UUID.randomUUID();
        String base = request(from, "TR330006100519786457841326", "100", "dinner").fingerprint();

        assertThat(request(from, "tr33 0006 1005 1978 6457 8413 26", "100.00", "dinner").fingerprint()).isEqualTo(base);
        assertThat(request(from, "TR330006100519786457841326", "100.01", "dinner").fingerprint()).isNotEqualTo(base);
        assertThat(request(from, "TR330006100519786457841326", "100", "rent").fingerprint()).isNotEqualTo(base);
    }

    private static TransferRequest request(String amount, String description) {
        return request(UUID.randomUUID(), "TR330006100519786457841326", amount, description);
    }

    private static TransferRequest request(UUID from, String iban, String amount, String description) {
        return new TransferRequest(from, iban, new BigDecimal(amount), "TRY", description);
    }
}
