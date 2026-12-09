package tech.kayys.numou.leaderboard.domain;
public final class IdempotencyConflictException extends IllegalStateException {
 public IdempotencyConflictException(IdempotencyKey key){super("Idempotency key reused with a different payload: "+key.value());}
}
