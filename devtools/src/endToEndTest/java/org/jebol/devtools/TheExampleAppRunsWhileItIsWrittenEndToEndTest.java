package org.jebol.devtools;

import org.jebol.adapter.web.AnOperatorAtThePage;
import org.jebol.adapter.web.PageBrowsers;
import org.jebol.adapter.web.TheSuitesPageBrowsers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
@Timeout(600)
class TheExampleAppRunsWhileItIsWrittenEndToEndTest {

    private static final String THE_END_OF_THE_BUILD = "(the build ended)";
    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Path GRADLES_CLIENT = Path.of("gradle", "wrapper", "gradle-wrapper.jar").toAbsolutePath();

    private final PageBrowsers browsers;
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private Path app;
    private Process build;

    @TempDir
    Path scratch;

    TheExampleAppRunsWhileItIsWrittenEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void copyApp() {
        app = TheExampleApp.copiedInto(scratch).directory();
    }

    @AfterEach
    void stop() {
        build.descendants().forEach(ProcessHandle::destroyForcibly);
        build.destroyForcibly();
    }

    private void save(String name, String contents) throws IOException {
        Path beside = Files.writeString(scratch.resolve("being-saved"), contents);
        Files.move(beside, app.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void runApp(String... options) throws IOException {
        List<String> command = new ArrayList<>(List.of(JAVA, "-jar", GRADLES_CLIENT.toString(),
                "-p", app.toString(), "--no-daemon", "--console=plain", "runApp"));
        command.addAll(List.of(options));
        build = new ProcessBuilder(command).redirectErrorStream(true).start();
        Thread.ofPlatform().daemon().start(() -> {
            build.inputReader(StandardCharsets.UTF_8).lines().forEach(said::add);
            said.add(THE_END_OF_THE_BUILD);
        });
    }

    private String waitForLine(Predicate<String> wanted) throws InterruptedException {
        List<String> before = new ArrayList<>();
        String line = said.take();
        while (!wanted.test(line)) {
            before.add(line);
            assertThat(before).doesNotContain(THE_END_OF_THE_BUILD);
            line = said.take();
        }
        return line;
    }

    private void stopTheBuildAndSeeThatNothingIsLeft() {
        List<ProcessHandle> started = Stream.concat(Stream.of(build.toHandle()), build.descendants()).toList();
        build.destroy();
        started.forEach(each -> each.onExit().join());
    }

    @Test
    @DisplayName("runApp --web runs the app on the page it is packaged with, an edit shows there, and it ends with the build")
    void runsOnItsPage() throws Exception {
        runApp("--web");

        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome",
                waitForLine(line -> line.startsWith("http://127.0.0.1:"))).opensThePage()) {
            operator.waitUntilOutputContains("open");
            assertThat(operator.browser().getTitle()).isEqualTo(TheExampleApp.TITLE);

            save("main.reb", """
                    REBOL [title: "Notes"]
                    print "edited"
                    """);
            operator.waitUntilOutputContains("edited");
        }

        stopTheBuildAndSeeThatNothingIsLeft();
    }

    @Test
    @DisplayName("runApp runs the app here with the product and extensions app.reb names, and what it writes stays out of its folder")
    void runsHere() throws Exception {
        save("app.reb", Files.readString(app.resolve("app.reb")) + "product: core\nrequires: [brotli]\n");
        save("words.txt", "one");
        save("main.reb", """
                REBOL [title: "Notes"]
                print ["product" system/product]
                print ["brotli" either error? try [import 'brotli] ["absent"] ["present"]]
                write %kept.txt "kept"
                print ["words" read/string %words.txt]
                """);

        runApp();

        waitForLine("product Core"::equals);
        waitForLine("brotli present"::equals);
        waitForLine("words one"::equals);
        save("words.txt", "two");
        waitForLine("words two"::equals);
        assertThat(app.resolve("kept.txt")).doesNotExist();
        assertThat(app.resolve("build/jebol/run/files/kept.txt")).hasContent("kept");

        stopTheBuildAndSeeThatNothingIsLeft();
    }
}
