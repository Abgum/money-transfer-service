-- Who did what, when, and how it ended.
CREATE TABLE audit_logs (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at    TIMESTAMPTZ NOT NULL,
    -- The Keycloak id rather than a name: personal data stays in one place (customers).
    actor          VARCHAR(64) NOT NULL,
    actor_roles    VARCHAR(100) NOT NULL,
    action         VARCHAR(40) NOT NULL,
    outcome        VARCHAR(20) NOT NULL,
    resource_id    VARCHAR(64),
    detail         VARCHAR(500),
    correlation_id VARCHAR(64),

    CONSTRAINT ck_audit_outcome CHECK (outcome IN ('SUCCESS', 'REJECTED', 'DENIED'))
);

CREATE INDEX ix_audit_actor ON audit_logs (actor, id DESC);
CREATE INDEX ix_audit_resource ON audit_logs (resource_id, id DESC);

CREATE TRIGGER trg_audit_append_only
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
