package com.moneytransfer.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.moneytransfer.common.correlation.CorrelationId;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

@SuppressWarnings("unchecked")
class OutboxRelayTest {

    private final OutboxRepository repository = mock(OutboxRepository.class);
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final OutboxRelay relay = new OutboxRelay(repository, kafka, 10, 50);

    @Test
    void marksEventPublishedOnlyAfterBrokerAcknowledges() {
        OutboxEvent event = event();
        when(repository.lockPending(10)).thenReturn(List.of(event));
        when(kafka.send(any(ProducerRecord.class))).thenReturn(acknowledged());

        assertThat(relay.publishBatch()).isEqualTo(1);

        ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(sent.capture());
        assertThat(sent.getValue().key()).isEqualTo("customer-1");
        assertThat(new String(sent.getValue().headers().lastHeader(CorrelationId.HEADER).value())).isEqualTo("request-0001");
        assertThat(event.getPublishedAt()).isNotNull();
    }

    @Test
    void keepsEventPendingAndStopsWhenKafkaIsDown() {
        OutboxEvent first = event();
        OutboxEvent second = event();
        when(repository.lockPending(10)).thenReturn(List.of(first, second));
        when(kafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker is down")));

        assertThat(relay.publishBatch()).isZero();

        verify(kafka, times(1)).send(any(ProducerRecord.class));
        assertThat(first.getPublishedAt()).isNull();
        assertThat(first.getAttempts()).isEqualTo(1);
        assertThat(first.getLastError()).contains("broker is down");
        assertThat(second.getAttempts()).isZero();
    }

    @Test
    void unansweredSendCountsAsFailure() {
        OutboxEvent event = event();
        when(repository.lockPending(10)).thenReturn(List.of(event));
        when(kafka.send(any(ProducerRecord.class))).thenReturn(new CompletableFuture<>());

        assertThat(relay.publishBatch()).isZero();
        assertThat(event.getPublishedAt()).isNull();
    }

    private static CompletableFuture<SendResult<String, String>> acknowledged() {
        return CompletableFuture.completedFuture(new SendResult<>(null, null));
    }

    private static OutboxEvent event() {
        return new OutboxEvent(UUID.randomUUID(), "transfer.completed", "customer-1", "{}", "request-0001");
    }
}
