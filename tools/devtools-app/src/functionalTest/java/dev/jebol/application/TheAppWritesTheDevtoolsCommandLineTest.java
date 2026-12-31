package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheAppWritesTheDevtoolsCommandLineTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void loadTheCommands() {
        app = TheDevtoolsApp.copiedInto(scratch).load("tools.reb");
        app.answerTo("""
                typed: func [words] [write-command-line words]
                """);
    }

    @Test
    @DisplayName("a new app is asked for with its folder, title, id and platforms")
    void aNewAppIsAskedFor() {
        assertThat(app.answerTo("""
                equal? make-new-words make map! [
                    folder %my-app title "My App" id "com.example.myapp" platforms ["--linux" "--web"]
                ] ["new" "my-app" "--title" "My App" "--id" "com.example.myapp" "--linux" "--web"]
                """)).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("what the user leaves empty is left out, so the dev tools choose it")
    void whatIsLeftEmptyIsLeftOut() {
        assertThat(app.answerTo("""
                equal? make-new-words make map! [folder %my-app title "  " id "" platforms []] ["new" "my-app"]
                """)).isEqualTo("#(true)");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"page, --screen=web", "browser, --web", "android, --android", "ios, --ios"})
    @DisplayName("each place to run is the option the dev tools have for it")
    void eachPlaceIsAnOption(String place, String option) {
        assertThat(app.answerTo("""
                make-run-words make map! [folder %%my-app place %s device "" port "" debugged #(false)]
                """.formatted(place))).isEqualTo("""
                ["run" "%s" "my-app"]""".formatted(option));
    }

    @Test
    @DisplayName("a run in a window selects the window explicitly, and debugging asks for any free port")
    void selectsTheWindowWhenDebugging() {
        assertThat(app.answerTo("""
                make-run-words make map! [folder %my-app place window device "" port "" debugged #(true)]
                """)).isEqualTo("""
                ["run" "--screen=window" "--debug-port" "0" "my-app"]""");
    }

    @Test
    @DisplayName("a device and a port are passed on")
    void aDeviceAndAPortArePassedOn() {
        assertThat(app.answerTo("""
                make-run-words make map! [folder %my-app place android device "Pixel 7" port "4400" debugged #(false)]
                """)).isEqualTo("""
                ["run" "--android" "--device" "Pixel 7" "--port" "4400" "my-app"]""");
    }

    @Test
    @DisplayName("the port of a run on a page is the page's own, so one SSH tunnel serves every run")
    void thePortOfAPageIsItsOwn() {
        assertThat(app.answerTo("""
                make-run-words make map! [folder %my-app place page device "" port "8461" debugged #(false)]
                """)).isEqualTo("""
                ["run" "--screen=web" "--page-port" "8461" "my-app"]""");
    }

    @Test
    @DisplayName("a package is asked for with its platforms, as a service and as a release")
    void aPackageIsAskedFor() {
        assertThat(app.answerTo("""
                make-package-words make map! [
                    folder %my-app platforms ["--linux" "--android"] service #(true) release #(true)
                ]
                """)).isEqualTo("""
                ["package" "--linux" "--android" "--service" "--release" "my-app"]""");
    }

    @Test
    @DisplayName("the line shown is what would be typed, with quotes round a word that has a space")
    void theLineShownIsWhatWouldBeTyped() {
        assertThat(app.answerTo("""
                equal? write-command-line ["run" "/home/me/my app"]
                    {java -jar jebol-devtools.jar run "/home/me/my app"}
                """)).isEqualTo("#(true)");
    }
}
