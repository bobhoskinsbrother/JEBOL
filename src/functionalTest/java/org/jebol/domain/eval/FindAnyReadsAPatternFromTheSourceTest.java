package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class FindAnyReadsAPatternFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a star at the pattern's end needs a character to stand for")
    @CsvSource(delimiter = '|', textBlock = """
            find/any "abc" "abc*"                    | _
            find/any "abcd" "abc*"                   | "abcd"
            find/any "aab" "a?b*"                    | _
            find/any/part "abcabd" "b*" 2            | _
            find/any/part "abcabd" "b*a" 4           | #(string! "abcabd" 2)
            find/any "abcd" "*"                      | "abcd"
            """)
    void endsInAStar(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a pattern that begins with a star is found at the head")
    @CsvSource(delimiter = '|', textBlock = """
            find/any skip "abcabc" 3 "*b"            | "abcabc"
            find/any next "abc" "*"                  | "abc"
            find/any/last "abcabd" "*b"              | "abcabd"
            find/any skip "abcabc" 3 "?b"            | #(string! "abcabc" 4)
            """)
    void beginsWithAStar(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("looking backwards, a star reads forwards to the end and gives up there")
    @CsvSource(delimiter = '|', textBlock = """
            find/any/reverse tail "abcabd" "a*c"       | _
            find/any/reverse tail "abcabd" "*b"        | _
            find/any/reverse tail "abcabd" "ab?"       | #(string! "abcabd" 4)
            find/any/reverse/tail tail "abcabd" "a*"   | #(string! "abcabd" 4)
            find/any/last/tail "abcabd" "a*"           | #(string! "abcabd" 4)
            find/any "abcabcabd" "a*bd"                | "abcabcabd"
            """)
    void looksBackwards(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("case counts under /CASE and /SAME, where what follows a star is taken as matched after a mismatch")
    @CsvSource(delimiter = '|', textBlock = """
            find/any/same "aBcd" "b*d"               | _
            find/any/case "aBcd" "b*d"               | _
            find/any "aBcd" "b*d"                    | #(string! "aBcd" 2)
            find/any "aXYZb" "a*Yb"                  | _
            find/any/case "aXYZb" "a*Yb"             | "aXYZb"
            """)
    void mindsCase(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a binary is searched by pattern too, with case counting")
    @CsvSource(delimiter = '|', textBlock = """
            find/any #{616263} "b?"                  | #(binary! #{616263} 2)
            find/any #{616263} #{612A}               | #{616263}
            find/any #{614263} "ab?"                 | _
            find/any/tail #{616263} "a?"             | #(binary! #{616263} 3)
            find/any/with #{616263} "a%" "#%"        | #{616263}
            find/any #{612A63} #"*"                  | #(binary! #{612A63} 2)
            find/any #{00FF62} #{3F62}               | #(binary! #{00FF62} 2)
            find/any #{FF6263} #{FF2A63}             | #{FF6263}
            """)
    void searchesABinary(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a char, a set of characters and a tag are looked for as themselves")
    @CsvSource(delimiter = '|', textBlock = """
            find/any "a*c" #"*"                      | #(string! "a*c" 2)
            find/any "abc" charset "b"               | #(string! "abc" 2)
            find/any "a<bc>" <b?>                    | _
            find/any "a<b?>" <b?>                    | #(string! "a<b?>" 2)
            """)
    void looksForItself(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("SELECT/ANY gives what stands after the match")
    @CsvSource(delimiter = '|', textBlock = """
            select/any "abcabd" "b?a"                | #"b"
            select/any "abcabd" "*b"                 | #"c"
            select/any "abcabd" "a*"                 | _
            """)
    void selectsAfterTheMatch(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
