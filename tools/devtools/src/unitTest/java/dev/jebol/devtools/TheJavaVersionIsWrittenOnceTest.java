package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TheJavaVersionIsWrittenOnceTest {

    private static final int JAVA_OF_THE_BUILD = Runtime.version().feature();
    private static final Pattern A_JAVA_WITH_ITS_VERSION =
            Pattern.compile("(?i)(java|jdk|jre)[^0-9]{0,12}\\b" + JAVA_OF_THE_BUILD + "\\b");

    @Test
    @DisplayName("the version the tools need is the one the build compiles and tests them for")
    void isTheBuilds() {
        assertThat(JavaRequired.VERSION).isEqualTo(JAVA_OF_THE_BUILD);
    }

    @Test
    @DisplayName("none of the tools' Java names a Java version of its own")
    void noSourceHasItsOwn() throws IOException {
        List<Path> sources = listSources();
        assertThat(sources).anyMatch(each -> each.endsWith("BrewFormula.java"));

        List<String> copies = sources.stream().flatMap(TheJavaVersionIsWrittenOnceTest::findCopies).toList();

        assertThat(copies).isEmpty();
    }

    private static List<Path> listSources() throws IOException {
        try (Stream<Path> projects = Files.list(Path.of(""))) {
            return projects.flatMap(project -> Stream.of("src/main", "src/launcher").map(project::resolve))
                    .filter(Files::isDirectory)
                    .flatMap(TheJavaVersionIsWrittenOnceTest::listJava)
                    .toList();
        }
    }

    private static Stream<Path> listJava(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(each -> each.toString().endsWith(".java")).toList().stream();
        } catch (IOException unread) {
            throw new AssertionError(unread);
        }
    }

    private static Stream<String> findCopies(Path source) {
        try {
            return Files.readAllLines(source).stream().filter(line -> A_JAVA_WITH_ITS_VERSION.matcher(line).find())
                    .map(line -> source + ": " + line.strip());
        } catch (IOException unread) {
            throw new AssertionError(unread);
        }
    }
}
