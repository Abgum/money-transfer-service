package com.moneytransfer.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.moneytransfer.common.privacy.PiiMasker;

public record TransferResponse(UUID id, UUID fromAccountId, String toIban, BigDecimal amount, String currency,
                               String description, Instant createdAt) {

    static TransferResponse from(Transfer transfer) {
        return new TransferResponse(transfer.getId(), transfer.getFromAccount().getId(),
                PiiMasker.mask(transfer.getToAccount().getIban()), transfer.getAmount(), transfer.getCurrency(),
                transfer.getDescription(), transfer.getCreatedAt());
    }
}
