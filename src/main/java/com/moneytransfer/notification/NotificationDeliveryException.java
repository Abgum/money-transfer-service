package com.moneytransfer.notification;

import java.util.UUID;

/** Tells the Kafka side to deliver this event again later. Never reaches the API. */
class NotificationDeliveryException extends RuntimeException {

    NotificationDeliveryException(UUID eventId, int failed) {
        super("%d notifications could not be sent, eventId=%s".formatted(failed, eventId));
    }
}
