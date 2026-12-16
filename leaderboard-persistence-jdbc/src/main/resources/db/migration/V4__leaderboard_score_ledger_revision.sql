CREATE TABLE leaderboard_score_ledger_revision (
    tenant_id VARCHAR(160) NOT NULL,
    leaderboard_id UUID NOT NULL,
    revision BIGINT NOT NULL,
    CONSTRAINT pk_leaderboard_score_ledger_revision PRIMARY KEY (tenant_id, leaderboard_id),
    CONSTRAINT ck_leaderboard_score_ledger_revision_nonnegative CHECK (revision >= 0)
);
