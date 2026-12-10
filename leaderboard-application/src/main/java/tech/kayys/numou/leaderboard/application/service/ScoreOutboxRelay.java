package tech.kayys.numou.leaderboard.application.service;
import tech.kayys.numou.leaderboard.application.port.out.*;
import tech.kayys.numou.leaderboard.domain.LeaderboardScope;
import java.time.Duration; import java.util.Objects;
/** Broker-neutral at-least-once relay. Consumers must deduplicate by event ID. */
public final class ScoreOutboxRelay {
 private final ScoreOutboxPort outbox; private final ScoreEventPublisher publisher;
 private final int batchSize,maxAttempts; private final Duration lease,baseDelay;
 public ScoreOutboxRelay(ScoreOutboxPort outbox,ScoreEventPublisher publisher,int batchSize,Duration lease,int maxAttempts,Duration baseDelay) {
  this.outbox=Objects.requireNonNull(outbox); this.publisher=Objects.requireNonNull(publisher);
  if(batchSize<1||batchSize>500) throw new IllegalArgumentException("batchSize must be 1..500");
  if(maxAttempts<1) throw new IllegalArgumentException("maxAttempts must be positive");
  this.batchSize=batchSize; this.lease=positive(lease,"lease"); this.maxAttempts=maxAttempts; this.baseDelay=positive(baseDelay,"baseDelay");
 }
 public RelayResult runOnce(LeaderboardScope scope) {
  Objects.requireNonNull(scope); int published=0,failed=0,fenced=0;
  for(ClaimedScoreEvent event:outbox.claim(scope,batchSize,lease)) {
   try { publisher.publish(event.eventId(),event.payload()); if(outbox.markPublished(event.eventId(),event.leaseToken())) published++; else fenced++; }
   catch(RuntimeException failure) { String message=failure.getMessage(); if(message==null||message.isBlank()) message=failure.getClass().getSimpleName(); if(outbox.recordFailure(event.eventId(),event.leaseToken(),message,maxAttempts,baseDelay)) failed++; else fenced++; }
  }
  return new RelayResult(published,failed,fenced);
 }
 private static Duration positive(Duration d,String name) { Objects.requireNonNull(d,name); if(d.isZero()||d.isNegative()||d.toMillis()<1) throw new IllegalArgumentException(name+" must be at least one millisecond"); return d; }
 public record RelayResult(int published,int failed,int fenced) { public int processed(){return published+failed+fenced;} }
}