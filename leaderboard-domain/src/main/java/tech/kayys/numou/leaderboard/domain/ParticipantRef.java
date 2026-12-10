package tech.kayys.numou.leaderboard.domain;
import java.util.Objects;
/** Opaque reference; canonical identity is owned by another capability. */
public record ParticipantRef(String subjectType,String subjectId) {
 public ParticipantRef{subjectType=text(subjectType,"subjectType",120);subjectId=text(subjectId,"subjectId",200);}
 private static String text(String v,String f,int max){Objects.requireNonNull(v,f);String n=v.trim();if(n.isEmpty()||n.length()>max)throw new IllegalArgumentException(f+" must contain 1.."+max+" characters");return n;}
}
