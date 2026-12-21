package com.moneytransfer.outbox;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.moneytransfer.common.correlation.CorrelationId;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves pending events to Kafka. The guarantee is "at least once": if the application crashes after Kafka has
 * accepted the message but before the row is marked, the event goes out again. The consumer expects that.
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository repository;
    private final KafkaTemplate<String, String> kafka;
    private final int batchSize;
    private final long sendTimeoutMs;

    OutboxRelay(OutboxRepository repository, KafkaTemplate<String, String> kafka,
                @Value("${app.outbox.batch-size}") int batchSize,
                @Value("${app.outbox.send-timeout-ms}") long sendTimeoutMs) {
        this.repository = repository;
        this.kafka = kafka;
        this.batchSize = batchSize;
        this.sendTimeoutMs = sendTimeoutMs;
    }

    /**
     * Row locks are held while sending, so a second relay cannot pick up the same event. The price is a
     * database connection that waits for Kafka, which is why batches are small and the send time is limited.
     *
     * @return number of events published
     */
    @Transactional
    public int publishBatch() {
        List<OutboxEvent> events = repository.lockPending(batchSize);
        int published = 0;
        for (OutboxEvent event : events) {
            if (!publish(event)) {
                // Kafka is most likely down: no point in waiting just as long for each of the others.
                break;
            }
            published++;
        }
        return published;
    }

    private boolean publish(OutboxEvent event) {
        try {
            // Never mark the row before Kafka confirms: get() waits for the broker's answer.
            kafka.send(toRecord(event)).get(sendTimeoutMs, TimeUnit.MILLISECONDS);
            event.markPublished();
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ex) {
            log.warn("Event could not be published, will retry: eventId={} error={}", event.getEventId(), ex.toString());
            event.markFailed(ex.toString());
            return false;
        }
    }

    private static ProducerRecord<String, String> toRecord(OutboxEvent event) {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(event.getTopic(), event.getMessageKey(), event.getPayload());
        if (event.getCorrelationId() != null) {
            record.headers().add(CorrelationId.HEADER, event.getCorrelationId().getBytes(StandardCharsets.UTF_8));
        }
        return record;
    }
}
