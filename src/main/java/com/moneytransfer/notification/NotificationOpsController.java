package com.moneytransfer.notification;

import java.time.Instant;
import java.util.UUID;

import com.moneytransfer.common.web.PageResponse;
import com.moneytransfer.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ops/notifications")
@Tag(name = "Operations")
class NotificationOpsController {

    private final NotificationRepository notifications;
    private final NotificationOpsService opsService;

    NotificationOpsController(NotificationRepository notifications, NotificationOpsService opsService) {
        this.notifications = notifications;
        this.opsService = opsService;
    }

    @GetMapping
    @Operation(summary = "Lists notifications by status")
    PageResponse<NotificationResponse> list(
            @RequestParam(defaultValue = "FAILED") NotificationStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return PageResponse.of(notifications.findByStatusOrderByCreatedAtDesc(status, PageRequest.of(page, size)),
                NotificationResponse::from);
    }

    @PostMapping("/{notificationId}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Puts a failed notification back in the queue")
    void retry(Authentication authentication, @PathVariable UUID notificationId) {
        opsService.retry(CurrentUser.from(authentication), notificationId);
    }

    /** Phone and email are left out on purpose. */
    record NotificationResponse(UUID id, UUID transferId, NotificationKind kind, NotificationChannel channel,
                                NotificationStatus status, int attempts, String lastError, Instant createdAt,
                                Instant sentAt) {

        static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getTransferId(), n.getKind(), n.getChannel(), n.getStatus(),
                    n.getAttempts(), n.getLastError(), n.getCreatedAt(), n.getSentAt());
        }
    }
}
