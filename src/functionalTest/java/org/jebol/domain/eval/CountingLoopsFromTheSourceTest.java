package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CountingLoopsFromTheSourceTest {

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String refusalOf(String source) {
        return answerTo("e: try [" + source + "] reduce [e/id :e/arg1]");
    }

    @Nested
    @DisplayName("the body moves the counter, and the next round counts from there")
    class TheBodyMovesTheCounter {

        @Test
        @DisplayName("of FOR and REPEAT over whole numbers, decimals and pairs")
        void overNumbers() {
            assertThat(answerTo("o: copy [] for i 1 5 1 [append o i i: i + 1] o")).isEqualTo("[1 3 5]");
            assertThat(answerTo("o: copy [] repeat i 5 [append o i i: i + 1] o")).isEqualTo("[1 3 5]");
            assertThat(answerTo("o: copy [] for i 1.5 5 1 [append o i i: i + 1] o")).isEqualTo("[1.5 3.5]");
            assertThat(answerTo("o: copy [] repeat i 3x2 [append o i i: i + 1x0] o")).isEqualTo("[1x1 3x1 1x2 3x2]");
        }

        @Test
        @DisplayName("of FOR, REPEAT and FORALL over a series")
        void overSeries() {
            assertThat(answerTo("o: copy [] for i [a b c d] 4 1 [append o i/1 i: next i] o")).isEqualTo("[a c]");
            assertThat(answerTo("o: copy {} repeat i {abcd} [append o i/1 i: next i] o = {ac}")).isEqualTo("#(true)");
            assertThat(answerTo("s: [1 2 3 4 5] o: copy [] forall s [append o s/1 s: next s] o")).isEqualTo("[1 3 5]");
        }

        @Test
        @DisplayName("and a counter of another kind ends the loop with an error")
        void refusesAnotherKind() {
            assertThat(refusalOf("repeat i 5 [i: {a}]")).isEqualTo("[invalid-type #(string!)]");
            assertThat(refusalOf("for i 1 5 1 [i: 1.5]")).isEqualTo("[invalid-type #(decimal!)]");
            assertThat(refusalOf("for i 1.0 5 1 [i: 1]")).isEqualTo("[invalid-type #(integer!)]");
            assertThat(refusalOf("for i [1 2 3] 2 1 [i: 5]")).isEqualTo("[invalid-type 5]");
        }
    }

    @Nested
    @DisplayName("FOR")
    class For {

        @Test
        @DisplayName("with three pairs walks a grid, across and then down")
        void walksAGrid() {
            assertThat(answerTo("o: copy [] for x 1x1 3x2 2x1 [append o x] o")).isEqualTo("[1x1 3x1 1x2 3x2]");
            assertThat(answerTo("o: copy [] for x 2x2 1x1 -1x-1 [append o x] o")).isEqualTo("[2x2 1x2 2x1 1x1]");
        }

        @Test
        @DisplayName("over a series ends no later than its tail, where the body has the empty series")
        void endsAtTheTail() {
            assertThat(answerTo("o: copy [] for i [1 2] 5 1 [append/only o i] o")).isEqualTo("[[1 2] [2] []]");
            assertThat(answerTo("o: copy [] for i [1 2] 2 1 [append/only o i] o")).isEqualTo("[[1 2] [2]]");
        }

        @Test
        @DisplayName("over a series backwards stops at the head, however large the step")
        void stopsAtTheHead() {
            assertThat(answerTo("o: copy [] for i tail [1 2 3] 1 -2 [append o index? i] o")).isEqualTo("[4 2]");
            assertThat(answerTo("o: copy [] for i tail [1 2 3] 1 -99 [append o index? i] o")).isEqualTo("[4]");
        }

        @Test
        @DisplayName("over a series reads its step before its end, each as a number of 32 bits")
        void readsItsBounds() {
            assertThat(refusalOf("for i {ab} 0 1 [i]")).isEqualTo("[out-of-range 0]");
            assertThat(refusalOf("for i {ab} 0 3000000000 [i]")).isEqualTo("[out-of-range 3000000000]");
            assertThat(refusalOf("for i {ab} 3000000000 1 [i]")).isEqualTo("[out-of-range 3000000000]");
        }

        @Test
        @DisplayName("takes neither a hash nor a gob")
        void refusesAHash() {
            assertThat(answerTo("e: try [for i make hash! [1 2] 2 1 [i]] e/id")).isEqualTo("invalid-arg");
            assertThat(answerTo("e: try [for i make gob! [] 2 1 [i]] e/id")).isEqualTo("expect-arg");
        }
    }

    @Nested
    @DisplayName("REPEAT and LOOP")
    class RepeatAndLoop {

        @Test
        @DisplayName("REPEAT over an empty series runs its body once, with that series")
        void repeatsOnceOverNothing() {
            assertThat(answerTo("o: copy [] repeat i [] [append/only o i] o")).isEqualTo("[[]]");
            assertThat(answerTo("o: copy [] repeat i {} [append/only o i] o = [{}]")).isEqualTo("#(true)");
            assertThat(answerTo("o: copy [] repeat i tail [1 2] [append/only o i] o")).isEqualTo("[]");
        }

        @Test
        @DisplayName("LOOP drops the fraction of a decimal and of a percent")
        void loopsByADecimal() {
            assertThat(answerTo("n: 0 loop 2.9 [n: n + 1] n")).isEqualTo("2");
            assertThat(answerTo("n: 0 loop 250% [n: n + 1] n")).isEqualTo("2");
            assertThat(answerTo("n: 0 loop -1.5 [n: n + 1] n")).isEqualTo("0");
        }
    }

    @Nested
    @DisplayName("FORSKIP and FORALL")
    class ForskipAndForall {

        @Test
        @DisplayName("a step past either end leaves the loop, and the word is put back")
        void stepsPastTheEnds() {
            assertThat(answerTo("o: copy [] s: [1 2 3] forskip s 2147483647 [append o s/1] reduce [o index? s]"))
                    .isEqualTo("[[1] 1]");
            assertThat(answerTo("o: copy [] s: tail [1 2 3] forskip s -2 [append o index? s] reduce [o index? s]"))
                    .isEqualTo("[[2] 4]");
            assertThat(answerTo("o: copy [] s: at [1 2 3] 3 forskip s -2 [append o s/1] o")).isEqualTo("[3 1]");
        }

        @Test
        @DisplayName("a step past 32 bits is refused")
        void refusesAStepTooLarge() {
            assertThat(refusalOf("s: [1 2 3] forskip s 3000000000 [s]")).isEqualTo("[out-of-range 3000000000]");
            assertThat(refusalOf("s: [1 2 3] forskip s -3000000000 [s]")).isEqualTo("[out-of-range -3000000000]");
        }

        @Test
        @DisplayName("a word that holds a hash, a bitset or no series is refused")
        void refusesWhatIsNotStepped() {
            for (String held : List.of("make hash! [1 2]", "make bitset! 3", "9")) {
                assertThat(answerTo("s: " + held + " e: try [forall s [s]] e/id")).as(held).isEqualTo("invalid-arg");
                assertThat(answerTo("s: " + held + " e: try [forskip s 2 [s]] e/id")).as(held).isEqualTo("invalid-arg");
            }
        }

        @Test
        @DisplayName("BREAK leaves the word where the walk had got to")
        void breakLeavesTheWord() {
            assertThat(answerTo("s: next [1 2 3] forall s [if s/1 = 3 [break]] index? s")).isEqualTo("3");
            assertThat(answerTo("s: next [1 2 3] forall s [s/1] index? s")).isEqualTo("2");
        }
    }

    @Nested
    @DisplayName("CONTINUE and BREAK")
    class ContinueAndBreak {

        @Test
        @DisplayName("a last round cut short gives unset from every loop that counts")
        void givesUnset() {
            for (String loop : List.of("loop 2", "repeat i 2", "for i 1 2 1", "for i 1.0 2 1", "repeat i [1 2]",
                    "repeat i 2x2", "foreach i [1 2]", "forall s", "forskip s 1")) {
                assertThat(answerTo("s: [1 2] unset? " + loop + " [continue]")).as(loop).isEqualTo("#(true)");
            }
        }

        @Test
        @DisplayName("CONTINUE in UNTIL runs the body again, and in WHILE's condition runs the body")
        void inUntilAndWhile() {
            assertThat(answerTo("i: 0 until [i: i + 1 if i < 3 [continue] true] i")).isEqualTo("3");
            assertThat(answerTo("i: 0 while [i: i + 1 if i < 3 [continue] false] [i: i + 10] i")).isEqualTo("12");
        }

        @Test
        @DisplayName("BREAK gives unset, and BREAK/RETURN its value")
        void breaks() {
            assertThat(answerTo("unset? for i 1x1 2x2 1x1 [break]")).isEqualTo("#(true)");
            assertThat(answerTo("for i 1x1 2x2 1x1 [break/return i]")).isEqualTo("1x1");
            assertThat(answerTo("index? repeat i {abc} [if 2 = index? i [break/return i]]")).isEqualTo("2");
        }
    }
}
