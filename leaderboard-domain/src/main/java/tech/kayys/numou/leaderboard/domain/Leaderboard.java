package tech.kayys.numou.leaderboard.domain;
import java.time.Instant;
import java.util.Objects;
/** Aggregate for board configuration/lifecycle, not source business facts. */
public final class Leaderboard {
 private final LeaderboardId id; private final LeaderboardScope scope; private final String name,subjectType;
 private final ScorePolicyRef scorePolicy; private final RankingDirection direction; private final TiePolicy tiePolicy; private final Instant createdAt;
 private LeaderboardStatus status=LeaderboardStatus.DRAFT; private Instant activatedAt,completedAt;
 private Leaderboard(LeaderboardId id,LeaderboardScope scope,String name,String subjectType,ScorePolicyRef policy,RankingDirection direction,TiePolicy ties,Instant createdAt){
  this.id=Objects.requireNonNull(id); this.scope=Objects.requireNonNull(scope); this.name=text(name,"name"); this.subjectType=text(subjectType,"subjectType");
  this.scorePolicy=Objects.requireNonNull(policy); this.direction=Objects.requireNonNull(direction); this.tiePolicy=Objects.requireNonNull(ties); this.createdAt=Objects.requireNonNull(createdAt);
 }
 public static Leaderboard create(LeaderboardId id,LeaderboardScope scope,String name,String subjectType,ScorePolicyRef policy,RankingDirection direction,TiePolicy ties,Instant createdAt){ return new Leaderboard(id,scope,name,subjectType,policy,direction,ties,createdAt); }
 public void activate(Instant at){ require(LeaderboardStatus.DRAFT,LeaderboardStatus.PAUSED); Instant v=Objects.requireNonNull(at); if(v.isBefore(createdAt)) throw new IllegalArgumentException("activation precedes creation"); if(activatedAt==null) activatedAt=v; status=LeaderboardStatus.ACTIVE; }
 public void pause(){ require(LeaderboardStatus.ACTIVE); status=LeaderboardStatus.PAUSED; }
 public void complete(Instant at){ require(LeaderboardStatus.ACTIVE,LeaderboardStatus.PAUSED); Instant v=Objects.requireNonNull(at); if(v.isBefore(activatedAt)) throw new IllegalArgumentException("completion precedes activation"); completedAt=v; status=LeaderboardStatus.COMPLETED; }
 public void archive(){ require(LeaderboardStatus.COMPLETED); status=LeaderboardStatus.ARCHIVED; }
 private void require(LeaderboardStatus... allowed){ for(var s:allowed) if(status==s)return; throw new IllegalStateException("Cannot transition from "+status); }
 private static String text(String v,String f){ Objects.requireNonNull(v,f); String n=v.trim(); if(n.isEmpty())throw new IllegalArgumentException(f+" must not be blank"); return n; }
 public LeaderboardId id(){return id;} public LeaderboardScope scope(){return scope;} public String name(){return name;} public String subjectType(){return subjectType;}
 public ScorePolicyRef scorePolicy(){return scorePolicy;} public RankingDirection direction(){return direction;} public TiePolicy tiePolicy(){return tiePolicy;}
 public Instant createdAt(){return createdAt;} public LeaderboardStatus status(){return status;} public Instant activatedAt(){return activatedAt;} public Instant completedAt(){return completedAt;}
}
