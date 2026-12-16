ALTER TABLE leaderboard_ranking_snapshot
    ADD COLUMN source_revision BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_leaderboard_ranking_snapshot_source_revision CHECK (source_revision >= 0);

ALTER TABLE leaderboard_ranking_snapshot
    ALTER COLUMN source_revision DROP DEFAULT;
