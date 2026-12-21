package com.moneytransfer.outbox;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {

    /**
     * SKIP LOCKED: with two copies of the application, the second relay skips rows held by the first instead of
     * waiting. Events with fewer attempts come first, so one that keeps failing cannot block the others.
     */
    @Query(value = """
            SELECT * FROM outbox_events
            WHERE published_at IS NULL
            ORDER BY attempts, id
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockPending(int batchSize);

    Optional<OutboxEvent> findByEventId(UUID eventId);

    long countByPublishedAtIsNull();
}
