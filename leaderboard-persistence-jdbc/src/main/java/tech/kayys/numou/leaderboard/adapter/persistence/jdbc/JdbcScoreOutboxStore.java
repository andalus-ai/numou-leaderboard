package tech.kayys.numou.leaderboard.adapter.persistence.jdbc;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import tech.kayys.numou.leaderboard.domain.LeaderboardScope;

/**
 * PostgreSQL outbox claim/ack adapter. Claims use SKIP LOCKED and lease tokens;
 * delivery remains at-least-once and consumers must deduplicate by eventId.
 */
public final class JdbcScoreOutboxStore {
    private final DataSource dataSource;

    public JdbcScoreOutboxStore(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    public List<ScoreOutboxMessage> claim(LeaderboardScope scope, int limit, Duration lease) {
        Objects.requireNonNull(scope, "scope");
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be between 1 and 500");
        Objects.requireNonNull(lease, "lease");
        if (lease.isZero() || lease.isNegative()) throw new IllegalArgumentException("lease must be positive");
        UUID token = UUID.randomUUID();
        String sql = """
                WITH candidates AS (
                    SELECT event_id
                    FROM leaderboard_score_outbox
                    WHERE tenant_id = ? AND next_attempt_at <= now()
                      AND (delivery_status = 'PENDING'
                           OR (delivery_status = 'PROCESSING' AND lease_until < now()))
                    ORDER BY created_at, event_id
                    FOR UPDATE SKIP LOCKED
                    LIMIT ?
                )
                UPDATE leaderboard_score_outbox o
                   SET delivery_status = 'PROCESSING',
                       attempts = o.attempts + 1,
                       lease_until = now() + (? * interval '1 millisecond'),
                       lease_token = ?
                  FROM candidates c
                 WHERE o.event_id = c.event_id
                RETURNING o.event_id, o.payload::text AS payload, o.attempts
                """;
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, scope.tenantId());
                statement.setInt(2, limit);
                statement.setLong(3, lease.toMillis());
                statement.setObject(4, token);
                List<ScoreOutboxMessage> claimed = new ArrayList<>();
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) claimed.add(new ScoreOutboxMessage(
                            rs.getObject("event_id", UUID.class), rs.getString("payload"),
                            rs.getInt("attempts"), token));
                }
                connection.commit();
                return List.copyOf(claimed);
            } catch (SQLException | RuntimeException failure) {
                rollback(connection, failure);
                throw failure;
            }
        } catch (SQLException failure) {
            throw new ScoreLedgerPersistenceException("Unable to claim score outbox messages", failure);
        }
    }

    public boolean markPublished(UUID eventId, UUID leaseToken) {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(leaseToken, "leaseToken");
        String sql = """
                UPDATE leaderboard_score_outbox
                   SET delivery_status = 'PUBLISHED', published_at = now(),
                       lease_until = NULL, lease_token = NULL, last_error = NULL
                 WHERE event_id = ? AND delivery_status = 'PROCESSING' AND lease_token = ?
                """;
        return executeFencedUpdate(sql, eventId, leaseToken);
    }

    public boolean recordFailure(UUID eventId, UUID leaseToken, String error,
                                 int maxAttempts, Duration baseDelay) {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(leaseToken, "leaseToken");
        Objects.requireNonNull(baseDelay, "baseDelay");
        if (maxAttempts < 1 || baseDelay.isNegative() || baseDelay.isZero())
            throw new IllegalArgumentException("maxAttempts and baseDelay must be positive");
        String safeError = error == null ? "delivery failed" : error.substring(0, Math.min(error.length(), 2000));
        String sql = """
                UPDATE leaderboard_score_outbox
                   SET delivery_status = CASE WHEN attempts >= ? THEN 'DEAD' ELSE 'PENDING' END,
                       next_attempt_at = CASE WHEN attempts >= ? THEN next_attempt_at
                           ELSE now() + (LEAST(3600000, ? * power(2, LEAST(attempts - 1, 10))) * interval '1 millisecond') END,
                       lease_until = NULL, lease_token = NULL, last_error = ?
                 WHERE event_id = ? AND delivery_status = 'PROCESSING' AND lease_token = ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, maxAttempts);
            statement.setInt(2, maxAttempts);
            statement.setLong(3, Math.max(1, baseDelay.toMillis()));
            statement.setString(4, safeError);
            statement.setObject(5, eventId);
            statement.setObject(6, leaseToken);
            return statement.executeUpdate() == 1;
        } catch (SQLException failure) {
            throw new ScoreLedgerPersistenceException("Unable to record score outbox failure", failure);
        }
    }

    private boolean executeFencedUpdate(String sql, UUID eventId, UUID token) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, eventId);
            statement.setObject(2, token);
            return statement.executeUpdate() == 1;
        } catch (SQLException failure) {
            throw new ScoreLedgerPersistenceException("Unable to update score outbox delivery", failure);
        }
    }

    private static void rollback(Connection connection, Throwable failure) {
        try { connection.rollback(); } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }
}
