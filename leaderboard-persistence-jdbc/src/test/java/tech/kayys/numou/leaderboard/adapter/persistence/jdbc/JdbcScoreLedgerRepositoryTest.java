package tech.kayys.numou.leaderboard.adapter.persistence.jdbc;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tech.kayys.numou.leaderboard.domain.*;
import tech.kayys.numou.leaderboard.application.port.out.RankingSnapshot;

import org.postgresql.ds.PGSimpleDataSource;
import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
        String v3 = migration("/db/migration/V3__leaderboard_ranking_snapshots.sql");
        String v4 = migration("/db/migration/V4__leaderboard_score_ledger_revision.sql");
        String v5 = migration("/db/migration/V5__leaderboard_snapshot_source_revision.sql");
        try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS leaderboard_ranking_snapshot_entry CASCADE");
            statement.execute("DROP TABLE IF EXISTS leaderboard_ranking_snapshot CASCADE");
            statement.execute("DROP TABLE IF EXISTS leaderboard_ranking_snapshot_counter CASCADE");
            statement.execute("DROP TABLE IF EXISTS leaderboard_score_ledger_revision CASCADE");
            statement.execute("DROP TABLE IF EXISTS leaderboard_score_outbox CASCADE");
            statement.execute("DROP TABLE IF EXISTS leaderboard_score_entry CASCADE");
            statement.execute("DROP FUNCTION IF EXISTS leaderboard_score_validate_reversal() CASCADE");
            statement.execute("DROP FUNCTION IF EXISTS leaderboard_score_reject_mutation() CASCADE");
            statement.execute(v1);
            statement.execute(v2);
            statement.execute(v3);
            statement.execute(v4);
            statement.execute(v5);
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
        assertThat(repository.currentRevision(tenant, board)).isEqualTo(2L);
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
        assertThat(repository.currentRevision(tenant, board)).isEqualTo(1L);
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
        assertThat(repository.currentRevision(tenant, board)).isZero();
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
                "temporary broker outage", 5, Duration.ofMillis(1))).isTrue();
        var retried = outbox.claim(tenant, 10, Duration.ofSeconds(30));
        assertThat(retried).hasSize(1);
        assertThat(outbox.markPublished(message.eventId(), message.leaseToken())).isFalse();
        assertThat(outbox.markPublished(retried.getFirst().eventId(), retried.getFirst().leaseToken())).isTrue();
        assertThat(outbox.claim(tenant, 10, Duration.ofSeconds(30))).isEmpty();
    }


    @Test
    void deadLettersAreTenantScopedAndCanBeExplicitlyReplayed() {
        repository.append(contribution("dead-letter", "2", NOW));
        var claim = outbox.claim(tenant, 1, Duration.ofSeconds(30)).getFirst();
        assertThat(outbox.recordFailure(claim.eventId(), claim.leaseToken(),
                "permanent failure", 1, Duration.ofMillis(1))).isTrue();
        assertThat(outbox.deadLetters(tenant, 10)).hasSize(1);
        assertThat(outbox.deadLetters(new LeaderboardScope("tenant-b"), 10)).isEmpty();
        assertThat(outbox.replayDeadLetter(new LeaderboardScope("tenant-b"), claim.eventId())).isFalse();
        assertThat(outbox.replayDeadLetter(tenant, claim.eventId())).isTrue();
        assertThat(outbox.deadLetters(tenant, 10)).isEmpty();
        assertThat(outbox.claim(tenant, 1, Duration.ofSeconds(30))).hasSize(1);
    }

    @Test
    void concurrentCompetingReversalsCanOnlyAppendOneCompensation() throws Exception {
        ScoreEntry original = contribution("original-for-reversal", "9", NOW);
        repository.append(original);
        ScoreEntry first = ScoreEntry.reversal(ScoreEntryId.newId(), original,
                new SourceReference("admin.correction", "case-1"),
                new IdempotencyKey("reversal-attempt-1"), NOW, NOW.plusSeconds(1));
        ScoreEntry second = ScoreEntry.reversal(ScoreEntryId.newId(), original,
                new SourceReference("admin.correction", "case-2"),
                new IdempotencyKey("reversal-attempt-2"), NOW, NOW.plusSeconds(1));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> a = executor.submit(() -> appendAfterBarrier(first, ready, start));
            Future<Boolean> b = executor.submit(() -> appendAfterBarrier(second, ready, start));
            ready.await();
            start.countDown();
            int successes = (a.get() ? 1 : 0) + (b.get() ? 1 : 0);
            assertThat(successes).isEqualTo(1);
        }
        assertThat(repository.totalFor(tenant, board, participant)).isEqualTo(ScoreValue.of(0));
        assertThat(countReversals()).isEqualTo(1);
        assertThat(repository.currentRevision(tenant, board)).isEqualTo(2L);
    }

    private boolean appendAfterBarrier(ScoreEntry entry, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await();
        try {
            return repository.append(entry).status() == ScoreLedger.AppendStatus.APPENDED;
        } catch (ScoreLedgerPersistenceException expectedUniqueConflict) {
            return false;
        }
    }

    private int countReversals() throws Exception {
        try (Connection connection = source.getConnection();
             Statement statement = connection.createStatement();
             var rs = statement.executeQuery("SELECT count(*) FROM leaderboard_score_entry WHERE entry_kind = 'REVERSAL'")) {
            rs.next();
            return rs.getInt(1);
        }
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
        assertThat(repository.currentRevision(tenant, board)).isEqualTo(1L);
        assertThat(repository.currentRevision(new LeaderboardScope("tenant-b"), board)).isZero();
        assertThat(repository.currentRevision(tenant, LeaderboardId.newId())).isZero();
        assertThat(repository.findByIdempotencyKey(new LeaderboardScope("tenant-b"), board,
                new IdempotencyKey("tenant-key"))).isEmpty();
    }


    @Test
    void rebuildsVersionedSnapshotsAndPreservesHistoricalResults() {
        ParticipantRef alice = new ParticipantRef("driver", "alice");
        ParticipantRef bob = new ParticipantRef("driver", "bob");
        repository.append(ScoreEntry.contribution(ScoreEntryId.newId(), board, tenant, alice,
                ScoreValue.of("10"), new SourceReference("mobility.trip", "alice-1"),
                new IdempotencyKey("snapshot-alice-1"), NOW, NOW));
        repository.append(ScoreEntry.contribution(ScoreEntryId.newId(), board, tenant, bob,
                ScoreValue.of("10"), new SourceReference("mobility.trip", "bob-1"),
                new IdempotencyKey("snapshot-bob-1"), NOW, NOW));

        JdbcRankingSnapshotRepository snapshots = new JdbcRankingSnapshotRepository(source);
        var first = snapshots.rebuild(tenant, board, RankingDirection.DESCENDING, TiePolicy.COMPETITION);
        assertThat(first.version()).isEqualTo(1);
        assertThat(first.sourceRevision()).isEqualTo(2L);
        assertThat(snapshots.isCurrent(tenant, board, first.version())).isTrue();
        assertThat(first.participants()).extracting(RankingEngine.RankedParticipant::rank)
                .containsExactly(1L, 1L);

        repository.append(ScoreEntry.contribution(ScoreEntryId.newId(), board, tenant, alice,
                ScoreValue.of("5"), new SourceReference("mobility.trip", "alice-2"),
                new IdempotencyKey("snapshot-alice-2"), NOW, NOW));
        assertThat(snapshots.isCurrent(tenant, board, first.version())).isFalse();
        var second = snapshots.rebuild(tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE);
        assertThat(second.version()).isEqualTo(2);
        assertThat(second.sourceRevision()).isEqualTo(3L);
        assertThat(snapshots.isCurrent(tenant, board, second.version())).isTrue();
        assertThat(second.participants()).extracting(RankingEngine.RankedParticipant::score)
                .containsExactly(ScoreValue.of("15"), ScoreValue.of("10"));

        assertThat(snapshots.findVersion(tenant, board, 1)).contains(first);
        assertThat(snapshots.findLatest(tenant, board)).contains(second);
        assertThat(snapshots.findVersion(new LeaderboardScope("tenant-b"), board, 1)).isEmpty();
    }

    @Test
    void snapshotVersionSequenceIsIsolatedByTenantAndLeaderboard() {
        JdbcRankingSnapshotRepository snapshots = new JdbcRankingSnapshotRepository(source);
        assertThat(snapshots.rebuild(tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE).version())
                .isEqualTo(1);
        assertThat(snapshots.rebuild(new LeaderboardScope("tenant-b"), board,
                RankingDirection.DESCENDING, TiePolicy.DENSE).version()).isEqualTo(1);
        assertThat(snapshots.rebuild(tenant, LeaderboardId.newId(),
                RankingDirection.DESCENDING, TiePolicy.DENSE).version()).isEqualTo(1);
        assertThat(snapshots.findLatest(tenant, board)).isPresent();
    }

    @Test
    void emptyLedgerProducesAValidEmptySnapshot() {
        JdbcRankingSnapshotRepository snapshots = new JdbcRankingSnapshotRepository(source);
        var snapshot = snapshots.rebuild(tenant, board, RankingDirection.ASCENDING, TiePolicy.ORDINAL);
        assertThat(snapshot.participants()).isEmpty();
        assertThat(snapshot.sourceRevision()).isZero();
        assertThat(snapshots.isCurrent(tenant, board, snapshot.version())).isTrue();
        assertThat(snapshots.findLatest(tenant, board)).contains(snapshot);
    }


    @Test
    void concurrentAppendAndRebuildNeverPublishMismatchedSourceRevision() throws Exception {
        JdbcRankingSnapshotRepository snapshots = new JdbcRankingSnapshotRepository(source);
        ScoreEntry entry = contribution("append-during-snapshot", "6", NOW);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> append = executor.submit(() -> {
                ready.countDown();
                start.await();
                repository.append(entry);
                return null;
            });
            Future<RankingSnapshot> rebuild = executor.submit(() -> {
                ready.countDown();
                start.await();
                return snapshots.rebuild(tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE);
            });
            ready.await();
            start.countDown();
            append.get();
            RankingSnapshot snapshot = rebuild.get();
            assertThat(snapshot.sourceRevision()).isBetween(0L, 1L);
            if (snapshot.sourceRevision() == 0L) {
                assertThat(snapshot.participants()).isEmpty();
                assertThat(snapshots.isCurrent(tenant, board, snapshot.version())).isFalse();
            } else {
                assertThat(snapshot.participants()).hasSize(1);
                assertThat(snapshot.participants().getFirst().score()).isEqualTo(ScoreValue.of("6"));
                assertThat(snapshots.isCurrent(tenant, board, snapshot.version())).isTrue();
            }
            assertThat(repository.currentRevision(tenant, board)).isEqualTo(1L);
            var reconciled = snapshots.rebuild(tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE);
            assertThat(reconciled.sourceRevision()).isEqualTo(1L);
            assertThat(reconciled.participants()).hasSize(1);
            assertThat(snapshots.isCurrent(tenant, board, reconciled.version())).isTrue();
        }
    }

    @Test
    void failedSnapshotWriteRollsBackVersionHeaderAndRevisionLockRow() throws Exception {
        repository.append(contribution("snapshot-rollback", "8", NOW));
        try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE OR REPLACE FUNCTION reject_snapshot_entry_insert() RETURNS trigger AS $$
                    BEGIN RAISE EXCEPTION 'forced snapshot row failure'; END;
                    $ LANGUAGE plpgsql
                    """);
            statement.execute("""
                    CREATE TRIGGER trg_test_reject_snapshot_entry BEFORE INSERT ON leaderboard_ranking_snapshot_entry
                    FOR EACH ROW EXECUTE FUNCTION reject_snapshot_entry_insert()
                    """);
        }
        JdbcRankingSnapshotRepository snapshots = new JdbcRankingSnapshotRepository(source);
        assertThatThrownBy(() -> snapshots.rebuild(
                tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE))
                .isInstanceOf(ScoreLedgerPersistenceException.class);
        assertThat(count("leaderboard_ranking_snapshot")).isZero();
        assertThat(count("leaderboard_ranking_snapshot_counter")).isZero();

        try (Connection connection = source.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("DROP TRIGGER trg_test_reject_snapshot_entry ON leaderboard_ranking_snapshot_entry");
            statement.execute("DROP FUNCTION reject_snapshot_entry_insert()");
        }
        var successful = snapshots.rebuild(tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE);
        assertThat(successful.version()).isEqualTo(1L);
        assertThat(successful.sourceRevision()).isEqualTo(1L);
        assertThat(snapshots.isCurrent(tenant, board, successful.version())).isTrue();
    }

    @Test
    void concurrentRebuildsAllocateDistinctMonotonicVersions() throws Exception {
        JdbcRankingSnapshotRepository snapshots = new JdbcRankingSnapshotRepository(source);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Long> first = executor.submit(() -> snapshots.rebuild(
                    tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE).version());
            Future<Long> second = executor.submit(() -> snapshots.rebuild(
                    tenant, board, RankingDirection.DESCENDING, TiePolicy.DENSE).version());
            assertThat(java.util.List.of(first.get(), second.get()))
                    .containsExactlyInAnyOrder(1L, 2L);
        }
        assertThat(snapshots.findLatest(tenant, board)).get()
                .extracting(RankingSnapshot::version).isEqualTo(2L);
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
