CREATE TABLE customers (
    id         UUID PRIMARY KEY,
    -- The user id in Keycloak ("sub" in the JWT). This column links a token to a customer.
    subject    VARCHAR(64)  NOT NULL UNIQUE,
    full_name  VARCHAR(120) NOT NULL,
    phone      VARCHAR(20)  NOT NULL,
    email      VARCHAR(254) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE accounts (
    id           UUID PRIMARY KEY,
    account_type VARCHAR(20)    NOT NULL,
    customer_id  UUID REFERENCES customers (id),
    iban         VARCHAR(34) UNIQUE,
    currency     VARCHAR(3)     NOT NULL,
    status       VARCHAR(20)    NOT NULL,
    -- ledger_entries is the source of truth. This column is a summary updated in the same transaction;
    -- it avoids summing the ledger on every read and gives us a row to lock.
    balance      NUMERIC(19, 2) NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT ck_accounts_type CHECK (account_type IN ('CUSTOMER', 'SYSTEM')),
    CONSTRAINT ck_accounts_status CHECK (status IN ('ACTIVE', 'BLOCKED', 'CLOSED')),
    -- Last line of defence: even with a bug in the application, a customer balance cannot go negative.
    CONSTRAINT ck_accounts_balance CHECK (account_type = 'SYSTEM' OR balance >= 0),
    CONSTRAINT ck_accounts_owner CHECK (
        account_type = 'SYSTEM' OR (customer_id IS NOT NULL AND iban IS NOT NULL))
);

CREATE INDEX ix_accounts_customer ON accounts (customer_id);

-- The bank's cash account. Opening balances also come from here, as double-entry records.
INSERT INTO accounts (id, account_type, currency, status)
VALUES ('00000000-0000-0000-0000-000000000001', 'SYSTEM', 'TRY', 'ACTIVE');
