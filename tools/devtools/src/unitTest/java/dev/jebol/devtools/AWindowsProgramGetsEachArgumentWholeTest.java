package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AWindowsProgramGetsEachArgumentWholeTest {

    @ParameterizedTest(name = "{0} is written {1}")
    @DisplayName("an argument with a quote in it is escaped as a Windows program reads it, and any other is left to Java")
    @CsvSource(quoteCharacter = '|', value = {
            "plain, plain",
            "two words, two words",
            "C:\\a folder\\, C:\\a folder\\",
            "|\"|, |\"\\\"\"|",
            "|\"two words\"|, |\"\\\"two words\\\"\"|",
            "|a\\\"b|, |\"a\\\\\\\"b\"|",
            "|a\\\\\"b|, |\"a\\\\\\\\\\\"b\"|",
            "|\"a\"b\\|, |\"\\\"a\\\"b\\\\\"|",
    })
    void isWritten(String meant, String written) {
        assertThat(new WindowsArgument(meant).write()).isEqualTo(written);
    }
}
