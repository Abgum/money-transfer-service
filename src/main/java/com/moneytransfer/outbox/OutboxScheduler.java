package com.moneytransfer.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Separate from the relay: @Transactional only takes effect when the call comes from outside the class. */
@Component
@ConditionalOnProperty("app.outbox.relay-enabled")
class OutboxScheduler {

    private final OutboxRelay relay;

    OutboxScheduler(OutboxRelay relay, OutboxRepository repository, MeterRegistry metrics) {
        this.relay = relay;
        // The metric to alert on: if it keeps growing, Kafka is unreachable.
        Gauge.builder("outbox.pending", repository, OutboxRepository::countByPublishedAtIsNull).register(metrics);
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms}")
    void publishPending() {
        relay.publishBatch();
    }
}
