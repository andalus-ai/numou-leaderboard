package tech.kayys.numou.leaderboard.domain;
import java.math.BigDecimal;
import java.util.Objects;
/** Exact score value bounded to PostgreSQL NUMERIC(18,6). */
public record ScoreValue(BigDecimal amount) implements Comparable<ScoreValue> {
 public static final ScoreValue ZERO=new ScoreValue(BigDecimal.ZERO);
 public ScoreValue {
  Objects.requireNonNull(amount,"amount"); BigDecimal n=amount.stripTrailingZeros(); if(n.scale()<0)n=n.setScale(0);
  if(n.scale()>6)throw new IllegalArgumentException("score scale exceeds 6");
  int integerDigits=Math.max(0,n.precision()-n.scale()); if(integerDigits>12)throw new IllegalArgumentException("score exceeds NUMERIC(18,6)");
  amount=n;
 }
 public static ScoreValue of(String v){return new ScoreValue(new BigDecimal(v));}
 public ScoreValue plus(ScoreValue other){return new ScoreValue(amount.add(other.amount));}
 public ScoreValue negate(){return new ScoreValue(amount.negate());}
 public boolean isZero(){return amount.signum()==0;}
 public int compareTo(ScoreValue other){return amount.compareTo(other.amount);}
}
