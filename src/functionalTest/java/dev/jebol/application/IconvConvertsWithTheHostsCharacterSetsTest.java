package dev.jebol.application;

import dev.jebol.domain.host.CharacterSetPort;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class IconvConvertsWithTheHostsCharacterSetsTest {

    private static final class AShoutingCharacterSet implements CharacterSetPort {

        private static final String NAME = "X-SHOUT";

        private final List<String> asked = new ArrayList<>();

        @Override
        public boolean has(String name) {
            asked.add(name.toUpperCase(Locale.ROOT));
            return name.equalsIgnoreCase(NAME);
        }

        @Override
        public String decode(byte[] octets, String name) {
            return new String(octets, StandardCharsets.US_ASCII).toUpperCase(Locale.ROOT);
        }

        @Override
        public byte[] encode(String text, String name) {
            return text.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        }
    }

    private final AShoutingCharacterSet characterSets = new AShoutingCharacterSet();

    private String answerTo(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withCharacterSets(characterSets),
                OutputPort.discard(),
                Bounds.standard());
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("ICONV decodes with a character set the host has")
    void decodesWithTheHostsCharacterSet() {
        assertThat(answerTo("""
                iconv #{616263} 'x-shout""")).isEqualTo(answerTo("""
                {ABC}"""));
        assertThat(characterSets.asked).contains("X-SHOUT");
    }

    @Test
    @DisplayName("ICONV/TO encodes with a character set the host has")
    void encodesWithTheHostsCharacterSet() {
        assertThat(answerTo("""
                iconv/to #{414243} 'x-shout 'x-shout""")).isEqualTo("#{616263}");
    }

    @Test
    @DisplayName("ICONV refuses a character set the host has not got, even one the JVM has")
    void refusesWhatTheHostLacks() {
        assertThat(answerTo("""
                either error? e: try [iconv #{41} 'latin1] [e/id] ['decoded]""")).isEqualTo("invalid-arg");
    }

    @Test
    @DisplayName("ICONV/TO into UTF-8 gives a string without asking the host to encode")
    void utf8TargetIsAString() {
        assertThat(answerTo("""
                iconv/to #{616263} 'x-shout 'utf8""")).isEqualTo(answerTo("""
                {ABC}"""));
    }
}
