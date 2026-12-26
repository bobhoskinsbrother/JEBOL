package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrimOfEachKindFromTheSourceTest {

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private void assertHolds(String source) {
        assertThat(answerTo(source)).as(source).isEqualTo("#(true)");
    }

    private String refusalOf(String source) {
        return answerTo("e: try [" + source + "] reduce [e/id :e/arg1]");
    }

    @Nested
    @DisplayName("refinements that disagree")
    class RefinementsThatDisagree {

        @Test
        @DisplayName("/ALL and /WITH go with none of the others")
        void everyMatchIsAlone() {
            for (String other : List.of("head", "tail", "lines", "auto")) {
                assertThat(refusalOf("trim/all/" + other + " { a}")).as(other).isEqualTo("[bad-refines _]");
                assertThat(refusalOf("trim/with/" + other + " { a} {a}")).as(other).isEqualTo("[bad-refines _]");
            }
        }

        @Test
        @DisplayName("/AUTO goes with /TAIL alone")
        void autoGoesWithTail() {
            assertThat(refusalOf("trim/head/auto { a}")).isEqualTo("[bad-refines _]");
            assertThat(refusalOf("trim/lines/auto { a}")).isEqualTo("[bad-refines _]");
            assertHolds("{a^/ b} = trim/auto/tail {  a^/   b ^/ }");
        }

        @Test
        @DisplayName("they are looked at before the value of /WITH, and a vector before either")
        void isRefusedInTurn() {
            assertThat(refusalOf("trim/head/with { a} -1")).isEqualTo("[bad-refines _]");
            assertThat(refusalOf("trim/with { a} -1")).isEqualTo("[out-of-range -1]");
            assertThat(refusalOf("trim/with { a} 3000000000")).isEqualTo("[out-of-range 3000000000]");
            assertThat(answerTo("e: try [trim/with #(int16! [1 2]) -1] e/id")).isEqualTo("cannot-use");
        }

        @Test
        @DisplayName("a protected series is refused before them")
        void refusesAProtectedSeriesFirst() {
            for (String call : List.of("trim/auto protect #{00}", "trim/head/all protect { a}", "trim/auto protect [_]")) {
                assertThat(refusalOf(call)).as(call).isEqualTo("[protected _]");
            }
        }
    }

    @Nested
    @DisplayName("what is white in a text")
    class WhatIsWhite {

        @Test
        @DisplayName("every control character but the null and the escape, and no space past ASCII")
        void atTheEnds() {
            assertHolds("{a} = trim {^L a ^A}");
            assertHolds("{^@ a} = trim {^@ a}");
            assertHolds("{^[ a} = trim {^[ a}");
            assertHolds("{^(A0)a^(2003)} = trim {^(A0)a^(2003)}");
        }

        @Test
        @DisplayName("the space, the tab, the line feed and the return alone to /ALL")
        void everywhere() {
            assertHolds("{abc^Ld^(A0)e} = trim/all { a^-b^/c^M^Ld^(A0)e}");
        }

        @Test
        @DisplayName("spaces and tabs alone at the ends of the lines inside")
        void insideTheText() {
            assertHolds("{a^/b^/} = trim { a ^/ b ^/^/}");
            assertHolds("{a^/b^M^/c} = trim { a^-^/^-b^M^/c }");
        }

        @Test
        @DisplayName("each run of it is one space to /LINES")
        void onOneLine() {
            assertHolds("{a b c} = trim/lines { a^/^/ ^-b ^L c }");
        }

        @Test
        @DisplayName("a tab in an indent goes to the next fourth column")
        void inAnIndent() {
            assertHolds("{a^/  b^/c} = trim/auto {^/^/    a^/      b^/  c}");
            assertHolds("{a^/b^/^-c} = trim/auto {^-a^/    b^/^-^-c}");
        }
    }

    @Nested
    @DisplayName("the other kinds")
    class OtherKinds {

        @Test
        @DisplayName("a block loses each none and each unset")
        void aBlock() {
            assertHolds("[1 _ #(unset) 2] = trim [_ #(unset) 1 _ #(unset) 2 _]");
            assertHolds("[1 2] = trim/all [_ #(unset) 1 _ #(unset) 2 _]");
            assertHolds("[1 _] = trim/head [_ #(unset) 1 _]");
            assertHolds("[_ 1] = trim/tail [_ 1 #(unset) _]");
        }

        @Test
        @DisplayName("a trimmed module is a module, with its header")
        void aModule() {
            assertHolds("m: module [title: {x}][a: 1 b: _] module? trim m");
            assertHolds("m: module [title: {x}][a: 1 b: _] {x} = title-of trim m");
            assertThat(answerTo("m: module [title: {x}][a: 1 b: _] words-of trim m")).doesNotContain("b]");
        }

        @Test
        @DisplayName("the characters of /WITH are those its bytes spell")
        void withABinary() {
            assertHolds("{aüb} = trim/with {aéüb} #{C3A9}");
            assertHolds("{ab} = trim/with {aéüb} {éü}");
        }

        @Test
        @DisplayName("what stands before the place is left")
        void fromItsPlace() {
            assertHolds("s: next { a ^/ b } trim s { a^/b} = head s");
            assertHolds("b: next [_ _ 1 _] trim b [_ 1] = head b");
        }
    }
}
