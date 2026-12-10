package tech.kayys.numou.leaderboard.application.port.out;
import java.time.Instant; import java.util.Objects; import java.util.UUID;
/** Operational metadata for a permanently failed score event; payload is intentionally omitted. */
public record DeadLetterScoreEvent(UUID eventId, UUID leaderboardId, UUID scoreEntryId, int attempts, String lastError, Instant occurredAt) {
 public DeadLetterScoreEvent { Objects.requireNonNull(eventId); Objects.requireNonNull(leaderboardId); Objects.requireNonNull(scoreEntryId); Objects.requireNonNull(occurredAt); if(attempts<1) throw new IllegalArgumentException("attempts must be positive"); }
}