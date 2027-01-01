package dev.jebol.domain.eval;

import dev.jebol.application.AnInterpreter;
import dev.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OnlyAStringMakesAMoneyATupleOrAPairFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.evaluateCase(source));
    }

    @ParameterizedTest(name = "{0} is refused: {1}")
    @DisplayName("A file, tag or ref makes no money, tuple or pair")
    @CsvSource(delimiter = '|', textBlock = """
            make money! %1                                             | [bad-make-arg #(money!)]
            to money! @1                                               | [bad-make-arg #(money!)]
            make money! <1>                                            | [bad-make-arg #(money!)]
            make tuple! %1.2.3                                         | [bad-make-arg #(tuple!)]
            to tuple! <1.2.3>                                          | [bad-make-arg #(tuple!)]
            make pair! %1x2                                            | [bad-make-arg #(pair!)]
            to pair! @1x2                                              | [bad-make-arg #(pair!)]
            """)
    void refusesOtherText(String source, String expected) {
        assertThat(answerTo("e: try [" + source + "] reduce [e/id e/arg1]"))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is refused")
    @DisplayName("Spaces and tabs around a tuple or a pair do not count, but a line break or a comment is part of what is written")
    @CsvSource(delimiter = '|', textBlock = """
            tuple! | "1.2.3^/"
            tuple! | "1.2.3^M"
            tuple! | "^/1.2.3"
            tuple! | "1.^/2.3"
            tuple! | "1.2.3^@"
            pair!  | "1x2^/"
            pair!  | "1x2^M"
            pair!  | "^/1x2"
            pair!  | "1x2;c"
            pair!  | "1x2^@"
            """)
    void refusesALineBreak(String type, String text) {
        assertThat(answerTo("e: try [to " + type + " " + text + "] reduce [e/id e/arg1]"))
                .isEqualTo("[bad-make-arg #(" + type + ")]");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A string does")
    @CsvSource(delimiter = '|', textBlock = """
            make money! "1"                                            | $1
            to tuple! "1.2.3"                                          | 1.2.3
            make pair! "1x2"                                           | 1x2
            to tuple! " ^-1.2.3 ^-"                                    | 1.2.3
            to pair! " ^-1x2 ^-"                                       | 1x2
            """)
    void readsAString(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
