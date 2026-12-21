-- Transactional outbox: the transfer and its "announce this" message are written in the same transaction.
-- OutboxRelay moves pending rows to Kafka.
CREATE TABLE outbox_events (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id       UUID         NOT NULL UNIQUE,
    topic          VARCHAR(100) NOT NULL,
    message_key    VARCHAR(64)  NOT NULL,
    payload        JSONB        NOT NULL,
    correlation_id VARCHAR(64),
    created_at     TIMESTAMPTZ  NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INTEGER      NOT NULL DEFAULT 0,
    last_error     VARCHAR(500)
);

-- Partial index: holds only pending rows, so it stays small while the table grows.
CREATE INDEX ix_outbox_pending ON outbox_events (attempts, id) WHERE published_at IS NULL;
