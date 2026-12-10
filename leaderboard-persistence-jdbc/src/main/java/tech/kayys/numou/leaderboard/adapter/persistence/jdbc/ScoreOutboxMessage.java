package tech.kayys.numou.leaderboard.adapter.persistence.jdbc;

import java.util.Objects;
import java.util.UUID;

/** Claimed immutable event envelope. The lease token fences stale workers. */
public record ScoreOutboxMessage(UUID eventId, String payload, int attempts, UUID leaseToken) {
    public ScoreOutboxMessage {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(leaseToken, "leaseToken");
        if (attempts < 1) throw new IllegalArgumentException("attempts must be positive");
    }
}
