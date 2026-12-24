package org.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(300)
class RunAppRefusesWhatDoesNotGoTogetherTest {

    @TempDir
    Path scratch;

    @ParameterizedTest(name = "runApp {0}")
    @DisplayName("options that name two places to run the app, or a phone with no phone asked for, are refused before anything is made")
    @CsvSource({
            "--web --screen=window, --web and --screen each name one",
            "--android --web, --web and --android each name one",
            "--android --screen=web, --android and --screen each name one",
            "--ios --android, --android and --ios each name one",
            "--device 1A2B3C4D, --device names a phone for --android or a simulator for --ios",
            "--web --device 1A2B3C4D, --device names a phone for --android or a simulator for --ios",
            "--web --debug-port 4711, --debug-port is for an app that runs here or on an Android phone",
            "--ios --debug-port 4711, --debug-port is for an app that runs here or on an Android phone",
            "--android -Pjebol.release=true, so --android goes without jebol.release",
            "--ios -Pjebol.release=true, so --ios goes without jebol.release"})
    void refusesThem(String options, String why) {
        AnAppBuild app = AnAppBuild.of(ATestApp.smallestIn(scratch));

        String said = app.fail(Stream.concat(Stream.of("runApp"), Stream.of(options.split(" ")))
                .toArray(String[]::new)).getOutput();

        assertThat(said).contains(why);
        assertThat(app.directory().resolve("build/jebol")).doesNotExist();
        assertThat(app.directory().resolve("android")).doesNotExist();
    }
}
