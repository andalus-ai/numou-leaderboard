package tech.kayys.numou.leaderboard.adapter.persistence.jdbc;

import tech.kayys.numou.leaderboard.application.port.out.*;
import tech.kayys.numou.leaderboard.domain.LeaderboardScope;
import javax.sql.DataSource;
import java.sql.*;
import java.time.Duration;
import java.util.*;

/** PostgreSQL outbox adapter using SKIP LOCKED, leases and fencing tokens. */
public final class JdbcScoreOutboxStore implements ScoreOutboxPort {
 private final DataSource dataSource;
 public JdbcScoreOutboxStore(DataSource dataSource){this.dataSource=Objects.requireNonNull(dataSource);}
 @Override public List<ClaimedScoreEvent> claim(LeaderboardScope scope,int limit,Duration lease) {
  Objects.requireNonNull(scope); bounds(limit); positive(lease,"lease"); UUID token=UUID.randomUUID();
  String sql="""
   WITH candidates AS (
    SELECT event_id FROM leaderboard_score_outbox
    WHERE tenant_id=? AND next_attempt_at<=now()
      AND (delivery_status='PENDING' OR (delivery_status='PROCESSING' AND lease_until<now()))
    ORDER BY created_at,event_id FOR UPDATE SKIP LOCKED LIMIT ?
   )
   UPDATE leaderboard_score_outbox o SET delivery_status='PROCESSING',attempts=o.attempts+1,
    lease_until=now()+(? * interval '1 millisecond'),lease_token=?
   FROM candidates c WHERE o.event_id=c.event_id
   RETURNING o.event_id,o.payload::text AS payload,o.attempts
   """;
  try(Connection c=dataSource.getConnection()) {
   c.setAutoCommit(false);
   try(PreparedStatement s=c.prepareStatement(sql)) {
    s.setString(1,scope.tenantId());s.setInt(2,limit);s.setLong(3,lease.toMillis());s.setObject(4,token);
    List<ClaimedScoreEvent> result=new ArrayList<>();
    try(ResultSet rs=s.executeQuery()){while(rs.next()) result.add(new ClaimedScoreEvent(rs.getObject("event_id",UUID.class),rs.getString("payload"),rs.getInt("attempts"),token));}
    c.commit();return List.copyOf(result);
   } catch(SQLException|RuntimeException e){rollback(c,e);throw e;}
  } catch(SQLException e){throw new ScoreLedgerPersistenceException("Unable to claim score outbox messages",e);}
 }
 @Override public boolean markPublished(UUID eventId,UUID leaseToken) {
  Objects.requireNonNull(eventId);Objects.requireNonNull(leaseToken);
  return fencedUpdate("""
   UPDATE leaderboard_score_outbox SET delivery_status='PUBLISHED',published_at=now(),
    lease_until=NULL,lease_token=NULL,last_error=NULL
   WHERE event_id=? AND delivery_status='PROCESSING' AND lease_token=?
   """,eventId,leaseToken);
 }
 @Override public boolean recordFailure(UUID eventId,UUID leaseToken,String error,int maxAttempts,Duration baseDelay) {
  Objects.requireNonNull(eventId);Objects.requireNonNull(leaseToken);positive(baseDelay,"baseDelay");
  if(maxAttempts<1)throw new IllegalArgumentException("maxAttempts must be positive");
  String safe=error==null?"delivery failed":error.substring(0,Math.min(error.length(),2000));
  String sql="""
   UPDATE leaderboard_score_outbox
   SET delivery_status=CASE WHEN attempts>=? THEN 'DEAD' ELSE 'PENDING' END,
    next_attempt_at=CASE WHEN attempts>=? THEN next_attempt_at
     ELSE now()+(LEAST(3600000,? * power(2,LEAST(attempts-1,10))) * interval '1 millisecond') END,
    lease_until=NULL,lease_token=NULL,last_error=?
   WHERE event_id=? AND delivery_status='PROCESSING' AND lease_token=?
   """;
  try(Connection c=dataSource.getConnection();PreparedStatement s=c.prepareStatement(sql)){
   s.setInt(1,maxAttempts);s.setInt(2,maxAttempts);s.setLong(3,Math.max(1,baseDelay.toMillis()));
   s.setString(4,safe);s.setObject(5,eventId);s.setObject(6,leaseToken);return s.executeUpdate()==1;
  }catch(SQLException e){throw new ScoreLedgerPersistenceException("Unable to record score outbox failure",e);}
 }
 @Override public List<DeadLetterScoreEvent> deadLetters(LeaderboardScope scope,int limit) {
  Objects.requireNonNull(scope);bounds(limit);
  String sql="""
   SELECT event_id,leaderboard_id,score_entry_id,attempts,last_error,occurred_at
   FROM leaderboard_score_outbox WHERE tenant_id=? AND delivery_status='DEAD'
   ORDER BY created_at,event_id LIMIT ?
   """;
  try(Connection c=dataSource.getConnection();PreparedStatement s=c.prepareStatement(sql)){
   s.setString(1,scope.tenantId());s.setInt(2,limit);
   try(ResultSet rs=s.executeQuery()){List<DeadLetterScoreEvent> result=new ArrayList<>();
    while(rs.next())result.add(new DeadLetterScoreEvent(rs.getObject("event_id",UUID.class),
     rs.getObject("leaderboard_id",UUID.class),rs.getObject("score_entry_id",UUID.class),
     rs.getInt("attempts"),rs.getString("last_error"),rs.getTimestamp("occurred_at").toInstant()));
    return List.copyOf(result);}
  }catch(SQLException e){throw new ScoreLedgerPersistenceException("Unable to list dead-letter score events",e);}
 }
 @Override public boolean replayDeadLetter(LeaderboardScope scope,UUID eventId) {
  Objects.requireNonNull(scope);Objects.requireNonNull(eventId);
  String sql="""
   UPDATE leaderboard_score_outbox SET delivery_status='PENDING',attempts=0,next_attempt_at=now(),
    lease_until=NULL,lease_token=NULL,last_error=NULL,published_at=NULL
   WHERE tenant_id=? AND event_id=? AND delivery_status='DEAD'
   """;
  try(Connection c=dataSource.getConnection();PreparedStatement s=c.prepareStatement(sql)){
   s.setString(1,scope.tenantId());s.setObject(2,eventId);return s.executeUpdate()==1;
  }catch(SQLException e){throw new ScoreLedgerPersistenceException("Unable to replay dead-letter score event",e);}
 }
 private boolean fencedUpdate(String sql,UUID eventId,UUID token){
  try(Connection c=dataSource.getConnection();PreparedStatement s=c.prepareStatement(sql)){
   s.setObject(1,eventId);s.setObject(2,token);return s.executeUpdate()==1;
  }catch(SQLException e){throw new ScoreLedgerPersistenceException("Unable to update score outbox delivery",e);}
 }
 private static void bounds(int limit){if(limit<1||limit>500)throw new IllegalArgumentException("limit must be between 1 and 500");}
 private static void positive(Duration d,String name){Objects.requireNonNull(d,name);if(d.isZero()||d.isNegative()||d.toMillis()<1)throw new IllegalArgumentException(name+" must be at least one millisecond");}
 private static void rollback(Connection c,Throwable failure){try{c.rollback();}catch(SQLException e){failure.addSuppressed(e);}}
}