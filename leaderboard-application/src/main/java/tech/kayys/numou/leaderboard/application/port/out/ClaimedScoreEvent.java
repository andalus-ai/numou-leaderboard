package tech.kayys.numou.leaderboard.application.port.out;
import java.util.Objects;
import java.util.UUID;
/** A leased event envelope. The lease token fences stale relay workers. */
public record ClaimedScoreEvent(UUID eventId, String payload, int attempts, UUID leaseToken) {
 public ClaimedScoreEvent { Objects.requireNonNull(eventId); Objects.requireNonNull(payload); Objects.requireNonNull(leaseToken); if(attempts<1) throw new IllegalArgumentException("attempts must be positive"); }
}