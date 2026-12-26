package dev.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RelativePathsTest {

    @ParameterizedTest(name = "from {0} to {1}")
    @DisplayName("gives the path the JDK's relativize gives, without asking the JDK")
    @CsvSource({
            "/a/b, /a/b",
            "/a/b, /a/b/c",
            "/a/b, /a/b/c/d",
            "/a/b/c, /a/b",
            "/a/b/c, /a/x",
            "/a/b/c, /a/x/y",
            "/a/b, /x/y",
            "/, /a",
            "/, /a/b",
            "/a, /",
            "/, /",
            "/ab, /a",
            "/a, /ab",
            "a/b, a/c",
            "a, a/b"
    })
    void matchesTheJdk(String from, String to) {
        Path start = Path.of(from);
        Path end = Path.of(to);
        assertThat(RelativePaths.between(start, end)).isEqualTo(start.relativize(end));
    }

    @ParameterizedTest(name = "from {0} to {1}")
    @DisplayName("refuses a pair where only one path is absolute, as the JDK does")
    @CsvSource({
            "/a, b",
            "a, /b"
    })
    void refusesAbsoluteAgainstRelative(String from, String to) {
        Path start = Path.of(from);
        Path end = Path.of(to);
        assertThatThrownBy(() -> start.relativize(end)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RelativePaths.between(start, end)).isInstanceOf(IllegalArgumentException.class);
    }
}
