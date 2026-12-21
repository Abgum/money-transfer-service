package com.moneytransfer.notification;

import java.util.List;
import java.util.UUID;

import com.moneytransfer.transfer.TransferCompletedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * One transfer event produces four notifications: SMS and email, for both sender and recipient.
 *
 * <p>Deliberately not @Transactional. No database connection is held while an HTTP call is in progress;
 * each repository call runs in its own short transaction.
 */
@Service
public class NotificationDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryService.class);

    private final NotificationRepository notifications;
    private final NotificationProvider provider;
    private final MeterRegistry metrics;

    NotificationDeliveryService(NotificationRepository notifications, NotificationProvider provider,
                                MeterRegistry metrics) {
        this.notifications = notifications;
        this.provider = provider;
        this.metrics = metrics;
    }

    /**
     * Safe to call again: skips what was already sent and tries only the rest.
     *
     * @throws NotificationDeliveryException if at least one failed; Kafka will deliver the event again later
     */
    public void deliver(TransferCompletedEvent event) {
        for (NotificationChannel channel : NotificationChannel.values()) {
            create(event, event.senderCustomerId(), NotificationKind.MONEY_SENT, channel);
            create(event, event.recipientCustomerId(), NotificationKind.MONEY_RECEIVED, channel);
        }

        int failed = 0;
        for (Notification notification : unsent(event)) {
            if (!send(notification, event)) {
                failed++;
            }
        }
        if (failed > 0) {
            throw new NotificationDeliveryException(event.eventId(), failed);
        }
    }

    /** Called when all attempts are used up. */
    public void giveUp(TransferCompletedEvent event) {
        List<Notification> unsent = unsent(event);
        unsent.forEach(Notification::giveUp);
        notifications.saveAll(unsent);
        unsent.forEach(notification -> count(notification, "gave_up"));
    }

    private void create(TransferCompletedEvent event, UUID customerId, NotificationKind kind,
                        NotificationChannel channel) {
        notifications.createIfAbsent(event.eventId(), event.transferId(), customerId, kind.name(), channel.name());
    }

    private List<Notification> unsent(TransferCompletedEvent event) {
        return notifications.findByEventIdAndStatusNot(event.eventId(), NotificationStatus.SENT);
    }

    /** One failure does not block the others: if the SMS fails, the email is still tried. */
    private boolean send(Notification notification, TransferCompletedEvent event) {
        boolean sent;
        try {
            provider.send(notification.getId(), notification.getChannel(),
                    notification.getChannel().addressOf(notification.getCustomer()),
                    notification.getKind().text(event));
            notification.markSent();
            sent = true;
        } catch (RuntimeException ex) {
            log.warn("Notification failed: id={} channel={} error={}",
                    notification.getId(), notification.getChannel(), ex.toString());
            notification.markAttemptFailed(ex.toString());
            sent = false;
        }
        notifications.save(notification);
        count(notification, sent ? "sent" : "failed");
        return sent;
    }

    private void count(Notification notification, String outcome) {
        metrics.counter("notifications", "channel", notification.getChannel().name(), "outcome", outcome).increment();
    }
}
