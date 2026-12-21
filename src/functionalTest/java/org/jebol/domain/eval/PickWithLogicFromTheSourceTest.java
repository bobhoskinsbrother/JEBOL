package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PickWithLogicFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("PICK of a date with a logic is none, true and false alike")
    void dateWithLogicIsNone() {
        assertThat(answerTo("reduce [none? pick 1-Jan-2000 true none? pick 1-Jan-1900/0:00 false]"))
                .isEqualTo("[#(true) #(true)]");
    }

    @Test
    @DisplayName("PICK of a map with a logic looks for that key")
    void mapWithLogicLooksForKey() {
        assertThat(answerTo("none? pick #[a 1] true")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("PICK of a time with a logic is invalid-path")
    void timeWithLogicIsInvalidPath() {
        assertThat(answerTo("e: try [pick 1:02:03 true] e/id")).isEqualTo("invalid-path");
    }

    @Test
    @DisplayName("PICK of a series, a pair or a tuple still takes true as first and false as second")
    void seriesStillCountLogic() {
        assertThat(answerTo("reduce [pick [a b] false pick 1x2 true pick 1.2.3 true]"))
                .isEqualTo("[b 1.0 1]");
    }
}
