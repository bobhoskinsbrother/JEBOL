package org.jebol.domain.value;

import org.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ADifferenceOfMoneyKeepsItsSizeFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("a difference with 27 digits that 87 bits hold is as R3 gives it")
    @CsvSource(delimiter = '|', textBlock = """
            $1e30 - 1                             | $100000000000000000000000000e4
            $12345678901234567890123456e127 - 1   | $123456789012345678901234560e126
            $15474250491067253436239052e127 - 1   | $154742504910672534362390520e126
            $2e25 - 1                             | $19999999999999999999999999
            $83798799562141231872337704 - 1       | $83798799562141231872337703
            """)
    void keepsTheTwentySeventhDigit(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("one that 87 bits do not hold is rounded to 26 digits")
    @CsvSource(delimiter = '|', textBlock = """
            $15474250491067253436239053e127 - 1   | $15474250491067253436239053e127
            $83798799562141231872337704e127 - 1   | $83798799562141231872337704e127
            -1 + $83798799562141231872337704e127  | $83798799562141231872337704e127
            1 - $83798799562141231872337704e127   | -$83798799562141231872337704e127
            $83798799562141231872337704e1 - 1     | $83798799562141231872337704e1
            $83798799562141231872337704e1 - 4     | $83798799562141231872337704e1
            $83798799562141231872337704e1 - 5     | $83798799562141231872337704e1
            $83798799562141231872337703e1 - 5     | $83798799562141231872337702e1
            $83798799562141231872337704e1 - 5.01  | $83798799562141231872337703e1
            $83798799562141231872337704e1 - 4.99  | $83798799562141231872337704e1
            $83798799562141231872337704e1 - 6     | $83798799562141231872337703e1
            $83798799562141231872337704 - $0.1    | $83798799562141231872337704
            $83798799562141231872337704 - $0.6    | $83798799562141231872337703
            $99999999999999999999999999e127 - 1   | $99999999999999999999999999e127
            $2e26 - 1                             | $20000000000000000000000000e1
            """)
    void roundsWhatDoesNotFit(String source, String expected) {
        assertThat(answerTo(source)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} survives its twelve bytes")
    @DisplayName("a rounded difference reads back from its binary form")
    @CsvSource({"$2e26 - 1", "$2e30 - 1", "$83798799562141231872337704e10 - 1"})
    void readsBackFromItsBytes(String source) {
        assertThat(answerTo("m: " + source + " m = to money! to binary! m")).isEqualTo("#(true)");
    }
}
