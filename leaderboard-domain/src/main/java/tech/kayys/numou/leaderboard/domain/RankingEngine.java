package tech.kayys.numou.leaderboard.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Pure deterministic ranking over totals loaded by an authorized tenant-scoped query. */
public final class RankingEngine {
    private static final Comparator<ParticipantRef> PARTICIPANT_ORDER =
            Comparator.comparing(ParticipantRef::subjectType).thenComparing(ParticipantRef::subjectId);

    private RankingEngine() {}

    public record Candidate(ParticipantRef participant, ScoreValue score) {
        public Candidate {
            Objects.requireNonNull(participant, "participant");
            Objects.requireNonNull(score, "score");
        }
    }

    /** rank follows tie policy; position is always the unique display position (1..N). */
    public record RankedParticipant(long rank, long position, ParticipantRef participant, ScoreValue score) {
        public RankedParticipant {
            if (rank < 1 || position < 1 || rank > position) throw new IllegalArgumentException("invalid rank/position");
            Objects.requireNonNull(participant, "participant");
            Objects.requireNonNull(score, "score");
        }
    }

    public static List<RankedParticipant> rank(List<Candidate> candidates,
                                                RankingDirection direction, TiePolicy tiePolicy) {
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(tiePolicy, "tiePolicy");

        Set<ParticipantRef> seen = new HashSet<>();
        List<Candidate> ordered = new ArrayList<>(candidates.size());
        for (Candidate candidate : candidates) {
            Candidate value = Objects.requireNonNull(candidate, "candidate");
            if (!seen.add(value.participant())) {
                throw new IllegalArgumentException("duplicate participant in ranking input: " + value.participant());
            }
            ordered.add(value);
        }

        Comparator<Candidate> scoreOrder = (left, right) ->
                direction == RankingDirection.DESCENDING
                        ? right.score().compareTo(left.score())
                        : left.score().compareTo(right.score());
        ordered.sort(scoreOrder.thenComparing(Candidate::participant, PARTICIPANT_ORDER));

        List<RankedParticipant> result = new ArrayList<>(ordered.size());
        ScoreValue previousScore = null;
        long previousRank = 0;
        for (int index = 0; index < ordered.size(); index++) {
            Candidate candidate = ordered.get(index);
            long position = index + 1L;
            boolean tied = previousScore != null && previousScore.compareTo(candidate.score()) == 0;
            long rank = switch (tiePolicy) {
                case ORDINAL -> position;
                case COMPETITION -> tied ? previousRank : position;
                case DENSE -> tied ? previousRank : previousRank + 1;
            };
            result.add(new RankedParticipant(rank, position, candidate.participant(), candidate.score()));
            previousScore = candidate.score();
            previousRank = rank;
        }
        return List.copyOf(result);
    }
}
