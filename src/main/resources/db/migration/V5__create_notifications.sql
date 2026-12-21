CREATE TABLE notifications (
    id          UUID PRIMARY KEY,
    event_id    UUID        NOT NULL,
    transfer_id UUID        NOT NULL REFERENCES transfers (id),
    customer_id UUID        NOT NULL REFERENCES customers (id),
    kind        VARCHAR(20) NOT NULL,
    channel     VARCHAR(10) NOT NULL,
    status      VARCHAR(10) NOT NULL,
    attempts    INTEGER     NOT NULL DEFAULT 0,
    last_error  VARCHAR(500),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    sent_at     TIMESTAMPTZ,

    CONSTRAINT ck_notifications_kind CHECK (kind IN ('MONEY_SENT', 'MONEY_RECEIVED')),
    CONSTRAINT ck_notifications_channel CHECK (channel IN ('SMS', 'EMAIL')),
    CONSTRAINT ck_notifications_status CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    -- Kafka may deliver the same event twice; this constraint prevents a second notification.
    CONSTRAINT uq_notifications_event UNIQUE (event_id, kind, channel)
);

CREATE INDEX ix_notifications_unsent ON notifications (status, created_at) WHERE status <> 'SENT';
