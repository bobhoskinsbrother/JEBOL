package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("AS-COLOR, which reads its three parts three ways")
class AsColorFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String errorIdFrom(String source) {
        return answerTo("e: try [" + source + "] either error? e [e/id] ['no-error]");
    }

    @Test
    @DisplayName("three integers are three bytes")
    void takesThreeIntegers() {
        assertThat(answerTo("as-color 255 128 0")).isEqualTo("255.128.0");
    }

    @Test
    @DisplayName("a decimal is rounded rather than truncated")
    void roundsADecimal() {
        assertThat(answerTo("as-color 1.4 1.5 1.6")).isEqualTo("1.2.2");
    }

    @Test
    @DisplayName("and a percent is a fraction of 255")
    void scalesAPercent() {
        assertThat(answerTo("as-color 100% 50% 0%")).isEqualTo("255.128.0");
    }

    @Test
    @DisplayName("out of range is clamped at both ends")
    void clampsBothWays() {
        assertThat(answerTo("as-color 300 -20 255")).isEqualTo("255.0.255");
    }

    @Test
    @DisplayName("and nothing else is a colour part")
    void refusesAnythingElse() {
        assertThat(errorIdFrom("as-color {255} 0 0")).isEqualTo("expect-arg");
        assertThat(errorIdFrom("as-color 255 0 none")).isEqualTo("expect-arg");
    }
}
