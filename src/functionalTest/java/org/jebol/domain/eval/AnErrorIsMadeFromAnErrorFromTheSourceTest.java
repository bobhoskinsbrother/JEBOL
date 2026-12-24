package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AnErrorIsMadeFromAnErrorFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("an error made from an object or another error keeps its fields")
    @CsvSource(delimiter = '|', textBlock = """
            x: try [make error! object [type: 'math id: 'overflow Bee: 6]] words-of x | [code type id arg1 arg2 arg3 near where Bee]
            x: try [make error! object [type: 'math id: 'overflow Bee: 6]] x/bee | 6
            x: try [make error! object [type: 'math id: 'overflow Bee: 6]] x/bee: 7 x/bee | 7
            x: try [make error! object [type: 'math id: 'overflow Bee: 6]] select x 'bee | 6
            x: try [make error! object [type: 'math id: 'overflow Bee: 6]] get in x 'bee | 6
            x: try [make error! object [type: 'math id: 'overflow Bee: 6]] words-of copy x | [code type id arg1 arg2 arg3 near where Bee]
            x: try [make error! object [type: 'math id: 'overflow Bee: 6]] words-of to object! x | [code type id arg1 arg2 arg3 near where Bee]
            x: try [make error! object [type: 'math id: 'overflow near: [5] where: 6]] x/near | [5]
            x: try [make error! object [type: 'math id: 'overflow near: [5] where: 6]] x/where | 6
            x: try [make error! "a"] y: try [make error! x] y/arg1     | "a"
            x: try [make error! "a"] y: try [make error! x] append y/arg1 "b" x/arg1 | "a"
            x: try [make error! "a"] y: try [make error! x] same? x y  | #(false)
            x: try [1 / 0] y: try [make error! x] y/code               | 400
            x: try [1 / 0] y: try [make error! x] y/near               | #(block! [1 / 0] 2)
            x: try [1 / 0] x/id: 'overflow y: try [make error! x] y/code | 401
            x: try [1 / 0] y: try [to error! x] y/id                   | zero-divide
            b: 5 try [make error! [type: 'math id: 'overflow b: 6]] b  | 6
            x: try [make error! [type: 'math id: 'overflow b: 6]] words-of x | [code type id arg1 arg2 arg3 near where]
            x: try [make error! "a"] y: try [make x [type: 'math id: 'overflow]] y/id | overflow
            """)
    void keepsFields(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("what names no error is refused")
    @CsvSource(delimiter = '|', textBlock = """
            x: try [make error! "a"] to x "b"                          | [bad-make-arg #(error!)]
            x: try [make error! "a"] to x 5                            | [bad-make-arg #(error!)]
            x: try [make error! "a"] y: try [make error! 'b] do y      | [invalid-arg b]
            x: try [1 / 0] x/id: 'foo make error! x                    | [invalid-arg foo]
            make error! object [type: "math" id: 'overflow]            | [invalid-arg "math"]
            make error! object [type: 'math id: none]                  | [invalid-error _]
            make error! []                                             | [invalid-error _]
            make error! 5                                              | [invalid-arg 5]
            """)
    void refusesSpec(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("two errors are equal when their fields are")
    @CsvSource(delimiter = '|', textBlock = """
            x: try [make error! "a"] y: try [make error! "a"] x = y    | #(true)
            x: try [make error! "a"] y: try [make error! "A"] x = y    | #(true)
            x: try [make error! "a"] y: try [make error! "b"] x = y    | #(false)
            x: try [make error! "a"] y: copy x x == y                  | #(true)
            x: try [make error! "a"] y: copy x same? x y               | #(false)
            x: try [make error! "a"] y: try [make error! "a"] y/arg2: 5 x = y | #(false)
            x: try [make error! "a"] y: try [make error! "a"] not none? find reduce [y] x | #(true)
            x: try [make error! "a"] x = to object! x                  | #(false)
            """)
    void comparesFields(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
