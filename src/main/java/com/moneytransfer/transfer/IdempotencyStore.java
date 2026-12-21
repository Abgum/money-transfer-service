package com.moneytransfer.transfer;

import java.util.Optional;
import java.util.UUID;

import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plain SQL instead of JPA, because what we need is "INSERT ... ON CONFLICT DO NOTHING".
 * With JPA a duplicate key is an exception, and PostgreSQL then refuses any further work in that transaction.
 */
@Component
class IdempotencyStore {

    private final JdbcClient jdbc;

    IdempotencyStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Claims the key for this transfer. If the key was used before, returns the id of that transfer.
     *
     * <p>When two requests arrive with the same key at the same time, the second INSERT waits on the unique index
     * until the first transaction ends. If the first commits, the second inserts 0 rows and reads the existing
     * transfer; if the first rolls back, the second takes the key itself. For that read to see the committed row,
     * the isolation level has to be READ COMMITTED.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> claim(String requester, String key, String requestHash, UUID transferId) {
        int inserted = jdbc.sql("""
                        INSERT INTO idempotency_keys (requester, idempotency_key, request_hash, transfer_id)
                        VALUES (:requester, :key, :hash, :transferId)
                        ON CONFLICT (requester, idempotency_key) DO NOTHING
                        """)
                .param("requester", requester)
                .param("key", key)
                .param("hash", requestHash)
                .param("transferId", transferId)
                .update();
        if (inserted == 1) {
            return Optional.empty();
        }

        Existing existing = jdbc.sql("""
                        SELECT request_hash, transfer_id FROM idempotency_keys
                        WHERE requester = :requester AND idempotency_key = :key
                        """)
                .param("requester", requester)
                .param("key", key)
                .query(Existing.class)
                .single();
        if (!existing.requestHash().equals(requestHash)) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "This Idempotency-Key was already used for a different request.");
        }
        return Optional.of(existing.transferId());
    }

    record Existing(String requestHash, UUID transferId) {
    }
}
