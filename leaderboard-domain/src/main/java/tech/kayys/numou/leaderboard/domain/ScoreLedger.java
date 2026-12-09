package tech.kayys.numou.leaderboard.domain;
import java.util.*;
/**
 * In-memory reference model for invariants only. Not durable concurrency control;
 * production idempotency belongs in the M3 database transaction and unique constraints.
 */
public final class ScoreLedger {
 private final LeaderboardId board;private final LeaderboardScope scope;private final String subjectType;
 private final Map<IdempotencyKey,ScoreEntry> keys=new HashMap<>();private final Map<ScoreEntryId,ScoreEntry> ids=new HashMap<>();
 private final Set<ScoreEntryId> reversed=new HashSet<>();private final List<ScoreEntry> entries=new ArrayList<>();
 public ScoreLedger(LeaderboardId board,LeaderboardScope scope,String subjectType){
  this.board=Objects.requireNonNull(board);this.scope=Objects.requireNonNull(scope);Objects.requireNonNull(subjectType);
  this.subjectType=subjectType.trim();if(this.subjectType.isEmpty())throw new IllegalArgumentException("subjectType blank");
 }
 public synchronized ScoreEntry append(ScoreEntry candidate){
  Objects.requireNonNull(candidate);ScoreEntry old=keys.get(candidate.idempotencyKey());
  if(old!=null){if(old.sameBusinessPayload(candidate))return old;throw new IdempotencyConflictException(candidate.idempotencyKey());}
  if(!board.equals(candidate.leaderboardId())||!scope.equals(candidate.scope()))throw new IllegalArgumentException("tenant/leaderboard mismatch");
  if(!subjectType.equals(candidate.participant().subjectType()))throw new IllegalArgumentException("participant type mismatch");
  if(ids.containsKey(candidate.id()))throw new IllegalArgumentException("duplicate entry ID");
  ScoreEntry original=null;
  if(candidate.kind()==ScoreEntryKind.REVERSAL){
   original=ids.get(candidate.reversesEntryId());if(original==null)throw new IllegalArgumentException("reversal target missing");
   if(original.kind()==ScoreEntryKind.REVERSAL||!original.participant().equals(candidate.participant())||original.value().compareTo(candidate.value().negate())!=0)
    throw new IllegalArgumentException("invalid reversal target, participant or amount");
   if(reversed.contains(original.id()))throw new IllegalArgumentException("entry already reversed");
  }
  keys.put(candidate.idempotencyKey(),candidate);ids.put(candidate.id(),candidate);entries.add(candidate);
  if(original!=null)reversed.add(original.id());return candidate;
 }
 public synchronized ScoreValue totalFor(ParticipantRef p){return entries.stream().filter(e->e.participant().equals(p)).map(ScoreEntry::value).reduce(ScoreValue.ZERO,ScoreValue::plus);}
 public synchronized List<ScoreEntry> entries(){return List.copyOf(entries);}
}
