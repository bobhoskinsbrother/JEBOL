package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TheGreatestCommonDivisorFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("GCD leaves the signs out, the smallest number included")
    @CsvSource(textBlock = """
            gcd 12 -18, 6
            gcd -12 -18, 6
            gcd 0 0, 0
            gcd 0 -5, 5
            gcd -9223372036854775808 6, 2
            gcd 12 -9223372036854775808, 4
            gcd -9223372036854775808 9223372036854775807, 1
            """)
    void divideWithoutSigns(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @Test
    @DisplayName("the one result no number holds is an overflow")
    void overflow() {
        assertThat(answerTo("error: try [gcd -9223372036854775808 0] error/id"))
                .isEqualTo("overflow");
        assertThat(answerTo("error: try [gcd -9223372036854775808 -9223372036854775808] error/id"))
                .isEqualTo("overflow");
    }
}
