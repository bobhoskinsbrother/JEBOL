package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ASearchByRecordsLooksForWhatAnySearchDoesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.form(AnInterpreter.create().run(String.format("""
                set/any 'result try [%s]
                either error? :result [
                    mold/all/flat reduce [result/id :result/arg1]
                ] [
                    mold/all/flat :result
                ]""", source)).value());
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("text, words and binaries are looked for at each record, minding case only with /CASE")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            find/skip ["ab" 1 "b" 2] "b" 2      | #(block! ["ab" 1 "b" 2] 3)
            find/skip ["B" 1 "b" 2] "b" 2       | ["B" 1 "b" 2]
            find/skip/case ["B" 1 "b" 2] "b" 2  | #(block! ["B" 1 "b" 2] 3)
            find/skip ["b" 1] @b 2              | _
            find/skip [B 1 b 2] 'b 2            | [B 1 b 2]
            find/skip/case [B 1 b 2] 'b 2       | #(block! [B 1 b 2] 3)
            find/skip [a #{01} b #{02}] #{02} 2 | _
            find/skip [#{01} a #{02} b] #{02} 2 | #(block! [#{01} a #{02} b] 3)
            """)
    void findByRecords(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("datatypes, blocks and sets of characters are looked for at each record as FIND looks for them")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            find/skip [1 a 2 b] integer! 2             | [1 a 2 b]
            find/skip [1 a "x" b] any-string! 2        | #(block! [1 a "x" b] 3)
            find/skip [1 2 [3 4] 5] [3 4] 2            | _
            find/skip/only [1 2 [3 4] 5] [3 4] 2       | #(block! [1 2 [3 4] 5] 3)
            find/skip [1 2 3 4 5 6] [3 4] 2            | #(block! [1 2 3 4 5 6] 3)
            find/skip [1 2 3 4 5 6] [2 3] 2            | _
            find/skip [1 2 #"b" 1] charset "b" 2       | _
            find [1 2 #"b" 1] charset "b"              | _
            find [1 #(bitset! #{00}) 3] make bitset! 8 | #(block! [1 #(bitset! #{00}) 3] 2)
            """)
    void findOtherKindsByRecords(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} | gives {1}")
    @DisplayName("/TAIL, /PART and SELECT/SKIP go by records too")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            find/skip/tail [a 1 "b" 2] "b" 2     | #(block! [a 1 "b" 2] 4)
            find/skip/part ["a" 1 "b" 2] "b" 2 2 | _
            select/skip ["a" 1 "b" 2] "b" 2      | 2
            select/skip [1 "a" 2 "b"] "a" 2      | _
            select/skip/case ["B" 1 "b" 2] "b" 2 | 2
            """)
    void selectByRecords(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
