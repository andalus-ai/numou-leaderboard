package tech.kayys.numou.leaderboard.domain;
import java.time.Instant;
import java.util.Objects;
/** Immutable movement. Corrections append compensating entries. */
public record ScoreEntry(ScoreEntryId id,LeaderboardId leaderboardId,LeaderboardScope scope,ParticipantRef participant,
 ScoreEntryKind kind,ScoreValue value,SourceReference source,IdempotencyKey idempotencyKey,ScoreEntryId reversesEntryId,
 String reason,Instant effectiveAt,Instant recordedAt) {
 public ScoreEntry {
  Objects.requireNonNull(id);Objects.requireNonNull(leaderboardId);Objects.requireNonNull(scope);Objects.requireNonNull(participant);
  Objects.requireNonNull(kind);Objects.requireNonNull(value);Objects.requireNonNull(source);Objects.requireNonNull(idempotencyKey);
  Objects.requireNonNull(effectiveAt);Objects.requireNonNull(recordedAt);
  if(value.isZero())throw new IllegalArgumentException("zero movements are not allowed");
  if(kind==ScoreEntryKind.REVERSAL){Objects.requireNonNull(reversesEntryId);text(reason);} else if(reversesEntryId!=null)throw new IllegalArgumentException("only reversal has target");
  if(kind==ScoreEntryKind.ADJUSTMENT)text(reason);
 }
 public static ScoreEntry contribution(ScoreEntryId id,LeaderboardId board,LeaderboardScope scope,ParticipantRef p,ScoreValue v,SourceReference src,IdempotencyKey key,Instant effective,Instant recorded){
  return new ScoreEntry(id,board,scope,p,ScoreEntryKind.CONTRIBUTION,v,src,key,null,null,effective,recorded);
 }
 public static ScoreEntry adjustment(ScoreEntryId id,LeaderboardId board,LeaderboardScope scope,ParticipantRef p,ScoreValue v,SourceReference src,IdempotencyKey key,String reason,Instant effective,Instant recorded){
  return new ScoreEntry(id,board,scope,p,ScoreEntryKind.ADJUSTMENT,v,src,key,null,reason,effective,recorded);
 }
 public static ScoreEntry reversal(ScoreEntryId id,ScoreEntry original,SourceReference src,IdempotencyKey key,String reason,Instant effective,Instant recorded){
  Objects.requireNonNull(original);if(original.kind()==ScoreEntryKind.REVERSAL)throw new IllegalArgumentException("cannot reverse a reversal");
  return new ScoreEntry(id,original.leaderboardId(),original.scope(),original.participant(),ScoreEntryKind.REVERSAL,original.value().negate(),src,key,original.id(),reason,effective,recorded);
 }
 /** Caller-intent equality deliberately excludes generated ID and ingestion timestamp. */
 public boolean sameBusinessPayload(ScoreEntry o){return o!=null&&leaderboardId.equals(o.leaderboardId)&&scope.equals(o.scope)&&participant.equals(o.participant)&&kind==o.kind&&value.compareTo(o.value)==0&&source.equals(o.source)&&Objects.equals(reversesEntryId,o.reversesEntryId)&&Objects.equals(reason,o.reason)&&effectiveAt.equals(o.effectiveAt);}
 private static void text(String v){Objects.requireNonNull(v,"reason");if(v.trim().isEmpty())throw new IllegalArgumentException("reason must not be blank");}
}
