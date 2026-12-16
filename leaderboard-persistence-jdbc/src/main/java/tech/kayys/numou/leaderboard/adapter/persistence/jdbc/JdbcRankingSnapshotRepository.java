package tech.kayys.numou.leaderboard.adapter.persistence.jdbc;

import tech.kayys.numou.leaderboard.application.port.out.RankingSnapshot;
import tech.kayys.numou.leaderboard.application.port.out.RankingSnapshotRepository;
import tech.kayys.numou.leaderboard.domain.*;

import javax.sql.DataSource;
import java.sql.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * PostgreSQL snapshot adapter. Rebuild locks the tenant-scoped ledger revision row
 * before aggregating, so the persisted source revision and totals describe one state.
 */
public final class JdbcRankingSnapshotRepository implements RankingSnapshotRepository {
    private final DataSource dataSource;
    private final Clock clock;

    public JdbcRankingSnapshotRepository(DataSource dataSource) {
        this(dataSource, Clock.systemUTC());
    }

    public JdbcRankingSnapshotRepository(DataSource dataSource, Clock clock) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public RankingSnapshot rebuild(LeaderboardScope scope, LeaderboardId leaderboardId,
                                   RankingDirection direction, TiePolicy tiePolicy) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(leaderboardId, "leaderboardId");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(tiePolicy, "tiePolicy");

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                long version = allocateVersion(connection, scope, leaderboardId);
                long sourceRevision = lockAndReadLedgerRevision(connection, scope, leaderboardId);
                List<RankingEngine.Candidate> candidates = loadTotals(connection, scope, leaderboardId);
                List<RankingEngine.RankedParticipant> ranked =
                        RankingEngine.rank(candidates, direction, tiePolicy);
                Instant createdAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
                insertSnapshot(connection, scope, leaderboardId, version,
                        direction, tiePolicy, createdAt, sourceRevision, ranked);
                connection.commit();
                return new RankingSnapshot(scope, leaderboardId, version, sourceRevision,
                        direction, tiePolicy, createdAt, ranked);
            } catch (RuntimeException | SQLException failure) {
                rollback(connection, failure);
                if (failure instanceof RuntimeException runtime) throw runtime;
                throw new ScoreLedgerPersistenceException("Unable to persist ranking snapshot", failure);
            }
        } catch (SQLException failure) {
            throw new ScoreLedgerPersistenceException("Unable to acquire ranking snapshot connection", failure);
        }
    }

    private long lockAndReadLedgerRevision(Connection connection, LeaderboardScope scope,
                                            LeaderboardId leaderboardId) throws SQLException {
        String ensure = """
                INSERT INTO leaderboard_score_ledger_revision (tenant_id, leaderboard_id, revision)
                VALUES (?, ?, 0)
                ON CONFLICT (tenant_id, leaderboard_id) DO NOTHING
                """;
        try (PreparedStatement statement = connection.prepareStatement(ensure)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            statement.executeUpdate();
        }
        String lock = """
                SELECT revision FROM leaderboard_score_ledger_revision
                WHERE tenant_id = ? AND leaderboard_id = ? FOR UPDATE
                """;
        try (PreparedStatement statement = connection.prepareStatement(lock)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) throw new SQLException("ledger revision row disappeared while locking");
                return rs.getLong(1);
            }
        }
    }

    private long allocateVersion(Connection connection, LeaderboardScope scope,
                                 LeaderboardId leaderboardId) throws SQLException {
        String sql = """
                INSERT INTO leaderboard_ranking_snapshot_counter
                    (tenant_id, leaderboard_id, latest_version)
                VALUES (?, ?, 1)
                ON CONFLICT (tenant_id, leaderboard_id)
                DO UPDATE SET latest_version = leaderboard_ranking_snapshot_counter.latest_version + 1
                RETURNING latest_version
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) throw new SQLException("snapshot version allocation returned no row");
                return rs.getLong(1);
            }
        }
    }

    private List<RankingEngine.Candidate> loadTotals(Connection connection,
                                                      LeaderboardScope scope,
                                                      LeaderboardId leaderboardId) throws SQLException {
        String sql = """
                SELECT participant_type, participant_id, SUM(score_value) AS total
                FROM leaderboard_score_entry
                WHERE tenant_id = ? AND leaderboard_id = ?
                GROUP BY participant_type, participant_id
                """;
        List<RankingEngine.Candidate> candidates = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    candidates.add(new RankingEngine.Candidate(
                            new ParticipantRef(rs.getString("participant_type"), rs.getString("participant_id")),
                            new ScoreValue(rs.getBigDecimal("total"))));
                }
            }
        }
        return List.copyOf(candidates);
    }

    private void insertSnapshot(Connection connection, LeaderboardScope scope,
                                LeaderboardId leaderboardId, long version,
                                RankingDirection direction, TiePolicy tiePolicy,
                                Instant createdAt, long sourceRevision,
                                List<RankingEngine.RankedParticipant> ranked) throws SQLException {
        String header = """
                INSERT INTO leaderboard_ranking_snapshot
                    (tenant_id, leaderboard_id, snapshot_version, source_revision, ranking_direction,
                     tie_policy, participant_count, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(header)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            statement.setLong(3, version);
            statement.setLong(4, sourceRevision);
            statement.setString(5, direction.name());
            statement.setString(6, tiePolicy.name());
            statement.setInt(7, ranked.size());
            statement.setTimestamp(8, Timestamp.from(createdAt));
            statement.executeUpdate();
        }

        String row = """
                INSERT INTO leaderboard_ranking_snapshot_entry
                    (tenant_id, leaderboard_id, snapshot_version, rank_value, position_value,
                     participant_type, participant_id, score_value)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(row)) {
            for (RankingEngine.RankedParticipant participant : ranked) {
                statement.setString(1, scope.tenantId());
                statement.setObject(2, leaderboardId.value());
                statement.setLong(3, version);
                statement.setLong(4, participant.rank());
                statement.setLong(5, participant.position());
                statement.setString(6, participant.participant().subjectType());
                statement.setString(7, participant.participant().subjectId());
                statement.setBigDecimal(8, participant.score().amount());
                statement.addBatch();
            }
            if (!ranked.isEmpty()) statement.executeBatch();
        }
    }

    @Override
    public Optional<RankingSnapshot> findLatest(LeaderboardScope scope, LeaderboardId leaderboardId) {
        return find(scope, leaderboardId, null);
    }

    @Override
    public Optional<RankingSnapshot> findVersion(LeaderboardScope scope, LeaderboardId leaderboardId,
                                                  long version) {
        if (version < 1) throw new IllegalArgumentException("version must be positive");
        return find(scope, leaderboardId, version);
    }

    private Optional<RankingSnapshot> find(LeaderboardScope scope, LeaderboardId leaderboardId,
                                           Long requestedVersion) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(leaderboardId, "leaderboardId");
        String sql = """
                SELECT snapshot_version, source_revision, ranking_direction, tie_policy, created_at
                FROM leaderboard_ranking_snapshot
                WHERE tenant_id = ? AND leaderboard_id = ?
                """ + (requestedVersion == null
                ? " ORDER BY snapshot_version DESC LIMIT 1"
                : " AND snapshot_version = ?");
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            if (requestedVersion != null) statement.setLong(3, requestedVersion);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                long version = rs.getLong("snapshot_version");
                RankingDirection direction = RankingDirection.valueOf(rs.getString("ranking_direction"));
                TiePolicy tiePolicy = TiePolicy.valueOf(rs.getString("tie_policy"));
                long sourceRevision = rs.getLong("source_revision");
                Instant createdAt = rs.getTimestamp("created_at").toInstant();
                List<RankingEngine.RankedParticipant> participants =
                        loadSnapshotEntries(connection, scope, leaderboardId, version);
                return Optional.of(new RankingSnapshot(scope, leaderboardId, version, sourceRevision,
                        direction, tiePolicy, createdAt, participants));
            }
        } catch (SQLException failure) {
            throw new ScoreLedgerPersistenceException("Unable to read ranking snapshot", failure);
        }
    }

    @Override
    public boolean isCurrent(LeaderboardScope scope, LeaderboardId leaderboardId, long version) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(leaderboardId, "leaderboardId");
        if (version < 1) throw new IllegalArgumentException("version must be positive");
        String sql = """
                SELECT s.source_revision = COALESCE(r.revision, 0) AS is_current
                FROM leaderboard_ranking_snapshot s
                LEFT JOIN leaderboard_score_ledger_revision r
                  ON r.tenant_id = s.tenant_id AND r.leaderboard_id = s.leaderboard_id
                WHERE s.tenant_id = ? AND s.leaderboard_id = ? AND s.snapshot_version = ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            statement.setLong(3, version);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getBoolean("is_current");
            }
        } catch (SQLException failure) {
            throw new ScoreLedgerPersistenceException("Unable to determine ranking snapshot freshness", failure);
        }
    }

    private List<RankingEngine.RankedParticipant> loadSnapshotEntries(
            Connection connection, LeaderboardScope scope, LeaderboardId leaderboardId,
            long version) throws SQLException {
        String sql = """
                SELECT rank_value, position_value, participant_type, participant_id, score_value
                FROM leaderboard_ranking_snapshot_entry
                WHERE tenant_id = ? AND leaderboard_id = ? AND snapshot_version = ?
                ORDER BY position_value
                """;
        List<RankingEngine.RankedParticipant> entries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, scope.tenantId());
            statement.setObject(2, leaderboardId.value());
            statement.setLong(3, version);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    entries.add(new RankingEngine.RankedParticipant(
                            rs.getLong("rank_value"), rs.getLong("position_value"),
                            new ParticipantRef(rs.getString("participant_type"), rs.getString("participant_id")),
                            new ScoreValue(rs.getBigDecimal("score_value"))));
                }
            }
        }
        return List.copyOf(entries);
    }

    private static void rollback(Connection connection, Throwable failure) {
        try { connection.rollback(); } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }
}
