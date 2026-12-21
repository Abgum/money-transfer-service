package com.moneytransfer.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            select a from AuditLog a
            where (:actor is null or a.actor = :actor)
              and (:resourceId is null or a.resourceId = :resourceId)
            order by a.id desc
            """)
    Page<AuditLog> search(String actor, String resourceId, Pageable pageable);
}
