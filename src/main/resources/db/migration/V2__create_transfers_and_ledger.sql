CREATE TABLE transfers (
    id              UUID PRIMARY KEY,
    transfer_type   VARCHAR(20)    NOT NULL,
    from_account_id UUID           NOT NULL REFERENCES accounts (id),
    to_account_id   UUID           NOT NULL REFERENCES accounts (id),
    amount          NUMERIC(19, 2) NOT NULL,
    currency        VARCHAR(3)     NOT NULL,
    description     VARCHAR(140),
    initiated_by    VARCHAR(64)    NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL,

    CONSTRAINT ck_transfers_type CHECK (transfer_type IN ('TRANSFER', 'OPENING_DEPOSIT')),
    CONSTRAINT ck_transfers_amount CHECK (amount > 0),
    CONSTRAINT ck_transfers_accounts CHECK (from_account_id <> to_account_id)
);

-- Every transfer writes two rows: a DEBIT for the sender and a CREDIT for the recipient.
-- Account balance = sum of CREDITs - sum of DEBITs. The whole ledger always adds up to zero.
CREATE TABLE ledger_entries (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transfer_id   UUID           NOT NULL REFERENCES transfers (id),
    account_id    UUID           NOT NULL REFERENCES accounts (id),
    direction     VARCHAR(6)     NOT NULL,
    amount        NUMERIC(19, 2) NOT NULL,
    balance_after NUMERIC(19, 2) NOT NULL,
    created_at    TIMESTAMPTZ    NOT NULL,

    CONSTRAINT ck_ledger_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_ledger_amount CHECK (amount > 0),
    CONSTRAINT uq_ledger_transfer_direction UNIQUE (transfer_id, direction)
);

-- Account statement: the latest entries of one account
CREATE INDEX ix_ledger_account ON ledger_entries (account_id, id DESC);

-- A ledger entry can be neither changed nor deleted. A mistake is corrected with a new entry in the opposite direction.
CREATE FUNCTION reject_mutation() RETURNS trigger AS
$$
BEGIN
    RAISE EXCEPTION 'table % is append-only', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_append_only
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();

CREATE TABLE idempotency_keys (
    -- Keys belong to a customer: two customers may happen to use the same key.
    requester       VARCHAR(64)  NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    -- SHA-256 of the body, to catch the same key arriving with a different request
    request_hash    VARCHAR(64)  NOT NULL,
    -- The key is written before the transfer, so this foreign key is checked at commit.
    transfer_id     UUID         NOT NULL REFERENCES transfers (id) DEFERRABLE INITIALLY DEFERRED,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    PRIMARY KEY (requester, idempotency_key)
);
