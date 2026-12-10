package tech.kayys.numou.leaderboard.application.port.out;
import java.util.UUID;
/** Broker adapter contract; eventId is the stable consumer deduplication key. */
@FunctionalInterface public interface ScoreEventPublisher { void publish(UUID eventId,String versionedPayload); }