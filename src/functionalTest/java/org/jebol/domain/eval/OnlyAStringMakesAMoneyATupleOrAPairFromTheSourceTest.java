package org.jebol.domain.eval;

import org.jebol.application.AnInterpreter;
import org.jebol.domain.value.Molder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OnlyAStringMakesAMoneyATupleOrAPairFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.moldAll(AnInterpreter.create().run(source).value());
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

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("A string does")
    @CsvSource(delimiter = '|', textBlock = """
            make money! "1"                                            | $1
            to tuple! "1.2.3"                                          | 1.2.3
            make pair! "1x2"                                           | 1x2
            """)
    void readsAString(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }
}
