package tech.kayys.numou.leaderboard.domain;
import java.util.Objects;
/** Opaque reference; canonical identity is owned by another capability. */
public record ParticipantRef(String subjectType,String subjectId) {
 public ParticipantRef { subjectType=text(subjectType,"subjectType"); subjectId=text(subjectId,"subjectId"); }
 private static String text(String v,String f){ Objects.requireNonNull(v,f); String n=v.trim(); if(n.isEmpty()) throw new IllegalArgumentException(f+" must not be blank"); return n; }
}
