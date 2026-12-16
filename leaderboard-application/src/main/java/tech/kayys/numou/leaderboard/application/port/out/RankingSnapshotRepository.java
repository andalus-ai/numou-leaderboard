package tech.kayys.numou.leaderboard.application.port.out;

import tech.kayys.numou.leaderboard.domain.LeaderboardId;
import tech.kayys.numou.leaderboard.domain.LeaderboardScope;
import tech.kayys.numou.leaderboard.domain.RankingDirection;
import tech.kayys.numou.leaderboard.domain.TiePolicy;

import java.util.Optional;

/**
 * Creates immutable ranking projections from a consistent, tenant-scoped ledger read.
 * Implementations serialize version allocation per tenant + leaderboard.
 */
public interface RankingSnapshotRepository {
    RankingSnapshot rebuild(LeaderboardScope scope, LeaderboardId leaderboardId,
                            RankingDirection direction, TiePolicy tiePolicy);

    Optional<RankingSnapshot> findLatest(LeaderboardScope scope, LeaderboardId leaderboardId);

    Optional<RankingSnapshot> findVersion(LeaderboardScope scope, LeaderboardId leaderboardId,
                                          long version);

    /** Returns whether this persisted snapshot represents the current ledger revision. */
    boolean isCurrent(LeaderboardScope scope, LeaderboardId leaderboardId, long version);
}
