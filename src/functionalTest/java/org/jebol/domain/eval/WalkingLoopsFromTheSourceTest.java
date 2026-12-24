package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;

class WalkingLoopsFromTheSourceTest {

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private void assertHolds(String source) {
        assertThat(answerTo(source)).as(source).isEqualTo("#(true)");
    }

    @Nested
    @DisplayName("REMOVE-EACH")
    class RemoveEach {

        @Test
        @DisplayName("takes out every value a round read, from any series it takes")
        void takesOutWholeRounds() {
            assertThat(answerTo("b: [1 2 3 4 5] remove-each [x y] b [x = 3] b")).isEqualTo("[1 2 5]");
            assertHolds("s: {abcdef} remove-each [x y] s [x = first {c}] s = {abef}");
            assertHolds("s: {aéücdé} remove-each [x y] s [x = first {ü}] s = {aédé}");
            assertThat(answerTo("b: #{010203040506} remove-each [x y] b [x = 3] b")).isEqualTo("#{01020506}");
            assertHolds("v: #(int32! [1 2 3 4 5]) remove-each [x y] v [x = 3] v = #(int32! [1 2 5])");
            assertHolds("v: #(float64! [1 2 3 4]) remove-each x v [x > 2] v = #(float64! [1 2])");
        }

        @Test
        @DisplayName("counts the values it took out, and no more than there were")
        void countsValues() {
            assertThat(answerTo("remove-each/count [x y] [1 2 3 4] [x = 3]")).isEqualTo("2");
            assertThat(answerTo("remove-each/count [x y] [1 2 3 4 5] [x = 5]")).isEqualTo("1");
            assertThat(answerTo("remove-each/count [k v] #[a 1 b 2 c 3] [v > 1]")).isEqualTo("2");
        }

        @Test
        @DisplayName("starts where the series stands and leaves what is before it")
        void startsWhereTheSeriesStands() {
            assertHolds("s: next {abcdef} remove-each x s [find {bd} x] {acef} = head s");
            assertThat(answerTo("index? remove-each x next [a b c] [x = 'b]")).isEqualTo("2");
        }

        @Test
        @DisplayName("keeps what a round cut short by CONTINUE read")
        void keepsOnContinue() {
            assertThat(answerTo("b: [1 2 3 4] remove-each x b [if x = 2 [continue] true] b")).isEqualTo("[2]");
        }

        @Test
        @DisplayName("has removed what it was asked to when the body leaves early")
        void removesBeforeLeaving() {
            assertThat(answerTo("b: [1 2 3 4] remove-each x b [if x = 3 [break] true] b")).isEqualTo("[3 4]");
            assertThat(answerTo("b: [1 2 3 4] reduce [remove-each x b [if x = 3 [break/return 9] true] b]"))
                    .isEqualTo("[9 [3 4]]");
            assertThat(answerTo("b: [1 2 3 4] remove-each/count x b [if x = 3 [break] true]")).isEqualTo("2");
            assertThat(answerTo("b: [1 2 3 4] catch [remove-each x b [if x = 3 [throw 9] true]] b"))
                    .isEqualTo("[3 4]");
            assertThat(answerTo("b: [1 2 3 4] try [remove-each x b [if x = 3 [1 / 0] x = 1]] b"))
                    .isEqualTo("[2 3 4]");
        }

        @Test
        @DisplayName("refuses a protected series before the first round, unless there is nothing in it")
        void refusesAProtectedSeries() {
            assertThat(answerTo("n: 0 e: try [remove-each x protect [1 2] [n: n + 1 false]] reduce [e/id n]"))
                    .isEqualTo("[protected 0]");
            assertThat(answerTo("remove-each x protect [] [true]")).isEqualTo("[]");
        }
    }

    @Nested
    @DisplayName("MAP-EACH")
    class MapEach {

        @Test
        @DisplayName("adds nothing for a round cut short or one that gives unset")
        void addsNothing() {
            assertThat(answerTo("map-each a [1 2 3] [if a = 2 [continue] a]")).isEqualTo("[1 3]");
            assertThat(answerTo("map-each a [1 2 3] [either a = 2 [()] [a]]")).isEqualTo("[1 3]");
        }

        @Test
        @DisplayName("gives what it has made so far on BREAK, and the value of BREAK/RETURN")
        void leavesEarly() {
            assertThat(answerTo("map-each a [1 2 3] [if a = 2 [break] a]")).isEqualTo("[1]");
            assertThat(answerTo("map-each a [1 2 3] [if a = 2 [break/return 9] a]")).isEqualTo("9");
        }

