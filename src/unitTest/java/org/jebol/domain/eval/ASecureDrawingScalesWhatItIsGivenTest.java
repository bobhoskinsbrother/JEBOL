package org.jebol.domain.eval;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ASecureDrawingScalesWhatItIsGivenTest {

    private static final long DRAWN = 5871591722142657245L;

    private static SecureDrawing drawing(Long... numbers) {
        Deque<Long> waiting = new ArrayDeque<>(List.of(numbers));
        return new SecureDrawing(waiting::removeFirst);
    }

    @ParameterizedTest(name = "up to {0}: {1}")
    @CsvSource({
            "100, 46",
            "1, 1",
            "0, 0",
            "-10, -6",
            "4611686018427387905, 1259905703715269341",
            "9223372036854775807, 5871591722142657246",
            "-9223372036854775808, -5871591722142657246",
    })
    @DisplayName("a number is taken up to a limit as Rebol's Random_Range takes it, past two to the sixty-second too")
    void drawsUpToALimit(long limit, long expected) {
        assertThat(drawing(DRAWN).upTo(limit)).isEqualTo(expected);
    }

    @Test
    @DisplayName("a number past the last whole multiple of the limit is drawn again, so that none is likelier than another")
    void drawsAgain() {
        assertThat(drawing(-1L, -6L, DRAWN).upTo(100)).isEqualTo(46);
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
            "5871591722142657245, 0.31829962505474868",
            "-9223372036854775808, 0.5",
            "0, 0.0",
    })
    @DisplayName("a fraction is the number, read without a sign, over two to the sixty-fourth")
    void drawsAFraction(long drawn, double expected) {
        assertThat(drawing(drawn).fraction()).isEqualTo(expected);
    }
}
