package com.moneytransfer.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /** If the event arrives a second time the row already exists and nothing is inserted. */
    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO notifications (id, event_id, transfer_id, customer_id, kind, channel, status)
            VALUES (gen_random_uuid(), :eventId, :transferId, :customerId, :kind, :channel, 'PENDING')
            ON CONFLICT (event_id, kind, channel) DO NOTHING
            """, nativeQuery = true)
    void createIfAbsent(UUID eventId, UUID transferId, UUID customerId, String kind, String channel);

    @EntityGraph(attributePaths = "customer")
    List<Notification> findByEventIdAndStatusNot(UUID eventId, NotificationStatus status);

    Page<Notification> findByStatusOrderByCreatedAtDesc(NotificationStatus status, Pageable pageable);
}
