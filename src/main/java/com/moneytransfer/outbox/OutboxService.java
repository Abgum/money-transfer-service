package com.moneytransfer.outbox;

import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moneytransfer.common.correlation.CorrelationId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxService {

    private final OutboxRepository repository;
    private final ObjectMapper objectMapper;

    OutboxService(OutboxRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /**
     * MANDATORY: fails when there is no open transaction. The outbox only makes sense when it is written in the
     * same transaction as the business data, so a call from the wrong place must not pass silently.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(UUID eventId, String topic, String messageKey, Object payload) {
        repository.save(new OutboxEvent(eventId, topic, messageKey, toJson(payload), CorrelationId.current()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requeue(UUID eventId) {
        repository.findByEventId(eventId)
                .orElseThrow(() -> new IllegalStateException("No outbox record: " + eventId))
                .requeue();
    }

    private String toJson(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Event could not be serialized to JSON", ex);
        }
    }
}
