package tech.kayys.numou.leaderboard.domain;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
class ScoreLedgerTest {
 private final Instant t=Instant.parse("2026-01-01T00:00:00Z");private final LeaderboardId b=LeaderboardId.newId();
 private final LeaderboardScope s=new LeaderboardScope("tenant-a");private final ParticipantRef p=new ParticipantRef("driver","d-1");
 private final ScoreLedger ledger=new ScoreLedger(b,s,"driver");
 private ScoreEntry entry(String key,String amount){return ScoreEntry.contribution(ScoreEntryId.newId(),b,s,p,ScoreValue.of(amount),new SourceReference("trip","trip-1"),new IdempotencyKey(key),t,t.plusSeconds(1));}
 @Test void sumsExactScores(){ledger.append(entry("a","0.1"));ledger.append(entry("b","0.2"));assertThat(ledger.totalFor(p).amount()).isEqualByComparingTo("0.3");}
 @Test void semanticRetryIgnoresGeneratedIdAndRecordedAt(){ScoreEntry first=entry("same","5");ScoreEntry retry=ScoreEntry.contribution(ScoreEntryId.newId(),b,s,p,ScoreValue.of("5.0"),first.source(),first.idempotencyKey(),t,t.plusSeconds(9));ledger.append(first);assertThat(ledger.append(retry)).isSameAs(first);assertThat(ledger.entries()).hasSize(1);}
 @Test void rejectsKeyCollision(){ledger.append(entry("same","5"));assertThatThrownBy(()->ledger.append(entry("same","6"))).isInstanceOf(IdempotencyConflictException.class);}
 @Test void rejectsTenantAndSubjectMismatch(){ScoreEntry foreign=ScoreEntry.contribution(ScoreEntryId.newId(),b,new LeaderboardScope("tenant-b"),p,ScoreValue.of("1"),new SourceReference("trip","x"),new IdempotencyKey("foreign"),t,t);assertThatThrownBy(()->ledger.append(foreign)).isInstanceOf(IllegalArgumentException.class);}
 @Test void reversalMustBeExactAndUnique(){ScoreEntry original=ledger.append(entry("orig","2.5"));ScoreEntry rev=ScoreEntry.reversal(ScoreEntryId.newId(),original,new SourceReference("admin","case"),new IdempotencyKey("rev1"),"invalid event",t,t.plusSeconds(1));ledger.append(rev);assertThat(ledger.totalFor(p).amount()).isEqualByComparingTo("0");ScoreEntry second=ScoreEntry.reversal(ScoreEntryId.newId(),original,new SourceReference("admin","case2"),new IdempotencyKey("rev2"),"duplicate",t,t.plusSeconds(1));assertThatThrownBy(()->ledger.append(second)).isInstanceOf(IllegalArgumentException.class);}
}
