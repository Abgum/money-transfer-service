package com.moneytransfer.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * The event sent to Kafka. It carries no IBAN, name, phone or email: Kafka messages are hard to delete and read by
 * many systems, which matters for data protection. The consumer looks up contact details by customerId.
 */
public record TransferCompletedEvent(
        UUID eventId,
        UUID transferId,
        UUID senderCustomerId,
        UUID recipientCustomerId,
        BigDecimal amount,
        String currency,
        Instant occurredAt) {

    public static final String TOPIC = "transfer.completed";

    static TransferCompletedEvent of(Transfer transfer) {
        return new TransferCompletedEvent(
                UUID.randomUUID(),
                transfer.getId(),
                transfer.getFromAccount().getOwner().getId(),
                transfer.getToAccount().getOwner().getId(),
                transfer.getAmount(),
                transfer.getCurrency(),
                transfer.getCreatedAt());
    }
}
