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
    @ValueSource(strings = {"mold deep", "form deep", "encode 'json deep"})
    @DisplayName("and so is a value nested as deep")
    void refusesDeepValue(String use) {
        assertThat(answerTo("deep: [] loop 200000 [deep: reduce [deep]]" + errorFrom(use)))
                .isEqualTo("[stack-overflow 2]");
    }

    @Test
    @DisplayName("copying one works where the stack holds it and is refused where it does not, and the script goes on")
    void copiesOrRefusesDeepValue() {
        assertThat(answerTo("""
                deep: [] loop 200000 [deep: reduce [deep]]
                failure: try [copy/deep deep none]
                reduce [any [none? failure failure/id = 'stack-overflow] 1 + 1]""")).isEqualTo("[#(true) 2]");
    }

    @Test
    @DisplayName("and what could not be written leaves nothing behind in what is written next")
    void writesNextValueAsUsual() {
        assertThat(answerTo("""
                deep: [] loop 200000 [deep: new-line reduce [deep] true]
                item: make object! [inside: none] item/inside: deep
                foreach value reduce [deep item] [try [mold value] try [form value] try [mold/only value]]
                clear deep
                reduce [mold deep mold new-line copy [1] true mold item]"""))
                .isEqualTo("""
                        ["[]" "[^/    1^/]" "make object! [^/    inside: []^/]"]""");
    }

    @Test
    @DisplayName("text nested a hundred deep is read")
    void readsOrdinaryNesting() {
        assertThat(answerTo("""
                text: append append/dup copy "" "[" 100 append/dup copy "" "]" 100
                reduce [block? load text block? decode 'json text]""")).isEqualTo("[#(true) #(true)]");
    }
}
