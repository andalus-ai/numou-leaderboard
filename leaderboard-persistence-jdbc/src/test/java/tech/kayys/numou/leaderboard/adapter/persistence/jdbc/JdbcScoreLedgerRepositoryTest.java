package tech.kayys.numou.leaderboard.adapter.persistence.jdbc;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tech.kayys.numou.leaderboard.domain.*;

import org.postgresql.ds.PGSimpleDataSource;
import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class JdbcScoreLedgerRepositoryTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    private JdbcScoreLedgerRepository repository;
    private JdbcScoreOutboxStore outbox;
    private DataSource source;
    private final LeaderboardId board = LeaderboardId.of(UUID.fromString(
            "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"));
    private final LeaderboardScope tenant = new LeaderboardScope("tenant-a");
    private final ParticipantRef participant = new ParticipantRef("driver", "driver-7");
    private static final Instant NOW = Instant.parse("2026-11-20T00:00:00Z");

    @BeforeEach
    void setUp() throws Exception {
        PGSimpleDataSource pg = new PGSimpleDataSource();
        pg.setURL(POSTGRES.getJdbcUrl());
        pg.setUser(POSTGRES.getUsername());
        pg.setPassword(POSTGRES.getPassword());
        source = pg;
        resetSchema(source);
        repository = new JdbcScoreLedgerRepository(source);
        outbox = new JdbcScoreOutboxStore(source);
    }

    private void resetSchema(DataSource source) throws Exception {
        String v1 = migration("/db/migration/V1__leaderboard_score_ledger.sql");
        String v2 = migration("/db/migration/V2__leaderboard_score_outbox.sql");
        try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS leaderboard_score_outbox CASCADE");
            statement.execute("DROP TABLE IF EXISTS leaderboard_score_entry CASCADE");
            statement.execute("DROP FUNCTION IF EXISTS leaderboard_score_validate_reversal() CASCADE");
            statement.execute("DROP FUNCTION IF EXISTS leaderboard_score_reject_mutation() CASCADE");
            statement.execute(v1);
            statement.execute(v2);
        }
    }

    private String migration(String path) throws Exception {
        try (InputStream stream = getClass().getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("migration missing: " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private ScoreEntry contribution(String key, String value, Instant recordedAt) {
        return ScoreEntry.contribution(ScoreEntryId.newId(), board, tenant, participant,
                ScoreValue.of(value), new SourceReference("mobility.trip", "trip-99"),
                new IdempotencyKey(key), NOW, recordedAt);
    }

    @Test
    void appendsPersistsAndAggregatesAcrossConnections() {
        ScoreEntry first = contribution("trip-99", "12.25", NOW);
        ScoreEntry second = contribution("trip-100", "0.75", NOW);
        assertThat(repository.append(first).status()).isEqualTo(ScoreLedger.AppendStatus.APPENDED);
        assertThat(repository.append(second).status()).isEqualTo(ScoreLedger.AppendStatus.APPENDED);
        assertThat(repository.totalFor(tenant, board, participant)).isEqualTo(ScoreValue.of("13"));
        assertThat(repository.findByIdempotencyKey(tenant, board, new IdempotencyKey("trip-99")))
                .contains(first);
    }

    @Test
    void duplicateDeliveryWithNewGeneratedIdIsIdempotentAndDoesNotDuplicateEvent() throws Exception {
        ScoreEntry first = contribution("event-1", "10", NOW);
        ScoreEntry retry = contribution("event-1", "10", NOW.plusSeconds(4));
        assertThat(repository.append(first).status()).isEqualTo(ScoreLedger.AppendStatus.APPENDED);
        assertThat(repository.append(retry).status()).isEqualTo(ScoreLedger.AppendStatus.DUPLICATE);
        assertThat(repository.totalFor(tenant, board, participant)).isEqualTo(ScoreValue.of("10"));
        assertThat(count("leaderboard_score_outbox")).isEqualTo(1);
    }

    @Test
    void scoreAndOutboxRollbackTogetherWhenOutboxInsertFails() throws Exception {
        try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE OR REPLACE FUNCTION reject_score_outbox_insert() RETURNS trigger AS $$
                    BEGIN RAISE EXCEPTION 'forced outbox failure'; END;
                    $$ LANGUAGE plpgsql
                    """);
            statement.execute("""
                    CREATE TRIGGER trg_test_reject_outbox BEFORE INSERT ON leaderboard_score_outbox
                    FOR EACH ROW EXECUTE FUNCTION reject_score_outbox_insert()
                    """);
        }
        ScoreEntry entry = contribution("rollback-event", "4", NOW);
        assertThatThrownBy(() -> repository.append(entry))
                .isInstanceOf(ScoreLedgerPersistenceException.class);
        assertThat(count("leaderboard_score_entry")).isZero();
        assertThat(count("leaderboard_score_outbox")).isZero();
    }

    @Test
    void claimsAndFencesDeliveryAndMovesFailuresBackToPending() {
        ScoreEntry entry = contribution("claim-event", "3", NOW);
        repository.append(entry);
        var claimed = outbox.claim(tenant, 10, Duration.ofSeconds(30));
        assertThat(claimed).hasSize(1);
        var message = claimed.getFirst();
        assertThat(message.payload()).contains("leaderboard.score-entry-appended");
        assertThat(outbox.markPublished(message.eventId(), UUID.randomUUID())).isFalse();
        assertThat(outbox.recordFailure(message.eventId(), message.leaseToken(),
                "temporary broker outage", 5, Duration.ofSeconds(1))).isTrue();
        var retried = outbox.claim(tenant, 10, Duration.ofSeconds(30));
        assertThat(retried).hasSize(1);
        assertThat(outbox.markPublished(message.eventId(), message.leaseToken())).isFalse();
        assertThat(outbox.markPublished(retried.getFirst().eventId(), retried.getFirst().leaseToken())).isTrue();
        assertThat(outbox.claim(tenant, 10, Duration.ofSeconds(30))).isEmpty();
    }

    @Test
    void databaseRejectsUpdatesAndDeletes() throws Exception {
        ScoreEntry entry = contribution("event-3", "5", NOW);
        repository.append(entry);
        try (Connection connection = POSTGRES.createConnection(""); Statement statement = connection.createStatement()) {
            assertThatThrownBy(() -> statement.executeUpdate(
                    "UPDATE leaderboard_score_entry SET score_value = 99 WHERE tenant_id = 'tenant-a'"))
                    .hasMessageContaining("append-only");
            assertThatThrownBy(() -> statement.executeUpdate(
                    "DELETE FROM leaderboard_score_entry WHERE tenant_id = 'tenant-a'"))
                    .hasMessageContaining("append-only");
        }
    }

    @Test
    void tenantScopeIsPartOfEveryReadKey() {
        repository.append(contribution("tenant-key", "7", NOW));
        assertThat(repository.totalFor(new LeaderboardScope("tenant-b"), board, participant))
                .isEqualTo(ScoreValue.of(0));
        assertThat(repository.findByIdempotencyKey(new LeaderboardScope("tenant-b"), board,
                new IdempotencyKey("tenant-key"))).isEmpty();
    }

    private int count(String table) throws Exception {
        try (Connection connection = source.getConnection();
             Statement statement = connection.createStatement();
             var rs = statement.executeQuery("SELECT count(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
