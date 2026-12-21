package org.jebol.domain.value;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VectorSpecFaultsFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("data that is not a number is invalid-arg naming it, even past the size asked for")
    void dataNotNumberIsInvalidArg() {
        assertThat(answerTo("e: try [make vector! [integer! 32 [1 none 3]]] reduce [e/id e/arg1]"))
                .isEqualTo("[invalid-arg none]");
        assertThat(answerTo("e: try [make vector! [integer! 32 4 [1 2 3 4 *]]] reduce [e/id e/arg1]"))
                .isEqualTo("[invalid-arg *]");
        assertThat(answerTo("e: try [load {#(int16! [1 a])}] reduce [e/id e/arg1]"))
                .isEqualTo("[invalid-arg a]");
    }

    @Test
    @DisplayName("a character is data, read as its code point")
    void characterIsData() {
        assertThat(answerTo("v: make vector! reduce ['integer! 32 reduce [1 to char! 97 3]] v/2"))
                .isEqualTo("97");
    }

    @Test
    @DisplayName("a position under one is out-of-range naming it, in MAKE and in the construction form")
    void positionUnderOneIsOutOfRange() {
        assertThat(answerTo("e: try [make vector! [integer! 16 2 0]] reduce [e/id e/arg1]"))
                .isEqualTo("[out-of-range 0]");
        assertThat(answerTo("e: try [load {#(int16! [1 2] -1)}] reduce [e/id e/arg1]"))
                .isEqualTo("[out-of-range -1]");
    }

    @Test
    @DisplayName("a position past the tail is kept")
    void positionPastTailIsKept() {
        assertThat(answerTo("index? make vector! [integer! 16 [1 2] 9]")).isEqualTo("9");
        assertThat(answerTo("index? load {#(int16! [1 2] 9)}")).isEqualTo("9");
        assertThat(answerTo("index? make vector! [integer! 16 0 2]")).isEqualTo("2");
    }

    @Test
    @DisplayName("== between an integer vector and a decimal vector is not-same-type, as = is")
    void strictEqualityAcrossNumberKindsRaises() {
        assertThat(answerTo("e: try [#(int16! [1 2]) == #(float32! [1 2])] e/id")).isEqualTo("not-same-type");
        assertThat(answerTo("#(int16! [1 2]) == #(int32! [1 2])")).isEqualTo("#(true)");
        assertThat(answerTo("#(int16! [1 2]) == #(int16! [1 3])")).isEqualTo("#(false)");
    }
}
