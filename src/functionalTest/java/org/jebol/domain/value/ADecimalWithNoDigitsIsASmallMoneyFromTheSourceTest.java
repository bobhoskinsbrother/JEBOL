package org.jebol.domain.value;

import org.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ADecimalWithNoDigitsIsASmallMoneyFromTheSourceTest {

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("an infinity and a decimal that is no number are $0.0001, as R3 reads their text")
    @CsvSource({
            "to money! 1.#INF, $0.0001",
            "to money! -1.#INF, -$0.0001",
            "to money! 1.#NaN, $0.0001",
            "make money! 1.#INF, $0.0001",
            "$1 + 1.#INF, $1.0001",
            "to money! 0.0, $0",
            "to money! 1e30, $1e30"})
    void readsTheirText(String source, String expected) {
        assertThat(Molder.mold(AnInterpreter.create().run(source).value())).isEqualTo(expected);
    }
}
