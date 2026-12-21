package com.moneytransfer.common.correlation;

import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.MDC;

/**
 * The id that follows a request from the API to the outbox, Kafka and the notification provider.
 * MDC is bound to the thread, so the Kafka side reads the id from a header and sets it up again.
 */
public final class CorrelationId {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    // This value comes from the client and goes into the logs: line breaks must not be able to forge log entries.
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9-]{8,64}");

    private CorrelationId() {
    }

    public static String current() {
        return MDC.get(MDC_KEY);
    }

    /** Uses the given value if it is valid, otherwise a newly generated id. */
    public static Scope open(String candidate) {
        String id = candidate != null && SAFE.matcher(candidate).matches()
                ? candidate
                : UUID.randomUUID().toString();
        MDC.put(MDC_KEY, id);
        return new Scope(id);
    }

    /** Meant for try-with-resources, so the MDC is cleared before the thread returns to its pool. */
    public record Scope(String id) implements AutoCloseable {
        @Override
        public void close() {
            MDC.remove(MDC_KEY);
        }
    }
}
