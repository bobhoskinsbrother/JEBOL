package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ComposeBuildsFromABlockOrAMapFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("COMPOSE gives back whatever is neither a block nor a map")
    @CsvSource(delimiter = '|', textBlock = """
            compose quote (a (1 + 1))                        | (a (1 + 1))
            compose/deep quote (a (1 + 1))                   | (a (1 + 1))
            compose first [a/(1 + 1)]                        | a/(1 + 1)
            type? compose make hash! [a (1 + 1)]             | #(hash!)
            compose 'a                                       | a
            compose [a (1 + 1)]                              | [a 2]
            select compose #[a (1 + 1)] 'a                   | 2
            """)
    void givesBackTheRest(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("COMPOSE/INTO puts it in whole, and a word or a path as what it holds")
    @CsvSource(delimiter = '|', textBlock = """
            head compose/into quote (1 + 1) []               | [(1 + 1)]
            a: 5 head compose/into 'a []                     | [5]
            o: make object! [a: 5] head compose/into first [o/a] [] | [5]
            head compose/into first ['a/b] []                | ['a/b]
            head compose/into first [a:] []                  | [a:]
            f: does [7] type? first head compose/into 'f []  | #(function!)
            length? head compose/into make hash! [a b] []    | 1
            head compose/into [a (1 + 1)] next [z y]         | [z a 2 y]
            e: try [compose/into unbind 'a []] e/id          | not-defined
            """)
    void putsItInWhole(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
