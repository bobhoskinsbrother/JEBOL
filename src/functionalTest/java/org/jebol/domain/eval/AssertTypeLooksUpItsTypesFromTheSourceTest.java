package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AssertTypeLooksUpItsTypesFromTheSourceTest {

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
    @DisplayName("ASSERT/TYPE looks up a word once and refuses what is not a type by name")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            x: 5 assert/type [x integer!]                    | #(true)
            x: 5 assert/type [x number!]                     | #(true)
            x: 5 assert/type [x [string! integer!]]          | #(true)
            x: 5 assert/type [x string!]                     | [wrong-type x]
            x: 5 foo: integer! assert/type [x foo]           | #(true)
            x: 5 foo: [string! integer!] assert/type [x foo] | #(true)
            x: 5 foo: 7 assert/type [x foo]                  | [invalid-arg foo]
            x: 5 foo: 'integer! assert/type [x foo]          | [invalid-arg foo]
            x: 5 assert/type [x 'integer!]                   | [invalid-arg 'integer!]
            x: 5 assert/type [x (integer!)]                  | [invalid-arg (integer!)]
            x: 5 assert/type [x ['integer!]]                 | [invalid-type #(lit-word!)]
            x: 5 assert/type [x [5]]                         | [invalid-type #(integer!)]
            x: 5 assert/type [x [integer! 5]]                | #(true)
            x: 5 assert/type [x [[integer!]]]                | [invalid-type #(block!)]
            x: 5 assert/type [x "integer!"]                  | [invalid-arg "integer!"]
            """)
    void checkType(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
