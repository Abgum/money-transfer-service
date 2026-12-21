package com.moneytransfer.notification;

import java.util.UUID;

/** External service that sends SMS and email. Throws if it cannot send. */
public interface NotificationProvider {

    /**
     * @param id sent to the provider as the Idempotency-Key: if a message goes out but the response is lost,
     *           the second attempt does not reach the customer as a second SMS
     */
    void send(UUID id, NotificationChannel channel, String address, String text);
}
