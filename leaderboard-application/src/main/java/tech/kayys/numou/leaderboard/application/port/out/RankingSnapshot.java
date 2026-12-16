package tech.kayys.numou.leaderboard.application.port.out;

import tech.kayys.numou.leaderboard.domain.LeaderboardId;
import tech.kayys.numou.leaderboard.domain.LeaderboardScope;
import tech.kayys.numou.leaderboard.domain.RankingDirection;
import tech.kayys.numou.leaderboard.domain.RankingEngine;
import tech.kayys.numou.leaderboard.domain.TiePolicy;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Immutable, versioned projection. The score ledger remains the source of truth. */
public record RankingSnapshot(
        LeaderboardScope scope,
        LeaderboardId leaderboardId,
        long version,
        long sourceRevision,
        RankingDirection direction,
        TiePolicy tiePolicy,
        Instant createdAt,
        List<RankingEngine.RankedParticipant> participants) {
    public RankingSnapshot {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(leaderboardId, "leaderboardId");
        if (version < 1) throw new IllegalArgumentException("version must be positive");
        if (sourceRevision < 0) throw new IllegalArgumentException("sourceRevision must be nonnegative");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(tiePolicy, "tiePolicy");
        Objects.requireNonNull(createdAt, "createdAt");
        participants = List.copyOf(Objects.requireNonNull(participants, "participants"));
    }
}
