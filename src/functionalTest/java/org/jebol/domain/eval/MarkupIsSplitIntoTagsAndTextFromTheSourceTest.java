package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class MarkupIsSplitIntoTagsAndTextFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("comments, quoted marks and characters that open no tag")
    @CsvSource(delimiter = '|', textBlock = """
            load/as {<!--é>x} 'markup                                 | ["!--é>x"]
            load/as {<!--a>x} 'markup                                  | [<!--a> "x"]
            load/as {<!--abc>x} 'markup                                | ["!--abc>x"]
            load/as {<!--abcd>x-->y} 'markup                           | [<!--abcd>x--> "y"]
            load/as {<!--> -->y} 'markup                               | [<!--> --> "y"]
            load/as {<!-- a --} 'markup                                | ["!-- a --"]
            load/as {<a b="c>d} 'markup                                | [{a b="c>d}]
            load/as {<a b="c>d" e>f} 'markup                           | [<a b="c>d" e> "f"]
            load/as {<a b='c">d' e>f} 'markup                          | [<a b='c">d' e> "f"]
            load/as {} 'markup                                         | []
            load/as { } 'markup                                        | [" "]
            load/as {<} 'markup                                        | ["<"]
            load/as {<<a>} 'markup                                     | ["<" <a>]
            load/as {<a<b>} 'markup                                    | [<a<b>]
            load/as {<+a>} 'markup                                     | ["<+a>"]
            load/as {</a>b</c>} 'markup                                | [</a> "b" </c>]
            load/as {<a b=">} 'markup                                  | [{a b=">}]
            decode 'markup #{003C613E78}                               | ["^@" <a> "x"]
            """)
    void splits(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
