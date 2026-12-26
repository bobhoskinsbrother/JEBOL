package dev.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ANumberIsReadAsThirtyTwoBitsTest {

    private static void refuses(String errorId, Value about, Runnable reading) {
        assertThatThrownBy(reading::run).isInstanceOfSatisfying(Raised.class, raised -> {
            assertThat(raised.error().errorId()).isEqualTo(errorId);
            assertThat(raised.error().subject()).contains(about);
        });
    }

    @Test
    @DisplayName("a whole number is itself, up to both ends of the range")
    void readsWholeNumbers() {
        assertThat(Int32.read(IntegerValue.of(0))).isZero();
        assertThat(Int32.read(IntegerValue.of(Integer.MAX_VALUE))).isEqualTo(Integer.MAX_VALUE);
        assertThat(Int32.read(IntegerValue.of(Integer.MIN_VALUE))).isEqualTo(Integer.MIN_VALUE);
    }

    @ParameterizedTest
    @ValueSource(longs = {Integer.MAX_VALUE + 1L, Integer.MIN_VALUE - 1L, Long.MAX_VALUE, Long.MIN_VALUE})
    @DisplayName("one past either end is refused, naming it")
    void refusesWholeNumbersPastEitherEnd(long outside) {
        Value asked = IntegerValue.of(outside);
        refuses("out-of-range", asked, () -> Int32.read(asked));
        refuses("out-of-range", asked, () -> Int32.readAtLeast(0, asked));
        refuses("out-of-range", asked, () -> Int32.readPosition(asked));
    }

    @Test
    @DisplayName("a decimal loses its fraction, towards nought")
    void truncatesDecimals() {
        assertThat(Int32.read(DecimalValue.of(1.9))).isEqualTo(1);
        assertThat(Int32.read(DecimalValue.of(-1.9))).isEqualTo(-1);
    }

    @ParameterizedTest
    @ValueSource(doubles = {3e9, -3e9, Double.NaN, Double.POSITIVE_INFINITY})
    @DisplayName("and one past the range, or that is no number, is refused")
    void refusesDecimalsPastTheRange(double outside) {
        Value asked = DecimalValue.of(outside);
        refuses("out-of-range", asked, () -> Int32.read(asked));
    }

    @Test
    @DisplayName("a floor refuses what is under it")
    void refusesWhatIsUnderTheFloor() {
        assertThat(Int32.readAtLeast(1, IntegerValue.of(1))).isEqualTo(1);
        refuses("out-of-range", IntegerValue.of(0), () -> Int32.readAtLeast(1, IntegerValue.of(0)));
        refuses("out-of-range", DecimalValue.of(0.9), () -> Int32.readAtLeast(1, DecimalValue.of(0.9)));
    }

    @Test
    @DisplayName("a position may be a truth, which is one or two, or a percent")
    void readsPositions() {
        assertThat(Int32.readPosition(LogicValue.of(true))).isEqualTo(1);
        assertThat(Int32.readPosition(LogicValue.of(false))).isEqualTo(2);
        assertThat(Int32.readPosition(PercentValue.of(1.5))).isEqualTo(1);
        assertThat(Int32.readPosition(IntegerValue.of(-3))).isEqualTo(-3);
    }

    @Test
    @DisplayName("and nothing else")
    void refusesOtherPositions() {
        for (Value other : List.of(NoneValue.none(), StringValue.of("1"), PairValue.of(1, 2))) {
            refuses("invalid-arg", other, () -> Int32.readPosition(other));
        }
    }
}
