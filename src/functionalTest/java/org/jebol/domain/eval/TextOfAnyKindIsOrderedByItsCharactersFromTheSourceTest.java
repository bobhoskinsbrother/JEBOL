package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TextOfAnyKindIsOrderedByItsCharactersFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("Two kinds of text are ordered by their characters, a tag without its brackets, and SORT puts one kind before another")
    @CsvSource(delimiter = '|', textBlock = """
            "b" < %a                                                   | #(false)
            "A" < %b                                                   | #(true)
            %a < "B"                                                   | #(true)
            %f < "http://x"                                            | #(true)
            <b> > "a"                                                  | #(true)
            http://a < "b"                                             | #(false)
            "a" < @b                                                   | #(true)
            @a < @a1                                                   | #(true)
            <a> < <a b>                                                | #(true)
            <a> < <a1>                                                 | #(true)
            <a1> < <a>                                                 | #(false)
            max %a "b"                                                 | "b"
            min "b" %a                                                 | %a
            sort [<a1> <a> <a b>]                                      | [<a> <a b> <a1>]
            sort/case [<a1> <a> <A b>]                                 | [<A b> <a> <a1>]
            sort ["b" %a]                                              | ["b" %a]
            sort [%b "a"]                                              | ["a" %b]
            sort/reverse [%a "b" <c>]                                  | [<c> %a "b"]
            "_" < "A"                                                  | #(true)
            "Z" < "_"                                                  | #(false)
            sort ["a" "_" "B" "[" "Z" "`"]                             | ["[" "_" "`" "a" "B" "Z"]
            (next "za") < %b                                           | #(true)
            """)
    void comparesByText(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
