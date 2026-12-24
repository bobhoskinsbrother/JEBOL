package org.jebol.domain.value;

import org.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ANumberWrittenByAPathIsThirtyTwoBitsFromTheSourceTest {

    private static String refusalOf(String source) {
        return Molder.mold(AnInterpreter.create()
                .run("e: try [" + source + "] reduce [e/id e/arg1]").value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a number written into a string or a binary is refused by name past 32 bits, before its size is judged")
    @CsvSource(delimiter = '|', textBlock = """
            s: "abc" s/1: 2147483648        | [out-of-range 2147483648]
            s: "abc" s/1: -2147483649       | [out-of-range -2147483649]
            s: "abc" s/1: 1114112           | [bad-path-set s/1:]
            s: "abc" s/1: -1                | [bad-path-set s/1:]
            s: #{0102} s/1: 2147483648      | [out-of-range 2147483648]
            s: #{0102} s/1: 2147483647      | [bad-path-set s/1:]
            s: #{0102} s/1: 256             | [out-of-range 256]
            """)
    void refusesTheNumber(String source, String expected) {
        assertThat(refusalOf(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("so is the number PICK finds a date's part by")
    @CsvSource(delimiter = '|', textBlock = """
            pick 1-Jan-2020 2147483648      | [out-of-range 2147483648]
            pick 1-Jan-2020 -2147483649     | [out-of-range -2147483649]
            """)
    void refusesTheDatesPart(String source, String expected) {
        assertThat(refusalOf(source)).isEqualTo(expected);
    }
}
