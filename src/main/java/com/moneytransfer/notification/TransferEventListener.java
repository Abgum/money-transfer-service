package com.moneytransfer.notification;

import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moneytransfer.common.correlation.CorrelationId;
import com.moneytransfer.transfer.TransferCompletedEvent;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.SameIntervalTopicReuseStrategy;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/**
 * A failed event does not wait in the main topic: it is copied to a retry topic, the offset moves on and the
 * events behind it keep flowing. When all attempts are used up it goes to the dead-letter topic (DLT).
 */
@Component
@ConditionalOnProperty("app.notification.consumer-enabled")
class TransferEventListener {

    private static final Logger log = LoggerFactory.getLogger(TransferEventListener.class);

    private final NotificationDeliveryService delivery;
    private final ObjectMapper objectMapper;

    TransferEventListener(NotificationDeliveryService delivery, ObjectMapper objectMapper) {
        this.delivery = delivery;
        this.objectMapper = objectMapper;
    }

    @RetryableTopic(
            attempts = "${app.notification.retry.attempts}",
            backoff = @Backoff(
                    delayExpression = "${app.notification.retry.initial-delay-ms}",
                    multiplierExpression = "${app.notification.retry.multiplier}",
                    maxDelayExpression = "${app.notification.retry.max-delay-ms}"),
            numPartitions = "${app.kafka.partitions}",
            replicationFactor = "${app.kafka.replication-factor}",
            topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            sameIntervalTopicReuseStrategy = SameIntervalTopicReuseStrategy.SINGLE_TOPIC,
            // A malformed message stays malformed however often it is retried, so it goes straight to the DLT.
            exclude = JsonProcessingException.class,
            traversingCauses = "true")
    @KafkaListener(topics = TransferCompletedEvent.TOPIC, groupId = "notification-service")
    void onTransferCompleted(ConsumerRecord<String, String> record) throws JsonProcessingException {
        try (CorrelationId.Scope scope = CorrelationId.open(correlationId(record))) {
            TransferCompletedEvent event = objectMapper.readValue(record.value(), TransferCompletedEvent.class);
            delivery.deliver(event);
            log.info("Notifications sent: transferId={} topic={}", event.transferId(), record.topic());
        }
    }

    @DltHandler
    void onRetriesExhausted(ConsumerRecord<String, String> record) {
        try (CorrelationId.Scope scope = CorrelationId.open(correlationId(record))) {
            try {
                TransferCompletedEvent event = objectMapper.readValue(record.value(), TransferCompletedEvent.class);
                delivery.giveUp(event);
                log.error("Notification attempts used up: transferId={}", event.transferId());
            } catch (JsonProcessingException ex) {
                log.error("Unreadable event parked in the DLT: topic={} partition={} offset={}",
                        record.topic(), record.partition(), record.offset());
            }
        }
    }

    private static String correlationId(ConsumerRecord<String, String> record) {
        Header header = record.headers().lastHeader(CorrelationId.HEADER);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
