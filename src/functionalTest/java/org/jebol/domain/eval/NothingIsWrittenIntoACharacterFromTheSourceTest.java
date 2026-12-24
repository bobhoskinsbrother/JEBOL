package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class NothingIsWrittenIntoACharacterFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("a path into a character writes nothing, however far it goes on")
    @CsvSource(delimiter = '|', textBlock = """
            c: #"a" c/foo: 5                                           | [bad-path-set c/foo:]
            c: #"a" c/1: 5                                             | [bad-path-set c/1:]
            c: #"a" c/size: 5                                          | [bad-path-set c/size:]
            c: #"a" c/size/1: 5                                        | [bad-path-set c/size/1:]
            c: #"a" c/foo/1: 5                                         | [bad-path-set c/foo/1:]
            """)
    void refusesWriting(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("only a plain word names a part of a character")
    @CsvSource(delimiter = '|', textBlock = """
            c: #"a" c/'size                                            | [invalid-path c/'size]
            c: #"a" c/(quote /width)                                   | [invalid-path c/(quote /width)]
            c: #"a" c/(quote #size)                                    | [invalid-path c/(quote #size)]
            c: #"a" c/foo                                              | [invalid-path c/foo]
            """)
    void refusesNaming(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }
}
