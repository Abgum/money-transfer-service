package com.moneytransfer.audit;

import java.time.Instant;

import com.moneytransfer.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ops/audit-logs")
@Tag(name = "Operations")
class AuditLogController {

    private final AuditLogRepository repository;

    AuditLogController(AuditLogRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    @Operation(summary = "Lists audit records, newest first")
    PageResponse<AuditLogResponse> search(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String resourceId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return PageResponse.of(repository.search(actor, resourceId, PageRequest.of(page, size)),
                AuditLogResponse::from);
    }

    record AuditLogResponse(Long id, Instant occurredAt, String actor, String actorRoles, AuditAction action,
                            AuditOutcome outcome, String resourceId, String detail, String correlationId) {

        static AuditLogResponse from(AuditLog log) {
            return new AuditLogResponse(log.getId(), log.getOccurredAt(), log.getActor(), log.getActorRoles(),
                    log.getAction(), log.getOutcome(), log.getResourceId(), log.getDetail(), log.getCorrelationId());
        }
    }
}