        @Test
        @DisplayName("walks what the body adds and not what it takes away")
        void walksTheLiveBlock() {
            assertThat(answerTo("b: [1 2 3] map-each a b [if a < 3 [append b a + 10] a]")).isEqualTo("[1 2 3 11 12]");
            assertThat(answerTo("b: [1 2 3 4] map-each a b [clear at b 3 a]")).isEqualTo("[1 2]");
        }
    }

    @Nested
    @DisplayName("FOREACH over fields")
    class OverFields {

        @Test
        @DisplayName("one word is each field's name, bound to its object")
        void bindsTheNames() {
            assertThat(answerTo("o: copy [] foreach w object [a: 1 b: 2] [append o get w] o")).isEqualTo("[1 2]");
        }

        @Test
        @DisplayName("of an error, a module and a port as of an object")
        void walksWhatHoldsFields() {
            assertThat(answerTo("o: copy [] foreach w try [1 / 0] [append o to word! w] o"))
                    .isEqualTo("[code type id arg1 arg2 arg3 near where]");
            assertThat(answerTo("o: copy [] foreach w module [][a: 1 b: 2] [append o to word! w] o"))
                    .isEqualTo("[lib-local a b]");
            assertThat(answerTo("foreach w system/ports/input [if w = 'spec [break/return 1]]")).isEqualTo("1");
        }

        @Test
        @DisplayName("passes over a hidden field")
        void passesOverHiddenFields() {
            assertThat(answerTo("x: object [a: 1 b: 2] protect/hide 'x/a o: copy [] foreach w x [append o w] o"))
                    .isEqualTo("[b]");
        }

        @Test
        @DisplayName("a third word is refused by name while there is something left for it")
        void refusesAThirdWord() {
            assertThat(answerTo("e: try [foreach [a b c] object [a: 1 b: 2] [a]] reduce [e/id e/arg1]"))
                    .isEqualTo("[invalid-arg c]");
            assertThat(answerTo("e: try [foreach [a b c] #[a 1 b 2] [a]] reduce [e/id e/arg1]"))
                    .isEqualTo("[invalid-arg c]");
            assertThat(answerTo("foreach [a b c] #[a 1] [break/return reduce [a b c]]")).isEqualTo("[a 1 _]");
        }
    }

    @Nested
    @DisplayName("FOREACH over a map")
    class OverAMap {

        @Test
        @DisplayName("a word with a set-word after it takes each key twice, and with one before it once")
        void stepsByTheLastName() {
            assertThat(answerTo("o: copy [] foreach [k p:] #[a 1 b 2] [append o k] o")).isEqualTo("[a a b b]");
            assertThat(answerTo("o: copy [] foreach [p: k] #[a 1 b 2] [append o k] o")).isEqualTo("[a b]");
        }

        @Test
        @DisplayName("walks a key the body adds")
        void walksAnAddedKey() {
            assertThat(answerTo("m: #[a 1 b 2] o: copy [] foreach [k v] m [append o k if k = 'a [m/c: 3]] o"))
                    .isEqualTo("[a b c]");
        }
    }

    @Nested
    @DisplayName("FOREACH over a series the body changes")
    class OverAChangingSeries {

        @Test
        @DisplayName("reads what stands at the next place now")
        void readsTheNextPlace() {
            assertThat(answerTo("b: [1 2 3] o: copy [] foreach x b [append o x if x = 1 [remove b]] o"))
                    .isEqualTo("[1 3]");
            assertThat(answerTo("b: [1 2 3] o: copy [] foreach x b [append o x clear b] o")).isEqualTo("[1]");
            assertHolds("s: {abc} o: copy {} foreach x s [append o x if x = first {a} [append s {d}]] o = {abcd}");
        }
    }

    @Test
    @Timeout(20)
    @DisplayName("a long string, binary or map takes time in proportion to its length")
    void walksALongSeriesInLinearTime() {
        assertThat(answerTo("s: append/dup copy {} {é} 300000 n: 0 foreach c s [n: n + 1] n")).isEqualTo("300000");
        assertThat(answerTo("s: append/dup copy #{} 7 300000 n: 0 foreach c s [n: n + 1] n")).isEqualTo("300000");
        assertThat(answerTo("""
                m: make map! 100000 repeat i 100000 [m/:i: i]
                n: 0 foreach [k v] m [n: n + 1] n""")).isEqualTo("100000");
        assertThat(answerTo("s: append/dup copy {} {ab} 150000 remove-each c s [c = first {a}] length? s"))
                .isEqualTo("150000");
    }
}
