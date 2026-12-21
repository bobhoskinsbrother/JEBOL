package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SortPartSeriesFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("SORT/PART up to a later position in the same series sorts only that far")
    void sortsUpToLaterPosition() {
        assertThat(answerTo("b: [3 2 1] sort/part b skip b 2")).isEqualTo("[2 3 1]");
        assertThat(answerTo("v: #(int32! [2 4 1 3]) sort/part v skip v 2")).isEqualTo("#(int32! [2 4 1 3])");
        assertThat(answerTo("s: {cba} reduce [sort/part s next s]")).isEqualTo("""
                ["cba"]""");
    }

    @Test
    @DisplayName("SORT/PART up to an earlier position sorts from there and returns it")
    void sortsFromEarlierPosition() {
        assertThat(answerTo("b: [4 3 2 1] sort/part skip b 2 b")).isEqualTo("[3 4 2 1]");
    }

    @Test
    @DisplayName("SORT/PART naming another series raises invalid-part, vectors and strings included")
    void refusesPartFromAnotherSeries() {
        assertThat(answerTo("e: try [sort/part [2 1 3] [1]] reduce [e/id e/arg1]"))
                .isEqualTo("[invalid-part [1]]");
        assertThat(answerTo("e: try [sort/part #(int32! [2 4 1 3]) %f] reduce [e/id e/arg1]"))
                .isEqualTo("[invalid-part %f]");
        assertThat(answerTo("e: try [sort/part {cba} {x}] e/id")).isEqualTo("invalid-part");
    }

    @Test
    @DisplayName("SORT/PART still takes a decimal count, rounded down")
    void takesDecimalCount() {
        assertThat(answerTo("sort/part [3 2 1] 2.7")).isEqualTo("[2 3 1]");
    }
}
