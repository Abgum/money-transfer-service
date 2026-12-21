package com.moneytransfer.audit;

import com.moneytransfer.common.correlation.CorrelationId;
import com.moneytransfer.common.privacy.PiiMasker;
import com.moneytransfer.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private static final int MAX_DETAIL_LENGTH = 500;

    private final AuditLogRepository repository;

    AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /**
     * Joins the current transaction if there is one: a successful transfer and its audit record commit together,
     * and neither exists without the other. Otherwise it opens its own transaction.
     */
    @Transactional
    public void record(CurrentUser user, AuditAction action, AuditOutcome outcome, String resourceId, String detail) {
        repository.save(new AuditLog(user.subject(), String.join(",", user.roles()), action, outcome,
                resourceId, sanitize(detail), CorrelationId.current()));
    }

    private static String sanitize(String detail) {
        String masked = PiiMasker.mask(detail);
        return masked != null && masked.length() > MAX_DETAIL_LENGTH
                ? masked.substring(0, MAX_DETAIL_LENGTH)
                : masked;
    }
}
