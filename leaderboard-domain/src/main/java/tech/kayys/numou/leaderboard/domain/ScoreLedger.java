package tech.kayys.numou.leaderboard.domain;
import java.util.*;
/** In-memory reference model only; durable idempotency belongs in the JDBC transaction. */
public final class ScoreLedger{
 public enum AppendStatus{APPENDED,DUPLICATE}
 public record AppendResult(AppendStatus status,ScoreEntry entry){public AppendResult{Objects.requireNonNull(status);Objects.requireNonNull(entry);}}
 private final LeaderboardId board;private final LeaderboardScope scope;private final String participantType;
 private final Map<ScoreEntryId,ScoreEntry> entries=new LinkedHashMap<>();private final Map<IdempotencyKey,ScoreEntry> byKey=new LinkedHashMap<>();private final Map<ScoreEntryId,ScoreEntry> reversals=new LinkedHashMap<>();
 public ScoreLedger(LeaderboardId board,LeaderboardScope scope,String participantType){this.board=Objects.requireNonNull(board);this.scope=Objects.requireNonNull(scope);Objects.requireNonNull(participantType);this.participantType=participantType.trim();if(this.participantType.isEmpty())throw new IllegalArgumentException("participantType blank");}
 public AppendResult append(ScoreEntry candidate){
  Objects.requireNonNull(candidate);ScoreEntry old=byKey.get(candidate.idempotencyKey());if(old!=null){if(old.sameIdempotentPayload(candidate))return new AppendResult(AppendStatus.DUPLICATE,old);throw new IllegalStateException("idempotency key reused for a different payload");}
  if(!board.equals(candidate.leaderboardId())||!scope.equals(candidate.scope()))throw new IllegalArgumentException("tenant/leaderboard mismatch");
  if(!participantType.equals(candidate.participant().subjectType()))throw new IllegalArgumentException("participant type mismatch");
  if(entries.containsKey(candidate.id()))throw new IllegalStateException("duplicate score entry ID");
  ScoreEntry original=null;if(candidate.kind()==ScoreEntryKind.REVERSAL){original=entries.get(candidate.reversesEntryId());if(original==null)throw new IllegalArgumentException("reversal target missing");if(original.kind()==ScoreEntryKind.REVERSAL||reversals.containsKey(original.id()))throw new IllegalStateException("target already reversed or is a reversal");if(!original.participant().equals(candidate.participant())||original.value().negate().compareTo(candidate.value())!=0)throw new IllegalArgumentException("reversal must negate original for same participant");}
  entries.put(candidate.id(),candidate);byKey.put(candidate.idempotencyKey(),candidate);if(original!=null)reversals.put(original.id(),candidate);return new AppendResult(AppendStatus.APPENDED,candidate);
 }
 public ScoreValue totalFor(ParticipantRef p){Objects.requireNonNull(p);if(!participantType.equals(p.subjectType()))throw new IllegalArgumentException("participant type mismatch");ScoreValue total=ScoreValue.of(0);for(ScoreEntry e:entries.values())if(e.participant().equals(p))total=total.plus(e.value());return total;}
 public List<ScoreEntry> entries(){return List.copyOf(entries.values());}public int size(){return entries.size();}
}
