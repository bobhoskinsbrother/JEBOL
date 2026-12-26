package dev.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnArgumentOnWindowsStaysOneArgumentTest {

    private static String writtenFor(String program, String argument) {
        return ShellCommands.asShellCommand(List.of(program, withQuotes(argument)), false, true).get(1);
    }

    private static String withQuotes(String written) {
        return written.replace('\'', '"');
    }

    @Nested
    @DisplayName("given to a program")
    class ToProgram {

        @Test
        @DisplayName("its own quotes are escaped, so it cannot become two")
        void escapesQuotesInside() {
            assertThat(writtenFor("prog", "a' '--all")).isEqualTo(withQuotes("'a\\' \\'--all'"));
            assertThat(writtenFor("prog", "'a' 'b'")).isEqualTo(withQuotes("'\\'a\\' \\'b\\''"));
        }

        @Test
        @DisplayName("backslashes before a quote and at the end are doubled, so they stay backslashes")
        void doublesBackslashes() {
            assertThat(writtenFor("prog", "a\\'b c\\")).isEqualTo(withQuotes("'a\\\\\\'b c\\\\'"));
        }

        @Test
        @DisplayName("one the script quoted itself, as R3 needs, means what is between the quotes")
        void takesOffQuotes() {
            assertThat(writtenFor("prog", "'a b'")).isEqualTo(withQuotes("'a b'"));
            assertThat(writtenFor("prog", "'a\\'")).isEqualTo(withQuotes("'a\\''"));
        }

        @Test
        @DisplayName("an empty one is a pair of quotes, and one with nothing special in it is as it was")
        void writesPlainOnesAsTheyAre() {
            assertThat(writtenFor("prog", "")).isEqualTo(withQuotes("''"));
            assertThat(writtenFor("prog", "C:\\dir\\")).isEqualTo("C:\\dir\\");
            assertThat(writtenFor("prog", "%PATH%")).isEqualTo("%PATH%");
        }
    }

    @Nested
    @DisplayName("given to a batch file, which cmd.exe reads again")
    class ToBatchFile {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"run.bat", "RUN.CMD", "C:\\tools\\run.bat", "run.bat. ", "run.cmd..."})
        @DisplayName("what cmd.exe acts on is always inside quotes")
        void quotesWhatCmdActsOn(String program) {
            assertThat(writtenFor(program, "a&calc")).isEqualTo(withQuotes("'a&calc'"));
            assertThat(writtenFor(program, "a|b")).isEqualTo(withQuotes("'a|b'"));
        }

        @Test
        @DisplayName("a quote is doubled, which keeps cmd.exe inside the quotes")
        void doublesQuotes() {
            assertThat(writtenFor("run.bat", "'&calc")).isEqualTo(withQuotes("'''&calc'"));
        }

        @Test
        @DisplayName("a percent sign is written so that no variable is put in its place")
        void keepsPercentSigns() {
            assertThat(writtenFor("run.bat", "%PATH%")).isEqualTo(withQuotes("'%%cd:~,%PATH%%cd:~,%'"));
        }

        @Test
        @DisplayName("a new line, which would start another command, is refused")
        void refusesNewLines() {
            assertThat(ShellCommands.findRefusal(List.of("run.bat", "a\nb"), false, true)).isPresent();
            assertThat(ShellCommands.findRefusal(List.of("run.bat", "a\rb"), false, true)).isPresent();
            assertThat(ShellCommands.findRefusal(List.of("run.bat", "a b"), false, true)).isEmpty();
            assertThat(ShellCommands.findRefusal(List.of("run.exe", "a\nb"), false, true)).isEmpty();
            assertThat(ShellCommands.findRefusal(List.of("run.bat", "a\nb"), false, false)).isEmpty();
        }
    }
}
