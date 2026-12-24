package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ARefIsWrittenPlainlyWhenItReadsBackFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a ref with a character that would end it is written as a construct")
    @CsvSource(delimiter = '|', textBlock = """
            mold to ref! "a b"                                         | {#(ref! "a b")}
            mold to ref! "a@b"                                         | {#(ref! "a@b")}
            mold to ref! "a(b"                                         | {#(ref! "a(b")}
            mold to ref! "a;b"                                         | {#(ref! "a;b")}
            mold to ref! "a/b"                                         | {#(ref! "a/b")}
            mold to ref! "a%b"                                         | "@a%b"
            mold to ref! "a:b"                                         | "@a:b"
            mold to ref! "a<b"                                         | "@a<b"
            mold to ref! ""                                            | "@"
            to binary! mold to ref! "a^(A0)b"                          | #{4061C2A062}
            to binary! mold to ref! "a^(2003)b"                        | #{4061E2808362}
            to binary! mold to ref! "a^(7F)b"                          | #{2328726566212022615E28374629622229}
            """)
    void writes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
