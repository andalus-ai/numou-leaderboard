package tech.kayys.numou.leaderboard.domain;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
class ScoreLedgerTest{
 private final Instant t=Instant.parse("2026-01-01T00:00:00Z");private final LeaderboardId b=LeaderboardId.newId();private final LeaderboardScope s=new LeaderboardScope("tenant-a");private final ParticipantRef p=new ParticipantRef("driver","d-1");private final ScoreLedger ledger=new ScoreLedger(b,s,"driver");
 private ScoreEntry e(String k,String v){return ScoreEntry.contribution(ScoreEntryId.newId(),b,s,p,ScoreValue.of(v),new SourceReference("trip","trip-1"),new IdempotencyKey(k),t,t.plusSeconds(1));}
 @Test void exactTotals(){ledger.append(e("a","0.1"));ledger.append(e("b","0.2"));assertThat(ledger.totalFor(p)).isEqualTo(ScoreValue.of("0.3"));}
 @Test void semanticRetryIgnoresGeneratedIdAndRecordedTime(){ScoreEntry first=e("retry","5");ScoreEntry again=ScoreEntry.contribution(ScoreEntryId.newId(),b,s,p,ScoreValue.of("5.0"),first.source(),first.idempotencyKey(),t,t.plusSeconds(9));assertThat(ledger.append(first).status()).isEqualTo(ScoreLedger.AppendStatus.APPENDED);assertThat(ledger.append(again).status()).isEqualTo(ScoreLedger.AppendStatus.DUPLICATE);assertThat(ledger.size()).isEqualTo(1);}
 @Test void keyCollisionFails(){ledger.append(e("key","2"));assertThatThrownBy(()->ledger.append(e("key","3"))).isInstanceOf(IllegalStateException.class);}
 @Test void reversalIsExactAndUnique(){ScoreEntry original=e("orig","2.5");ledger.append(original);ScoreEntry reversal=ScoreEntry.reversal(ScoreEntryId.newId(),original,new SourceReference("admin","case"),new IdempotencyKey("rev1"),t,t.plusSeconds(2));ledger.append(reversal);assertThat(ledger.totalFor(p)).isEqualTo(ScoreValue.of(0));ScoreEntry second=ScoreEntry.reversal(ScoreEntryId.newId(),original,new SourceReference("admin","case2"),new IdempotencyKey("rev2"),t,t.plusSeconds(2));assertThatThrownBy(()->ledger.append(second)).isInstanceOf(IllegalStateException.class);}
}
