package tech.kayys.numou.leaderboard.domain;
import java.util.Objects;
/** Opaque source capability/event identity. */
public record SourceReference(String sourceType,String sourceId) {
 public SourceReference{sourceType=text(sourceType,"sourceType");sourceId=text(sourceId,"sourceId");}
 private static String text(String v,String f){Objects.requireNonNull(v,f);String n=v.trim();if(n.isEmpty())throw new IllegalArgumentException(f+" must not be blank");return n;}
}
