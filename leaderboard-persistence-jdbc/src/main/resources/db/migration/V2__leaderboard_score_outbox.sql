CREATE TABLE leaderboard_score_outbox (
    event_id UUID PRIMARY KEY,
    tenant_id VARCHAR(160) NOT NULL,
    leaderboard_id UUID NOT NULL,
    score_entry_id UUID NOT NULL,
    event_type VARCHAR(160) NOT NULL,
    schema_version INTEGER NOT NULL DEFAULT 1,
    payload JSONB NOT NULL,
    delivery_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    lease_until TIMESTAMPTZ NULL,
    lease_token UUID NULL,
    last_error VARCHAR(2000) NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ NULL,
    CONSTRAINT fk_leaderboard_score_outbox_entry
        FOREIGN KEY (tenant_id, leaderboard_id, score_entry_id)
        REFERENCES leaderboard_score_entry (tenant_id, leaderboard_id, entry_id),
    CONSTRAINT uq_leaderboard_score_outbox_entry_event
        UNIQUE (tenant_id, leaderboard_id, score_entry_id, event_type),
    CONSTRAINT ck_leaderboard_score_outbox_status
        CHECK (delivery_status IN ('PENDING', 'PROCESSING', 'PUBLISHED', 'DEAD')),
    CONSTRAINT ck_leaderboard_score_outbox_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_leaderboard_score_outbox_version CHECK (schema_version > 0)
);

CREATE INDEX ix_leaderboard_score_outbox_claim
    ON leaderboard_score_outbox (next_attempt_at, created_at)
    WHERE delivery_status IN ('PENDING', 'PROCESSING');

CREATE INDEX ix_leaderboard_score_outbox_tenant
    ON leaderboard_score_outbox (tenant_id, leaderboard_id, created_at);
