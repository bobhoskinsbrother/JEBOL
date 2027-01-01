package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheAppFindsAJdkTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void loadTheCommands() {
        app = TheDevtoolsApp.copiedInto(scratch).load("tools.reb");
    }

    private void writeJavaHome(String name, String version, String program) throws IOException {
        Path home = Files.createDirectories(scratch.resolve(name));
        Files.writeString(home.resolve("release"), """
                IMPLEMENTOR="Someone"
                JAVA_VERSION="%s",
                OS_NAME="Any"
                """.formatted(version));
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin").resolve(program), "");
        Files.writeString(home.resolve("bin").resolve(program + ".exe"), "");
    }

    @Test
    @DisplayName("the oldest Java it takes is the one the build compiles and tests the tools for")
    void theOldestIsTheBuilds() {
        assertThat(app.answerTo("oldest-java")).isEqualTo(String.valueOf(Runtime.version().feature()));
    }

    @Test
    @DisplayName("a home says its version in its release file, whole or with parts after it")
    void aHomeSaysItsVersion() throws IOException {
        writeJavaHome("whole", "25", "jpackage");
        writeJavaHome("parts", "26.0.1", "jpackage");

        assertThat(app.answerTo("reduce [read-java-version %whole/ read-java-version %parts/]")).isEqualTo("[25 26]");
    }

    @Test
    @DisplayName("a home with no jpackage is no JDK that packages, and a folder with no release file is none at all")
    void aRuntimeAloneIsNoJdk() throws IOException {
        writeJavaHome("runtime", "25", "java");
        Files.createDirectories(scratch.resolve("empty"));

        assertThat(app.answerTo("reduce [read-java-version %runtime/ read-java-version %empty/]")).isEqualTo("[_ _]");
    }

    @Test
    @DisplayName("the first that is new enough is taken, and an older one is passed over")
    void theFirstNewEnoughIsTaken() throws IOException {
        writeJavaHome("old", "21.0.4", "jpackage");
        writeJavaHome("new", "25.0.1", "jpackage");
        writeJavaHome("newer", "26", "jpackage");

        assertThat(app.answerTo("""
                list-java-homes: does [[%old/ %new/ %newer/]]
                find-java
                """)).isEqualTo("%new/");
    }

    @Test
    @DisplayName("the one chosen before is looked at first, and is remembered between windows")
    void theOneChosenBeforeIsFirst() throws IOException {
        writeJavaHome("chosen", "25", "jpackage");
        app.answerTo("""
                settings/java: clean-path %chosen/
                keep-settings
                """);

        assertThat(app.answerTo("""
                do %tools.reb
                equal? find-java clean-path %chosen/
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the JDK this test runs on is found where the system keeps it")
    void aJdkIsFoundOnThisMachine() {
        assertThat(app.answerTo("block? list-java-homes")).isEqualTo("#(true)");
    }
}
