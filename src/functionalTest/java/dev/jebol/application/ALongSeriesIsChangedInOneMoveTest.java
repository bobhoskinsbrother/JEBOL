package dev.jebol.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
class ALongSeriesIsChangedInOneMoveTest {

    private static final String BINARY = "append/dup make binary! 3000000 #{0102} 1500000";
    private static final String STRING = "append/dup make string! 3000000 {ab} 1500000";
    private static final String BLOCK = "append/dup make block! 1000000 [1 2] 500000";
    private static final String VECTOR = "make vector! [uint8! 3000000]";

    private final Interpreter interpreter =
            AnInterpreter.withBounds(Bounds.standard().withTimeLimit(Duration.ofSeconds(60)));

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest
    @CsvSource({BINARY, STRING, BLOCK, VECTOR})
    @DisplayName("a million elements are removed or taken from the front at once")
    void removesManyAtOnce(String making) {
        assertThat(run(String.format("""
                long: %s
                size: length? long
                last-one: last long
                remove/part long size / 2
                half: length? long
                took: length? take/part long half - 2
                reduce [half = (size / 2) took = (half - 2) length? long last-one = last long]""", making)))
                .isEqualTo("[#(true) #(true) 2 #(true)]");
    }

    @ParameterizedTest
    @CsvSource({BINARY, STRING, BLOCK})
    @DisplayName("and changed for another run at once, or put into another series")
    void changesManyAtOnce(String making) {
        assertThat(run(String.format("""
                long: %s
                size: length? long
                other: copy long
                change/part long other size / 2
                grown: length? long
                insert next long other
                reduce [grown = (size + (size / 2)) (length? long) = (grown + size)]""", making)))
                .isEqualTo("[#(true) #(true)]");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "remove/part skip {abcdef} 2 -5 | {cdef}",
            "remove/part skip #{010203} 1 -9 | #{0203}",
            "remove/part skip [1 2 3] 1 -9 | [2 3]",
            "take/part skip {abcdef} 2 -5 | {ab}",
            "head change/part skip {abcdef} 2 {X} -5 | {Xcdef}",
    })
    @DisplayName("a count that reaches back past the head takes only what is before the place, as in R3")
    void reachesBackOnlyToHead(String source, String left) {
        assertThat(run(String.format("equal? %s %s", source, left))).isEqualTo("#(true)");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "find/any {a^(1F600)bcb} {b?b} | {bcb}",
            "find/any/tail {a^(1F600)bcb} {?b} | {cb}",
            "find/any {aXbXXc} {b*c} | {bXXc}",
    })
    @DisplayName("a pattern counts characters, whichever they are")
    void matchesPatternByCharacter(String source, String found) {
        assertThat(run(String.format("equal? %s %s", source, found))).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a pattern of many stars that matches nothing ends quickly")
    void refusesManyStarsQuickly() {
        assertThat(run("find/any/match append/dup copy {} {a} 5000 append append/dup copy {} {*a} 30 {b}"))
                .isEqualTo("_");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "append/dup make string! 40000 {ab} 20000 | {a} | {xyz} | {xyzb}",
            "append/dup make binary! 40000 #{0102} 20000 | #{01} | #{030405} | #{03040502}",
    })
    @DisplayName("every place in a long text is replaced, each found without reading the rest")
    void replacesThroughout(String making, String sought, String put, String repeated) {
        assertThat(run(String.format("""
                changed: replace/all %s %s %s
                equal? changed append/dup copy %s %s 19999""", making, sought, put, repeated, repeated)))
                .isEqualTo("#(true)");
    }
}
