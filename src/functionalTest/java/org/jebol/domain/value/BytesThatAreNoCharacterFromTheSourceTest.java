package org.jebol.domain.value;

import org.jebol.application.AnInterpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class BytesThatAreNoCharacterFromTheSourceTest {

    private static String answerTo(String source) {
        return Molder.mold(AnInterpreter.create().run(source).value());
    }

    @ParameterizedTest(name = "to char! {0} is {1}")
    @DisplayName("the first character of the bytes, a pair of surrogates being one")
    @CsvSource({
            "#{C280}, 128",
            "#{E0A080}, 2048",
            "#{EFBFBF}, 65535",
            "#{F0908080}, 65536",
            "#{F48FBFBF}, 1114111",
            "#{EDA0BDEDB880}, 128512",
            "#{80}, 128",
            "#{C3A461}, 228"})
    void readsTheFirstCharacter(String bytes, String codepoint) {
        assertThat(answerTo("to integer! to char! " + bytes)).isEqualTo(codepoint);
    }

    @ParameterizedTest(name = "to char! {0} is refused")
    @DisplayName("half a pair, a sequence longer than it need be, one cut short and one past the last character are refused")
    @ValueSource(strings = {
            "#{EDA0BD}", "#{EDB880}", "#{EDA0BD61}", "#{EDA0B4EDA0B4}",
            "#{C080}", "#{C1BF}", "#{E08080}", "#{F08080AF}",
            "#{C3}", "#{E282}", "#{}",
            "#{F4908080}", "#{F8888080}", "#{FF}"})
    void refusesWhatIsNoCharacter(String bytes) {
        assertThat(answerTo("e: try [to char! " + bytes + "] reduce [e/id e/arg1 e/arg2]"))
                .isEqualTo("[bad-make-arg #(char!) " + bytes + "]");
    }
}
