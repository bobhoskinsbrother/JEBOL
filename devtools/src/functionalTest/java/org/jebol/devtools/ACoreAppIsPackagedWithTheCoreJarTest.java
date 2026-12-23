package org.jebol.devtools;

import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(600)
@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "jpackage builds a .deb only on Linux")
class ACoreAppIsPackagedWithTheCoreJarTest {

    private static final String SAYS_WHAT_IT_HAS = """
            REBOL [title: "Notes"]
            print ["product" system/product]
            print ["brotli module" either error? try [import 'brotli] ["absent"]["present"]]
            print ["csv module" either error? try [import 'csv] ["absent"]["present"]]
            quit
            """;

    @TempDir
    static Path directory;

    private static String answered;

    @BeforeAll
    static void packageAndRunTheService() throws Exception {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory)
                .withAppReb(ATestApp.SMALLEST_APP_REB + "product: core\nrequires: [brotli]\n")
                .withFile("main.reb", SAYS_WHAT_IT_HAS));
        build.run("packageService");
        Path unpacked = directory.resolve("unpacked");
        run("dpkg-deb", "-x", findDeb().toString(), unpacked.toString());
        answered = run(findLauncher(unpacked).toString());
    }

    private static Path findDeb() throws IOException {
        try (Stream<Path> found = Files.list(directory.resolve("build/jebol/linux-service/package"))) {
            return found.filter(path -> path.toString().endsWith(".deb")).findFirst().orElseThrow();
        }
    }

    private static Path findLauncher(Path unpacked) throws IOException {
        try (Stream<Path> found = Files.walk(unpacked.resolve("opt"))) {
            return found.filter(path -> path.getParent().endsWith("bin") && !path.toString().contains("/runtime/"))
                    .findFirst().orElseThrow();
        }
    }

    private static String run(String... command) throws IOException, InterruptedException {
        Process running = new ProcessBuilder(command).redirectErrorStream(true).start();
        running.getOutputStream().close();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", command) + "\n" + output).isZero();
        return output;
    }

    @Test
    @DisplayName("the packaged service runs on R3's Core product")
    void runsOnCore() {
        assertThat(answered).contains("product Core");
    }

    @Test
    @DisplayName("it has nothing the full one adds")
    void hasNothingOfTheFullOne() {
        assertThat(answered).contains("csv module absent");
    }

    @Test
    @DisplayName("and an extension it requires is there beside it")
    void hasTheExtensionItRequires() {
        assertThat(answered).contains("brotli module present");
    }
}
