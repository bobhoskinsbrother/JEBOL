package dev.jebol.domain.parse;

import dev.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ParseInputSwitchAndThenFromTheSourceTest {

    private static String answerTo(String source) {
        return AnInterpreter.displayCase(source);
    }

    @Test
    @DisplayName("a get-word naming another series switches the parse input")
    void getWordSwitchesTheInput() {
        assertThat(answerTo("""
                b: "this" parse "test" ["test" :b "this"]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a get-word into the same series still seeks to that position")
    void getWordSeeksWithinTheSameSeries() {
        assertThat(answerTo("""
                parse "abc" [skip m: skip :m "bc"]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("THEN consumes nothing so the next rule runs straight on")
    void thenConsumesNothing() {
        assertThat(answerTo("""
                parse "ab" ["a" then "b"]""")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("THEN sits inside a longer sequence without breaking it")
    void thenInALongerSequence() {
        assertThat(answerTo("""
                parse "abc" [["a" then "b" "c"] | "x"]""")).isEqualTo("#(true)");
    }
}
