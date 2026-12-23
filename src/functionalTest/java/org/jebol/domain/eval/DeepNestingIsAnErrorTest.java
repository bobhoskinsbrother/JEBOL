package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DeepNestingIsAnErrorTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String errorFrom(String tried) {
        return " failure: try [" + tried + "] reduce [failure/id 1 + 1]";
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"load text", "transcode text", "load to binary! text", "decode 'json text"})
    @DisplayName("text nested 200,000 deep is refused with an error a script can catch")
    void refusesDeepText(String read) {
        assertThat(answerTo("""
                text: append append/dup copy "" "[" 200000 append/dup copy "" "]" 200000""" + errorFrom(read)))
                .isEqualTo("[stack-overflow 2]");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"mold deep", "form deep", "copy/deep deep", "encode 'json deep"})
    @DisplayName("and so is a value nested as deep")
    void refusesDeepValue(String use) {
        assertThat(answerTo("deep: [] loop 200000 [deep: reduce [deep]]" + errorFrom(use)))
                .isEqualTo("[stack-overflow 2]");
    }

    @Test
    @DisplayName("text nested a hundred deep is read")
    void readsOrdinaryNesting() {
        assertThat(answerTo("""
                text: append append/dup copy "" "[" 100 append/dup copy "" "]" 100
                reduce [block? load text block? decode 'json text]""")).isEqualTo("[#(true) #(true)]");
    }
}
