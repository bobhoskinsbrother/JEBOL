package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LiveWordSlotsFromTheSourceTest {

    private String evaluate(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("recursive calls restore the argument and local of the caller after a refined call")
    void restoresTheCallingFrame() {
        assertThat(evaluate("""
                f: func [z a /extra delta /local previous] [
                    previous: z
                    if extra [z: z + delta]
                    either a > 0 [reduce [z f/extra z a - 1 5 :z previous]] [z]
                ]
                f/extra 10 2 3""")).isEqualTo("[13 [18 23 18 13] 13 10]");
    }

    @Test
    @DisplayName("a block returned by a function cannot read the last call's argument")
    void refusesAnExpiredFrame() {
        assertThat(evaluate("""
                f: func [z a] [[z]]
                escaped: f 1 2
                e: try [do escaped]
                e/id""")).isEqualTo("not-defined");
    }

    @Test
    @DisplayName("each returned closure block keeps writing to its own local")
    void keepsClosuresSeparate() {
        assertThat(evaluate("""
                make-counter: closure [z /local a] [a: z [a: a + 1 :a]]
                p: make-counter 3
                q: make-counter 10
                reduce [do p do q do p]""")).isEqualTo("[4 11 5]");
    }

    @Test
    @DisplayName("BIND/COPY follows the new field order and the original still honours PROTECT")
    void rebindsReadsAndWrites() {
        assertThat(evaluate("""
                a: context [z: 1 x: 2]
                b: context [x: 7 z: 8]
                work: bind/copy [z: z + x :z] a
                results: reduce [do work do bind/copy work b do work]
                protect in a 'z
                e: try [do work]
                append results e/id""")).isEqualTo("[3 15 5 locked-word]");
    }

    @Test
    @DisplayName("the implicit self still reads the object and refuses assignment")
    void protectsImplicitSelf() {
        assertThat(evaluate("""
                o: context [label: {parent} me: does [self] change-me: does [self: none]]
                e: try [o/change-me]
                reduce [same? o o/me e/id]""")).isEqualTo("[#(true) self-protected]");
    }

    @Test
    @DisplayName("operator lookahead reads the operator currently assigned to the word")
    void readsTheReplacementOperator() {
        assertThat(evaluate("""
                operation: :+
                expr: [20 operation 4]
                before: do expr
                operation: :*
                reduce [before do expr]""")).isEqualTo("[24 80]");
    }
}
