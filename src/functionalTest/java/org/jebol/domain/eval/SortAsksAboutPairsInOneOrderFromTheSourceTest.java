package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SortAsksAboutPairsInOneOrderFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} | asks {1}")
    @DisplayName("the comparator sees the pairs in the order an insertion sort meets them")
    @CsvSource(delimiter = '|', textBlock = """
            3 1 2         | 13 23 21
            5 3 1 2 4 9 8 | 35 15 13 25 23 21 45 43 95 89 85
            1 1 1         | 11 11
            """)
    void askInOrder(String values, String asked) {
        assertThat(answerTo(String.format("""
                asked: copy []
                sort/compare [%s] func [x y] [append asked x * 10 + y x < y]
                mold/only asked""", values))).isEqualTo('"' + asked + '"');
    }

    @ParameterizedTest(name = "{0} values, each {1} | {2} asked, summing to {3}")
    @DisplayName("up to 32 values are sorted by insertion, and more in runs that are merged")
    @CsvSource(delimiter = '|', textBlock = """
            32  | 33 - i       | 992  | 3766404948
            33  | 33 - i       | 66   | 1317361117
            100 | i * 37 % 101 | 1792 | 2674055597
            300 | i * i % 17   | 5294 | 2617636783
            """)
    void askInRuns(String howMany, String each, String asked, String sum) {
        assertThat(answerTo(String.format("""
                values: copy []
                repeat i %s [append values %s]
                asked: copy []
                sort/compare values func [x y] [repend asked [x y] x < y]
                reduce [length? asked checksum mold asked 'crc32]""", howMany, each)))
                .isEqualTo(String.format("[%s %s]", asked, sum));
    }

    @ParameterizedTest(name = "{0} values, each {1}")
    @DisplayName("the values end up in order however many runs they were cut into")
    @CsvSource(delimiter = '|', textBlock = """
            31   | i * 37 % 101
            64   | 65 - i
            65   | i * i % 17
            1000 | i * 7919 % 1009
            1000 | either i < 500 [i] [1000 - i]
            """)
    void leaveInOrder(String howMany, String each) {
        assertThat(answerTo(String.format("""
                values: copy []
                repeat i %s [append values %s]
                sort values
                before: first values
                foreach value values [if value < before [return false] before: value]
                true""", howMany, each))).isEqualTo("#(true)");
    }
}
