package tech.kayys.numou.leaderboard.application.port.out;
import tech.kayys.numou.leaderboard.domain.LeaderboardScope;
import java.time.Duration; import java.util.List; import java.util.UUID;
/** Broker-neutral durable operations for leasing and operating score events. */
public interface ScoreOutboxPort {
 List<ClaimedScoreEvent> claim(LeaderboardScope scope,int limit,Duration lease);
 boolean markPublished(UUID eventId,UUID leaseToken);
 boolean recordFailure(UUID eventId,UUID leaseToken,String error,int maxAttempts,Duration baseDelay);
 List<DeadLetterScoreEvent> deadLetters(LeaderboardScope scope,int limit);
 boolean replayDeadLetter(LeaderboardScope scope,UUID eventId);
}