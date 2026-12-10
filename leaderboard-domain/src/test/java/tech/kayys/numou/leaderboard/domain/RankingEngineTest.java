package tech.kayys.numou.leaderboard.domain;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RankingEngineTest {
    private static final ParticipantRef ALICE = new ParticipantRef("person", "alice");
    private static final ParticipantRef BOB = new ParticipantRef("person", "bob");
    private static final ParticipantRef CAROL = new ParticipantRef("person", "carol");
    private static final ParticipantRef DAVE = new ParticipantRef("person", "dave");

    @Test void competitionRankingUsesGapsAfterTies() {
        var result = RankingEngine.rank(List.of(c("alice", "100"), c("bob", "100"), c("carol", "80"), c("dave", "60")),
                RankingDirection.DESCENDING, TiePolicy.COMPETITION);
        assertThat(result).extracting(RankingEngine.RankedParticipant::rank).containsExactly(1L, 1L, 3L, 4L);
        assertThat(result).extracting(RankingEngine.RankedParticipant::position).containsExactly(1L, 2L, 3L, 4L);
    }

    @Test void denseRankingDoesNotLeaveGapsAfterTies() {
        var result = RankingEngine.rank(List.of(c("alice", "100"), c("bob", "100"), c("carol", "80"), c("dave", "60")),
                RankingDirection.DESCENDING, TiePolicy.DENSE);
        assertThat(result).extracting(RankingEngine.RankedParticipant::rank).containsExactly(1L, 1L, 2L, 3L);
    }

    @Test void ordinalRankingIsIndependentOfInputOrder() {
        var input = List.of(new RankingEngine.Candidate(BOB, ScoreValue.of("50")),
                new RankingEngine.Candidate(ALICE, ScoreValue.of("50")));
        var first = RankingEngine.rank(input, RankingDirection.DESCENDING, TiePolicy.ORDINAL);
        var second = RankingEngine.rank(List.of(input.get(1), input.get(0)), RankingDirection.DESCENDING, TiePolicy.ORDINAL);
        assertThat(first).isEqualTo(second);
        assertThat(first).extracting(RankingEngine.RankedParticipant::participant).containsExactly(ALICE, BOB);
        assertThat(first).extracting(RankingEngine.RankedParticipant::rank).containsExactly(1L, 2L);
    }

    @Test void ascendingRankingOrdersLowerScoresFirst() {
        var result = RankingEngine.rank(List.of(c("alice", "8"), c("bob", "2"), c("carol", "5")),
                RankingDirection.ASCENDING, TiePolicy.COMPETITION);
        assertThat(result).extracting(RankingEngine.RankedParticipant::participant)
                .containsExactly(BOB, CAROL, ALICE);
    }

    @Test void emptyInputProducesEmptyRanking() {
        assertThat(RankingEngine.rank(List.of(), RankingDirection.DESCENDING, TiePolicy.COMPETITION)).isEmpty();
    }

    @Test void duplicateParticipantIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                RankingEngine.rank(List.of(c("alice", "10"), c("alice", "20")),
                        RankingDirection.DESCENDING, TiePolicy.DENSE));
    }

    private static RankingEngine.Candidate c(String id, String score) {
        return new RankingEngine.Candidate(new ParticipantRef("person", id), ScoreValue.of(score));
    }
}
