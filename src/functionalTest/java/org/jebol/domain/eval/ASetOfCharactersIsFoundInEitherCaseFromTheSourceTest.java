package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ASetOfCharactersIsFoundInEitherCaseFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("FIND and SELECT look for a set of characters in either case, unless asked to mind it")
    @CsvSource(delimiter = '|', textBlock = """
            find "aBb" charset "b"                     | #(string! "aBb" 2)
            find "ÉéX" charset "é"                     | "ÉéX"
            find/case "aBb" charset "b"                | #(string! "aBb" 3)
            find/same "aBb" charset "b"                | #(string! "aBb" 3)
            find "Bab" complement charset "b"          | #(string! "Bab" 2)
            find/case "Bab" complement charset "b"     | "Bab"
            find <aBb> charset "b"                     | #(tag! "aBb" 2)
            find/last "abBc" charset "b"               | #(string! "abBc" 3)
            find/reverse tail "abBc" charset "b"       | #(string! "abBc" 3)
            find/match "Bb" charset "b"                | "Bb"
            find/tail "aBb" charset "b"                | #(string! "aBb" 3)
            select "aBcb" charset "b"                  | #"c"
            find #{42} charset "b"                     | _
            """)
    void findsEitherCase(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("so REPLACE changes both")
    @CsvSource(delimiter = '|', textBlock = """
            replace "aXbxc" charset "x" "-"            | "a-bxc"
            replace/all "aXbxc" charset "x" "-"        | "a-b-c"
            replace/all/case "aXbxc" charset "x" "-"   | "aXb-c"
            """)
    void replacesEitherCase(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
