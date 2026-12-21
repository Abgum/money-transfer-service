package com.moneytransfer.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.moneytransfer.account.Customer;
import com.moneytransfer.transfer.TransferCompletedEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class NotificationDeliveryServiceTest {

    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final NotificationProvider provider = mock(NotificationProvider.class);
    private final NotificationDeliveryService service =
            new NotificationDeliveryService(repository, provider, new SimpleMeterRegistry());

    private final Customer ayse =
            new Customer(UUID.randomUUID(), "ayse", "Ayşe", "+905550000001", "ayse@example.com");
    private final TransferCompletedEvent event = new TransferCompletedEvent(UUID.randomUUID(), UUID.randomUUID(),
            ayse.getId(), UUID.randomUUID(), new BigDecimal("150.00"), "TRY", Instant.now());

    @Test
    void createsFourNotificationsPerTransfer() {
        service.deliver(event);

        verify(repository, times(2)).createIfAbsent(eq(event.eventId()), eq(event.transferId()),
                eq(event.senderCustomerId()), eq("MONEY_SENT"), any());
        verify(repository, times(2)).createIfAbsent(eq(event.eventId()), eq(event.transferId()),
                eq(event.recipientCustomerId()), eq("MONEY_RECEIVED"), any());
    }

    @Test
    void failingChannelDoesNotBlockTheOtherAndEventIsRetried() {
        Notification sms = notification(NotificationChannel.SMS);
        Notification email = notification(NotificationChannel.EMAIL);
        when(repository.findByEventIdAndStatusNot(event.eventId(), NotificationStatus.SENT))
                .thenReturn(List.of(sms, email));
        doThrow(new IllegalStateException("provider is down"))
                .when(provider).send(eq(sms.getId()), any(), any(), any());

        assertThatThrownBy(() -> service.deliver(event)).isInstanceOf(NotificationDeliveryException.class);

        assertThat(sms.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(sms.getLastError()).contains("provider is down");
        assertThat(email.getStatus()).isEqualTo(NotificationStatus.SENT);
        verify(provider).send(email.getId(), NotificationChannel.EMAIL, "ayse@example.com",
                "A transfer of 150.00 TRY was made from your account.");
    }

    private Notification notification(NotificationChannel channel) {
        return new Notification(UUID.randomUUID(), event.eventId(), event.transferId(), ayse,
                NotificationKind.MONEY_SENT, channel);
    }
}
