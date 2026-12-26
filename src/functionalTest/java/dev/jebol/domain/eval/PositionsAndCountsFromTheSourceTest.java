package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PositionsAndCountsFromTheSourceTest {

    private final Interpreter interpreter = AnInterpreter.create();

    private String answerTo(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String refusalOf(String source) {
        return answerTo("e: try [" + source + "] reduce [e/id :e/arg1]");
    }

    @Nested
    @DisplayName("AT, SKIP and ATZ count from where the series stands")
    class AtSkipAndAtz {

        @Test
        @DisplayName("AT has no place zero, so nought and one are the same place and -1 is the one before")
        void atCountsAsPickDoes() {
            assertThat(answerTo("index? at tail [1 2 3] 1")).isEqualTo("4");
            assertThat(answerTo("index? at tail [1 2 3] 0")).isEqualTo("4");
            assertThat(answerTo("index? at tail [1 2 3] -1")).isEqualTo("3");
            assertThat(answerTo("index? at next [1 2 3] 2")).isEqualTo("3");
        }

        @Test
        @DisplayName("ATZ goes on by the count itself")
        void atzCountsFromNought() {
            assertThat(answerTo("index? atz [1 2 3] 1")).isEqualTo("2");
            assertThat(answerTo("index? atz next [1 2 3] 1")).isEqualTo("3");
            assertThat(answerTo("index? atz tail [1 2 3] -1")).isEqualTo("3");
        }

        @Test
        @DisplayName("each stops at the head and the tail")
        void stopsAtTheEnds() {
            for (String verb : List.of("at", "atz", "skip")) {
                assertThat(answerTo("index? " + verb + " next [1 2 3] -9")).as(verb).isEqualTo("1");
                assertThat(answerTo("index? " + verb + " next [1 2 3] 9")).as(verb).isEqualTo("4");
            }
        }

        @Test
        @DisplayName("a decimal and a percent lose their fraction")
        void dropsAFraction() {
            assertThat(answerTo("index? at {abc} 2.9")).isEqualTo("2");
            assertThat(answerTo("index? at {abc} 150%")).isEqualTo("1");
        }

        @Test
        @DisplayName("true counts one and false two, less one to SKIP as to AT")
        void readsALogic() {
            assertThat(answerTo("reduce [index? at {abc} true index? at {abc} false]")).isEqualTo("[1 2]");
            assertThat(answerTo("reduce [index? skip {abc} true index? skip {abc} false]")).isEqualTo("[1 2]");
            assertThat(answerTo("reduce [index? atz {abc} true index? atz {abc} false]")).isEqualTo("[2 3]");
        }
    }

    @Test
    @DisplayName("a position or a count past 32 bits is refused by name wherever one is read")
    void refusesNumbersPastThirtyTwoBits() {
        for (String call : List.of("at [1 2] N", "atz [1 2] N", "skip [1 2] N", "pick [1 2] N", "poke [1 2] N 1",
                "n: N b: [1 2] b/:n", "n: N b: [1 2] b/:n: 1", "copy/part [1 2] N", "take/part [1 2] N",
                "remove/part [1 2] N", "append/dup [1 2] 3 N", "append/part [1 2] [3] N", "insert/part [1 2] [3] N",
                "change/part [1 2] 3 N", "sort/part [1 2] N", "reverse/part [1 2] N", "find/part [1 2] 1 N",
                "select/part [1 2] 1 N", "uppercase/part {ab} N", "copy/part {ab} N", "copy/part #{0102} N",
                "at #(int16! [1 2]) N", "pick {ab} N")) {
            for (String number : List.of("3000000000", "-3000000000", "10000000000.0")) {
                assertThat(refusalOf(call.replace("N", number))).as(call + " " + number)
                        .isEqualTo("[out-of-range " + number + "]");
            }
        }
    }

    @Test
    @DisplayName("and so is the size of a record, which is a whole number")
    void refusesRecordsPastThirtyTwoBits() {
        for (String call : List.of("sort/skip [1 2] N", "find/skip [1 2] 1 N", "select/skip [1 2] 1 N",
                "union/skip [1 2] [3] N", "unique/skip [1 2] N")) {
            for (String number : List.of("3000000000", "-3000000000")) {
                assertThat(refusalOf(call.replace("N", number))).as(call + " " + number)
                        .isEqualTo("[out-of-range " + number + "]");
            }
        }
    }

    @Nested
    @DisplayName("a negative /part")
    class ANegativePart {

        @Test
        @DisplayName("takes the values before the place, as far back as the head, and works from there")
        void countsBack() {
            assertThat(answerTo("copy/part tail [1 2 3 4] -2")).isEqualTo("[3 4]");
            assertThat(answerTo("copy/part tail [1 2 3 4] -99")).isEqualTo("[1 2 3 4]");
            assertThat(answerTo("b: tail [4 3 2 1] sort/part b -2 head b")).isEqualTo("[4 3 1 2]");
            assertThat(answerTo("b: tail [1 2 3 4] reverse/part b -2 head b")).isEqualTo("[1 2 4 3]");
            assertThat(answerTo("b: tail [1 2 3 4] reduce [take/part b -2 head b]")).isEqualTo("[[3 4] [1 2]]");
            assertThat(answerTo("b: tail [1 2 3 4] remove/part b -2 head b")).isEqualTo("[1 2]");
            assertThat(answerTo("b: at [1 2 3 4] 3 change/part b 9 -1 head b")).isEqualTo("[1 9 3 4]");
            assertThat(answerTo("append/part copy [] at [1 2 3 4 5 6] 4 -2")).isEqualTo("[2 3]");
        }

        @Test
        @DisplayName("gives FIND and SELECT its length alone, to look forward through")
        void isOnlyALengthToFind() {
            assertThat(answerTo("find/part at [1 2 3 4 5 6] 4 3 -2")).isEqualTo("_");
            assertThat(answerTo("find/part at [1 2 3 4 5 6] 4 5 -2")).isEqualTo("[5 6]");
            assertThat(answerTo("find/part at [1 2 3 4 5 6] 4 6 -2")).isEqualTo("_");
            assertThat(answerTo("{56} = find/part at {123456} 4 {5} -2")).isEqualTo("#(true)");
            assertThat(answerTo("select/part at [1 2 3 4 5 6] 4 4 -2")).isEqualTo("5");
        }
    }

    @Nested
    @DisplayName("PICK, POKE and a path count from where the series stands")
    class PickPokeAndPaths {

        @Test
        @DisplayName("a negative one goes back from there")
        void countsBack() {
            assertThat(answerTo("pick at [1 2 3 4] 3 -1")).isEqualTo("2");
            assertThat(answerTo("b: at [1 2 3 4] 3 poke b -1 9 head b")).isEqualTo("[1 9 3 4]");
            assertThat(answerTo("b: at [1 2 3 4] 3 n: -1 b/:n: 9 head b")).isEqualTo("[1 9 3 4]");
            assertThat(answerTo("v: at #(int16! [1 2 3 4]) 3 n: -1 v/:n: 9 to block! head v")).isEqualTo("[1 9 3 4]");
        }

        @Test
        @DisplayName("a place that is not there is refused, by the number to POKE and as it was written to a path")
        void refusesNoPlace() {
            assertThat(refusalOf("poke at [1 2 3 4] 3 -3 9")).isEqualTo("[out-of-range -3]");
            assertThat(refusalOf("poke [1 2 3 4] 0 9")).isEqualTo("[out-of-range 0]");
            assertThat(refusalOf("poke #(int16! [1 2]) 3 9")).isEqualTo("[out-of-range 3]");
            assertThat(refusalOf("v: #(int16! [1 2]) n: 3 v/:n: 9")).isEqualTo("[out-of-range :n]");
            assertThat(refusalOf("b: [1 2] n: 3 b/:n: 9")).isEqualTo("[invalid-path b/:n:]");
        }

        @Test
        @DisplayName("nothing is written at place nought of a block through a path")
        void writesNothingAtNought() {
            assertThat(answerTo("b: [1 2] n: 0 b/:n: 9 b")).isEqualTo("[1 2]");
        }

        @Test
        @DisplayName("a decimal is a key of its own in a map")
        void aDecimalIsAKey() {
            assertThat(answerTo("m: #[1 a] m/(1.5)")).isEqualTo("_");
            assertThat(answerTo("m: #[1 a] n: 1.5 m/:n: 2 reduce [m/1 m/(1.5)]")).isEqualTo("[a 2]");
        }
    }

    @Nested
    @DisplayName("a place given as a series")
    class APlaceGivenAsASeries {

        @Test
        @DisplayName("is one in the same series, or refused")
        void isInTheSameSeries() {
            assertThat(answerTo("b: [1 2 3] copy/part b next b")).isEqualTo("[1]");
            assertThat(answerTo("b: tail [1 2 3] copy/part b back b")).isEqualTo("[3]");
            assertThat(refusalOf("copy/part [1 2 3] next [1 2 3]")).isEqualTo("[invalid-part [2 3]]");
            assertThat(refusalOf("copy/part [1 2 3] {ab}")).startsWith("[invalid-part");
            assertThat(refusalOf("copy/part [1 2 3] 50%")).isEqualTo("[invalid-part 50%]");
        }
    }

    @Nested
    @DisplayName("the counts of other natives")
    class OtherNatives {

        @Test
        @DisplayName("SWAP-ENDIAN takes part of a binary from its place, and nothing before it")
        void swapEndian() {
            assertThat(answerTo("swap-endian/part #{01020304} 2")).isEqualTo("#{02010304}");
            assertThat(answerTo("head swap-endian/part tail #{01020304} -2")).isEqualTo("#{01020304}");
            assertThat(refusalOf("swap-endian/width #{01020304} 3")).isEqualTo("[invalid-arg 3]");
        }

        @Test
        @DisplayName("UPPERCASE takes part of a string from its place, backwards too")
        void uppercase() {
            assertThat(answerTo("strict-equal? {ABcd} uppercase/part {abcd} 2")).isEqualTo("#(true)");
            assertThat(answerTo("strict-equal? {abCD} head uppercase/part tail {abcd} -2")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("SWAP refuses a vector on either side")
        void swap() {
            assertThat(answerTo("v: #(int16! [1 2]) e: try [swap v next v] e/id")).isEqualTo("cannot-use");
            assertThat(answerTo("e: try [swap [1 2] #(int16! [1 2])] e/id")).isEqualTo("invalid-arg");
        }

        @Test
        @DisplayName("TAKE of no values from a paren, a path or a hash gives an empty block")
        void takesNothing() {
            for (String held : List.of("quote (1 2)", "'a/b", "make hash! [1 2]", "[1 2]")) {
                assertThat(answerTo("x: " + held + " take/part :x 0")).as(held).isEqualTo("[]");
                assertThat(answerTo("x: " + held + " take/all tail :x")).as(held).isEqualTo("[]");
            }
            assertThat(answerTo("x: quote (1 2) take/part :x 1")).isEqualTo("(1)");
        }

        @Test
        @DisplayName("TAKE/ALL/DEEP copies what it took to every depth")
        void takesDeeply() {
            assertThat(answerTo("i: [1] b: reduce [i] t: take/all/deep b append i 2 t")).isEqualTo("[[1]]");
        }
    }

    @Test
    @DisplayName("the place of an empty tag is molded as any other's is")
    void moldsTheTagsPlace() {
        assertThat(answerTo("""
                t: next copy <ab> clear head t {#(tag! "" 2)} = mold/all t""")).isEqualTo("#(true)");
    }
}
