package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @ParameterizedTest
    @ValueSource(strings = {"runtime", "runtime/Contents/Home"})
    @DisplayName("the Java an installed app carries is taken before those the computer has")
    void theOneTheAppCarriesIsBeforeTheComputers(String carried) throws IOException {
        Files.createDirectories(scratch.resolve("installed/app/jebol-app"));
        writeJavaHome("installed/" + carried, "25.0.5", "jpackage");

        assertThat(app.answerTo("""
                home: clean-path %%installed/%s/
                change-dir %%installed/app/jebol-app/
                equal? find-java home
                """.formatted(carried))).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("the one chosen before is taken before the one an installed app carries")
    void theOneChosenIsBeforeTheOneCarried() throws IOException {
        Files.createDirectories(scratch.resolve("installed/app/jebol-app"));
        writeJavaHome("installed/runtime", "25", "jpackage");
        writeJavaHome("chosen", "25", "jpackage");

        assertThat(app.answerTo("""
                settings/java: clean-path %chosen/
                change-dir %installed/app/jebol-app/
                equal? find-java settings/java
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a Java carried by an app that only shows windows is passed over")
    void aCarriedRuntimeAloneIsPassedOver() throws IOException {
        Files.createDirectories(scratch.resolve("installed/app/jebol-app"));
        writeJavaHome("installed/runtime", "25", "java");

        assertThat(app.answerTo("""
                carried: clean-path %installed/runtime/
                change-dir %installed/app/jebol-app/
                equal? find-java carried
                """)).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("a Java beside an app that is not installed is never taken, as anybody may have put it there")
    void aJavaBesideAnUnpackedAppIsNotTaken() throws IOException {
        Files.createDirectories(scratch.resolve("shared/unpacked/app"));
        writeJavaHome("shared/runtime", "25", "jpackage");

        assertThat(app.answerTo("""
                beside: clean-path %shared/runtime/
                change-dir %shared/unpacked/app/
                equal? find-java beside
                """)).isEqualTo("#(false)");
    }

    @Test
    @DisplayName("the JDK this test runs on is found where the system keeps it")
    void aJdkIsFoundOnThisMachine() {
        assertThat(app.answerTo("block? list-java-homes")).isEqualTo("#(true)");
    }
}
