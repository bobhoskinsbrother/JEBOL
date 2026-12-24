package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class APathToAnOperatorIsRefusedFromTheSourceTest {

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
    @DisplayName("a path that reaches an operator is refused, and a get-path gives the operator")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            o: object [f: :or] o/f 1 2         | [invalid-type #(op!)]
            o: object [f: :or] 1 o/f 2         | [invalid-type #(op!)]
            o: object [f: :+] reduce [1 o/f 2] | [invalid-type #(op!)]
            b: reduce [:or 1] b/1              | [invalid-type #(op!)]
            o: object [f: :+] same? :+ :o/f    | #(true)
            o: object [f: :add] o/f 1 2        | 3
            """)
    void followPathToOperator(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
