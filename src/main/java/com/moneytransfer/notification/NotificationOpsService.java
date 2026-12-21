package com.moneytransfer.notification;

import java.util.UUID;

import com.moneytransfer.audit.AuditAction;
import com.moneytransfer.audit.AuditOutcome;
import com.moneytransfer.audit.AuditService;
import com.moneytransfer.common.error.BusinessException;
import com.moneytransfer.common.error.ErrorCode;
import com.moneytransfer.outbox.OutboxService;
import com.moneytransfer.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class NotificationOpsService {

    private final NotificationRepository notifications;
    private final OutboxService outbox;
    private final AuditService audit;

    NotificationOpsService(NotificationRepository notifications, OutboxService outbox, AuditService audit) {
        this.notifications = notifications;
        this.outbox = outbox;
        this.audit = audit;
    }

    /**
     * Does not open a second delivery path: it republishes the same event from the outbox. The consumer
     * skips notifications that were already sent, so only the failed ones are tried again.
     */
    @Transactional
    public void retry(CurrentUser user, UUID notificationId) {
        Notification notification = notifications.findById(notificationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND, "Notification not found."));
        if (notification.getStatus() != NotificationStatus.FAILED) {
            throw new BusinessException(ErrorCode.NOTIFICATION_NOT_RETRYABLE,
                    "Only a FAILED notification can be retried.");
        }
        notifications.findByEventIdAndStatusNot(notification.getEventId(), NotificationStatus.SENT)
                .forEach(Notification::reopen);
        outbox.requeue(notification.getEventId());
        audit.record(user, AuditAction.NOTIFICATION_RETRY, AuditOutcome.SUCCESS, notificationId.toString(), null);
    }
}
