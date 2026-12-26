package dev.jebol.debug.dap;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PrintedTextArrivesWholeTest {

    private final List<String> shown = new ArrayList<>();
    private final PrintStream out = PrintedText.showTo(shown::add);

    @Test
    @DisplayName("a character whose bytes come one at a time is shown once it is whole")
    void waitsForAWholeCharacter() {
        byte[] octets = "é😀!".getBytes(StandardCharsets.UTF_8);

        for (byte octet : octets) {
            out.write(octet);
        }

        assertThat(shown).containsExactly("é", "😀", "!");
    }

    @Test
    @DisplayName("text printed at once is shown at once, whatever its length")
    void showsTextAsPrinted() {
        String manyLines = "zeile ü\n".repeat(5000);

        out.print(manyLines);

        assertThat(String.join("", shown)).isEqualTo(manyLines);
    }

    @Test
    @DisplayName("bytes that are no text are shown as the character that stands for them, and what follows is not lost")
    void standsInForWhatIsNoText() {
        out.write(new byte[]{(byte) 0xFF, 'a', (byte) 0xC3, 'b'}, 0, 4);

        assertThat(String.join("", shown)).isEqualTo("\uFFFDa\uFFFDb");
    }

    @Test
    @DisplayName("nothing printed shows nothing")
    void showsNothing() {
        out.print("");

        assertThat(shown).isEmpty();
    }
}
