package org.jebol.domain.read;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Interpreter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class BytesAfterTheValueReadNeedNotBeTextFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = AnInterpreter.create();
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @ParameterizedTest(name = "transcode/next of {0} gives {1}")
    @DisplayName("a value is read whatever follows it, and the rest is given back as it stands")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            5B615DC3     | [[a] #{C3}]
            226122C3     | ["a" #{C3}]
            7B617DC3     | ["a" #{C3}]
            3C613EC3     | [<a> #{C3}]
            23226122C3   | [#"a" #{C3}]
            237B30307DC3 | [#{00} #{C3}]
            2861202961C3 | [(a) #{61C3}]
            6120C3       | [a #{20C3}]
            C3A920DA4B   | [é #{20DA4B}]
            """)
    void readsUpToTheValue(String octets, String expected) {
        assertThat(answerTo("transcode/next #{" + octets + "}")).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("bytes that are no text are refused where the value would need them")
    @CsvSource(delimiter = '|', textBlock = """
            transcode/next #{61C3}
            transcode/next #{C320}
            transcode/next #{5B6120C3}
            transcode/one #{61C3}
            transcode #{6120C3}
            transcode/error #{6120C3}
            """)
    void refusesWithinTheValue(String source) {
        assertThat(answerTo("failure: try [" + source + "] failure/id")).isEqualTo("invalid-chars");
    }

    @Test
    @DisplayName("/only reads the first value at every depth and leaves the rest unread")
    void onlyReadsTheFirstValue() {
        assertThat(answerTo("transcode/only #{61204142C3}")).isEqualTo("[a #{204142C3}]");
        assertThat(answerTo("transcode/only #{5B612062C3}")).isEqualTo("[[a] #{2062C3}]");
    }

    @Test
    @DisplayName("/part of a binary counts its bytes")
    void partCountsBytes() {
        assertThat(answerTo("transcode/part #{C3A92061} 3")).isEqualTo("[é]");
        assertThat(answerTo("transcode/part #{C3A92061} 4")).isEqualTo("[é a]");
        assertThat(answerTo("transcode/part/next #{6120C3} 2")).isEqualTo("[a #{20C3}]");
    }

    @Nested
    @DisplayName("a script saved compressed")
    class SavedCompressed {

        @Test
        @DisplayName("as binary is loaded back")
        void loadsBinary() {
            assertThat(answerTo("""
                    load save/header/compress none [a b "c"] [title: "x"] true""")).isEqualTo("""
                    [a b "c"]""");
        }

        @Test
        @DisplayName("as binary with a checksum is loaded back, and refused when a byte of its body has changed")
        void checksBody() {
            assertThat(answerTo("""
                    saved: save/header/compress none [a b "c"] [title: "x" checksum: true] true
                    whole: load saved
                    saved/(length? saved): saved/(length? saved) xor 1
                    failure: try [load saved]
                    reduce [whole failure/id]""")).isEqualTo("""
                    [[a b "c"] invalid-arg]""");
        }

        @Test
        @DisplayName("as a script is loaded back")
        void loadsScript() {
            assertThat(answerTo("""
                    load save/header/compress none [a b "c"] [title: "x"] 'script""")).isEqualTo("""
                    [a b "c"]""");
        }
    }
}
