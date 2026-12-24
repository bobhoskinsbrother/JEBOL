package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ATypeIsNamedByWhatItsWordHoldsFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    private static String refusalOf(String source) {
        return answerTo("e: try [" + source + "] reduce [e/id e/arg1]");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a word that holds a datatype or a typeset names it, whatever the word is called")
    @CsvSource(delimiter = '|', textBlock = """
            foo!: integer! f: func [x [foo!]] [x + 1] f 5          | 6
            foo: integer! f: func [x [foo]] [x + 1] f 5            | 6
            foo!: make typeset! [integer! tag!] f: func [x [foo!]] [x] f <a> | <a>
            x: integer! make typeset! [x tag!]                     | make typeset! [integer! tag!]
            make typeset! unbind [any-block!]                      | make typeset! [block! paren! path! set-path! get-path! lit-path! hash!]
            """)
    void looksTheWordUp(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused")
    @DisplayName("a function made with such a type refuses what the type does not hold")
    @CsvSource(delimiter = '|', textBlock = """
            foo!: integer! f: func [x [foo!]] [x] f "a"            | expect-arg
            string!: integer! f: func [x [string!]] [x] f "a"      | expect-arg
            """)
    void refusesOtherTypes(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] e/id")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a word that holds something else, or nothing and has no type's name, is refused by name")
    @CsvSource(delimiter = '|', textBlock = """
            make typeset! [integer]                    | [invalid-arg integer]
            make typeset! [none]                       | [invalid-arg none]
            make typeset! [any-block]                  | [invalid-arg any-block]
            make typeset! [zork!]                      | [invalid-arg zork!]
            make typeset! unbind [immediate!]          | [invalid-arg immediate!]
            make typeset! unbind [copyable!]           | [invalid-arg copyable!]
            make typeset! unbind [internal!]           | [invalid-arg internal!]
            integer!: 5 make typeset! [integer!]       | [invalid-arg integer!]
            func [x [zork!]] []                        | [invalid-arg zork!]
            func [x [string!] [integer!:]] []          | [invalid-arg integer!:]
            """)
    void refusesOtherWords(String source, String expected) {
        assertThat(refusalOf(source)).isEqualTo(expected);
    }
}
