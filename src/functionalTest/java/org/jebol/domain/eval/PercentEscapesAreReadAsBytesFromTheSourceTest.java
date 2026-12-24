package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PercentEscapesAreReadAsBytesFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("escapes are read and written over the bytes of the text")
    @CsvSource(delimiter = '|', textBlock = """
            dehex "a🙂%20b"                                          | "a🙂 b"
            dehex "🙂"                                               | "🙂"
            dehex "%F0%9F%99%82"                                       | "🙂"
            dehex "é%20b"                                             | "é b"
            dehex "%C3%A9"                                             | "é"
            dehex "a%２0b"                                            | "a%２0b"
            dehex "a%2"                                                | "a%2"
            dehex "%%20"                                               | "% "
            dehex/uri "a+b%20c"                                        | "a b c"
            dehex/uri/escape "a_b=20c" #"="                            | "a b c"
            dehex/uri/escape "a+b+20c" #"+"                            | "a b c"
            dehex #{61E93230}                                          | #{61E93230}
            dehex #{25433325}                                          | #{C325}
            dehex/escape #{61E93230} #"é"                             | #{6120}
            enhex "a🙂 b"                                            | "a%F0%9F%99%82%20b"
            enhex #{61E920}                                            | #{61254539253230}
            enhex/escape #{61E920} #"é"                               | #{61E94539E93230}
            enhex/uri/escape "a b_c" #"="                              | "a_b=5Fc"
            """)
    void readsBytes(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
