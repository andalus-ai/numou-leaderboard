CREATE TABLE leaderboard_ranking_snapshot_counter (
    tenant_id VARCHAR(160) NOT NULL,
    leaderboard_id UUID NOT NULL,
    latest_version BIGINT NOT NULL,
    CONSTRAINT pk_leaderboard_ranking_snapshot_counter PRIMARY KEY (tenant_id, leaderboard_id),
    CONSTRAINT ck_leaderboard_ranking_snapshot_counter_version CHECK (latest_version > 0)
);

CREATE TABLE leaderboard_ranking_snapshot (
    tenant_id VARCHAR(160) NOT NULL,
    leaderboard_id UUID NOT NULL,
    snapshot_version BIGINT NOT NULL,
    ranking_direction VARCHAR(16) NOT NULL,
    tie_policy VARCHAR(24) NOT NULL,
    participant_count INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_leaderboard_ranking_snapshot PRIMARY KEY (tenant_id, leaderboard_id, snapshot_version),
    CONSTRAINT ck_leaderboard_ranking_snapshot_version CHECK (snapshot_version > 0),
    CONSTRAINT ck_leaderboard_ranking_snapshot_count CHECK (participant_count >= 0),
    CONSTRAINT ck_leaderboard_ranking_snapshot_direction CHECK (ranking_direction IN ('ASCENDING', 'DESCENDING')),
    CONSTRAINT ck_leaderboard_ranking_snapshot_tie_policy CHECK (tie_policy IN ('COMPETITION', 'DENSE', 'ORDINAL'))
);

CREATE TABLE leaderboard_ranking_snapshot_entry (
    tenant_id VARCHAR(160) NOT NULL,
    leaderboard_id UUID NOT NULL,
    snapshot_version BIGINT NOT NULL,
    rank_value BIGINT NOT NULL,
    position_value BIGINT NOT NULL,
    participant_type VARCHAR(120) NOT NULL,
    participant_id VARCHAR(200) NOT NULL,
    score_value NUMERIC(18, 6) NOT NULL,
    CONSTRAINT pk_leaderboard_ranking_snapshot_entry
        PRIMARY KEY (tenant_id, leaderboard_id, snapshot_version, position_value),
    CONSTRAINT uq_leaderboard_ranking_snapshot_participant
        UNIQUE (tenant_id, leaderboard_id, snapshot_version, participant_type, participant_id),
    CONSTRAINT fk_leaderboard_ranking_snapshot_entry
        FOREIGN KEY (tenant_id, leaderboard_id, snapshot_version)
        REFERENCES leaderboard_ranking_snapshot (tenant_id, leaderboard_id, snapshot_version),
    CONSTRAINT ck_leaderboard_ranking_snapshot_entry_rank CHECK (rank_value > 0),
    CONSTRAINT ck_leaderboard_ranking_snapshot_entry_position CHECK (position_value > 0)
);

CREATE INDEX ix_leaderboard_ranking_snapshot_latest
    ON leaderboard_ranking_snapshot (tenant_id, leaderboard_id, snapshot_version DESC);
