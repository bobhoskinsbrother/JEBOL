package dev.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArgumentsAreReadFromWindowsWholeLineTest {

    private static String[] read(String line, String... decodedByJava) {
        return WindowsCommandLine.recover(decodedByJava, line);
    }

    @Test
    @DisplayName("a character the code page lost comes back from the whole line")
    void recoversLostCharacter() {
        assertThat(read("""
                java.exe -jar jebol.jar a.r3 "á 🙂" tail""", "a.r3", "? ??", "tail"))
                .containsExactly("a.r3", "á 🙂", "tail");
    }

    @Test
    @DisplayName("a doubled quote inside quotes is one quote and ends no argument, as Java reads it")
    void readsDoubledQuote() {
        assertThat(read("""
                java.exe -jar jebol.jar a.r3 "b"" ""c" á""", "a.r3", """
                b" "c""", "?")).containsExactly("a.r3", """
                b" "c""", "á");
    }

    @Test
    @DisplayName("names Java made out of a wildcard are kept, and no word before them is taken for the script")
    void keepsExpandedWildcard() {
        assertThat(read("java.exe -jar jebol.jar a.r3 *.txt", "a.r3", "one.txt", "two.txt"))
                .containsExactly("a.r3", "one.txt", "two.txt");
    }

    @Test
    @DisplayName("a line with fewer words than Java found is not used")
    void keepsWhatJavaFound() {
        assertThat(read("java.exe", "a.r3", "b")).containsExactly("a.r3", "b");
    }
}
