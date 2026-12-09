package tech.kayys.numou.leaderboard.domain;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
class LeaderboardTest {
 private final Instant created=Instant.parse("2026-01-01T00:00:00Z");
 private Leaderboard board(){return Leaderboard.create(LeaderboardId.newId(),new LeaderboardScope("t1"),"Top drivers","driver",new ScorePolicyRef("trip-points",1),RankingDirection.DESCENDING,TiePolicy.COMPETITION,created);}
 @Test void lifecycleRetainsFirstActivation(){Leaderboard b=board();Instant first=created.plusSeconds(10);b.activate(first);b.pause();b.activate(first.plusSeconds(5));b.complete(first.plusSeconds(30));b.archive();assertThat(b.status()).isEqualTo(LeaderboardStatus.ARCHIVED);assertThat(b.activatedAt()).isEqualTo(first);}
 @Test void rejectsIllegalTransitionAndEarlyActivation(){assertThatThrownBy(()->board().pause()).isInstanceOf(IllegalStateException.class);assertThatThrownBy(()->board().activate(created.minusSeconds(1))).isInstanceOf(IllegalArgumentException.class);}
}
