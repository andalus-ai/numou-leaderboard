package tech.kayys.numou.leaderboard.domain;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class ScoreValueTest{
 @Test void exactArithmetic(){assertThat(ScoreValue.of("0.1").plus(ScoreValue.of("0.2")).amount()).isEqualByComparingTo("0.3");}
 @Test void acceptsMaximumNumeric18Scale6(){assertThat(ScoreValue.of("999999999999.999999").amount()).isEqualByComparingTo("999999999999.999999");}
 @Test void rejectsScaleAndMagnitudeOverflow(){assertThatThrownBy(()->ScoreValue.of("0.0000001")).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->ScoreValue.of("1000000000000")).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->ScoreValue.of("1E+20")).isInstanceOf(IllegalArgumentException.class);}
}
