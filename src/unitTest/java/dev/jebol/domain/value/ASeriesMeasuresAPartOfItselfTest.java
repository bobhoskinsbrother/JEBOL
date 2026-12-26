package dev.jebol.domain.value;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ASeriesMeasuresAPartOfItselfTest {

    private static final RebolSeries THIRD_OF_FIVE = StringValue.of("abcde").atIndex(3);

    private static void isPart(SeriesPart part, int index, int length) {
        assertThat(List.of(part.start().index(), part.length())).isEqualTo(List.of(index, length));
    }

    @Test
    @DisplayName("a count forwards stops at the tail")
    void countsForwards() {
        isPart(THIRD_OF_FIVE.partUpTo(IntegerValue.of(2)), 3, 2);
        isPart(THIRD_OF_FIVE.partUpTo(IntegerValue.of(9)), 3, 3);
        isPart(THIRD_OF_FIVE.partUpTo(DecimalValue.of(2.9)), 3, 2);
    }

    @Test
    @DisplayName("a negative one starts that far back, or at the head, and ends here")
    void countsBackwards() {
        isPart(THIRD_OF_FIVE.partUpTo(IntegerValue.of(-1)), 2, 1);
        isPart(THIRD_OF_FIVE.partUpTo(IntegerValue.of(-9)), 1, 2);
        isPart(THIRD_OF_FIVE.partUpTo(IntegerValue.of(Integer.MIN_VALUE)), 1, 2);
    }

    @Test
    @DisplayName("another place in the same series is the distance to it, either way")
    void countsToAnotherPlace() {
        isPart(THIRD_OF_FIVE.partUpTo((Value) THIRD_OF_FIVE.atIndex(5)), 3, 2);
        isPart(THIRD_OF_FIVE.partUpTo((Value) THIRD_OF_FIVE.atIndex(1)), 1, 2);
    }

    @Test
    @DisplayName("another series, and a percent, measure nothing")
    void refusesWhatMeasuresNothing() {
        for (Value limit : List.of(StringValue.of("abcde"), PercentValue.of(1.0))) {
            assertThatThrownBy(() -> THIRD_OF_FIVE.partUpTo(limit)).isInstanceOfSatisfying(Raised.class,
                    raised -> assertThat(raised.error().errorId()).isEqualTo("invalid-part"));
        }
    }

    @Test
    @DisplayName("and what is left of the series is a part as well")
    void theRestIsAPart() {
        isPart(THIRD_OF_FIVE.partToTail(), 3, 3);
    }
}
