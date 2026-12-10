package tech.kayys.numou.leaderboard.domain;
import java.time.Instant;
import java.util.Objects;
/** Immutable score movement; corrections append compensating entries. */
public record ScoreEntry(ScoreEntryId id,LeaderboardId leaderboardId,LeaderboardScope scope,ParticipantRef participant,ScoreEntryKind kind,ScoreValue value,SourceReference source,IdempotencyKey idempotencyKey,ScoreEntryId reversesEntryId,String reason,Instant effectiveAt,Instant recordedAt){
 public ScoreEntry{
  Objects.requireNonNull(id);Objects.requireNonNull(leaderboardId);Objects.requireNonNull(scope);Objects.requireNonNull(participant);Objects.requireNonNull(kind);Objects.requireNonNull(value);Objects.requireNonNull(source);Objects.requireNonNull(idempotencyKey);Objects.requireNonNull(effectiveAt);Objects.requireNonNull(recordedAt);
  if(value.amount().signum()==0)throw new IllegalArgumentException("score entry value must not be zero");
  if(kind==ScoreEntryKind.REVERSAL&&reversesEntryId==null)throw new IllegalArgumentException("reversal must reference target");
  if(kind!=ScoreEntryKind.REVERSAL&&reversesEntryId!=null)throw new IllegalArgumentException("only reversals have a target");
  if(kind==ScoreEntryKind.ADJUSTMENT)reason=text(reason);else if(reason!=null){reason=reason.trim();if(reason.isEmpty())reason=null;if(reason!=null&&reason.length()>500)throw new IllegalArgumentException("reason exceeds 500 chars");}
 }
 public static ScoreEntry contribution(ScoreEntryId id,LeaderboardId board,LeaderboardScope scope,ParticipantRef p,ScoreValue v,SourceReference src,IdempotencyKey key,Instant effective,Instant recorded){return new ScoreEntry(id,board,scope,p,ScoreEntryKind.CONTRIBUTION,v,src,key,null,null,effective,recorded);}
 public static ScoreEntry adjustment(ScoreEntryId id,LeaderboardId board,LeaderboardScope scope,ParticipantRef p,ScoreValue v,SourceReference src,IdempotencyKey key,String reason,Instant effective,Instant recorded){return new ScoreEntry(id,board,scope,p,ScoreEntryKind.ADJUSTMENT,v,src,key,null,reason,effective,recorded);}
 public static ScoreEntry reversal(ScoreEntryId id,ScoreEntry original,SourceReference src,IdempotencyKey key,Instant effective,Instant recorded){Objects.requireNonNull(original);if(original.kind()==ScoreEntryKind.REVERSAL)throw new IllegalArgumentException("cannot reverse a reversal");return new ScoreEntry(id,original.leaderboardId(),original.scope(),original.participant(),ScoreEntryKind.REVERSAL,original.value().negate(),src,key,original.id(),"Reversal of "+original.id().value(),effective,recorded);}
 public boolean sameIdempotentPayload(ScoreEntry o){return o!=null&&leaderboardId.equals(o.leaderboardId)&&scope.equals(o.scope)&&participant.equals(o.participant)&&kind==o.kind&&value.compareTo(o.value)==0&&source.equals(o.source)&&idempotencyKey.equals(o.idempotencyKey)&&Objects.equals(reversesEntryId,o.reversesEntryId)&&Objects.equals(reason,o.reason)&&effectiveAt.equals(o.effectiveAt);}
 private static String text(String v){Objects.requireNonNull(v,"reason");String n=v.trim();if(n.isEmpty()||n.length()>500)throw new IllegalArgumentException("reason must contain 1..500 characters");return n;}
}
