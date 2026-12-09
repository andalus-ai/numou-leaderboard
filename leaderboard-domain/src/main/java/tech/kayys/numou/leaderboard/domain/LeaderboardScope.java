package tech.kayys.numou.leaderboard.domain;
import java.util.Objects;
/** Mandatory tenant boundary; null is never interpreted as global scope. */
public record LeaderboardScope(String tenantId) {
 public LeaderboardScope{Objects.requireNonNull(tenantId,"tenantId");tenantId=tenantId.trim();if(tenantId.isEmpty()||tenantId.length()>160)throw new IllegalArgumentException("tenantId must contain 1..160 characters");}
}
