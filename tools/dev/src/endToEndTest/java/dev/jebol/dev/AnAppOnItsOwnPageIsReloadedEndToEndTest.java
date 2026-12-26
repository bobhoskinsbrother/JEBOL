package dev.jebol.dev;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(180)
@ExtendWith(TheSuitesPageBrowsers.class)
class AnAppOnItsOwnPageIsReloadedEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Path WEB_BUILD = Path.of(System.getProperty("jebol.webBuild", "build/generated/teavm/wasm-gc"));

    @TempDir
    Path directory;

    private final PageBrowsers browsers;
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private final CompletableFuture<String> address = new CompletableFuture<>();
    private Process session;

    AnAppOnItsOwnPageIsReloadedEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void makeSite() throws IOException {
        Path site = Files.createDirectories(directory.resolve("site"));
        try (Stream<Path> built = Files.list(WEB_BUILD)) {
            for (Path file : built.filter(Files::isRegularFile).toList()) {
                Files.copy(file, site.resolve(file.getFileName()));
            }
        }
        Files.copy(Path.of(System.getProperty("jebol.webPage")), site.resolve("index.html"));
        Files.writeString(site.resolve("app.json"), """
                {"files":["main.reb"],"look":"material","requires":[],"entry":"main.reb"}""");
    }

    @AfterEach
    void stop() throws InterruptedException {
        session.destroyForcibly().waitFor();
    }

    private void save(String name, String contents) throws IOException {
        Path file = directory.resolve("app").resolve(name);
        Files.createDirectories(file.getParent());
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private String startServing() throws Exception {
        session = new ProcessBuilder(JAVA, "-jar", System.getProperty("jebol.devJar"),
                "--site", directory.resolve("site").toString(), directory.resolve("app").toString())
                .directory(directory.toFile()).redirectErrorStream(true).start();
        Thread.ofVirtual().start(() -> session.inputReader(StandardCharsets.UTF_8).lines().forEach(this::hear));
        return address.get();
    }

    private void hear(String line) {
        said.add(line);
        if (line.startsWith("http://")) {
            address.complete(line);
        }
    }

    private void waitToHear(String line) throws InterruptedException {
        while (!said.take().equals(line)) {
            assertThat(session.isAlive()).isTrue();
        }
    }

    @Test
    @DisplayName("an edit to a file of an app that runs in the browser shows on its page")
    void showsAnEdit() throws Exception {
        save("part.reb", "Rebol []\nword: {before}\n");
        save("words.txt", "one");
        save("main.reb", """
                Rebol []
                do %part.reb
                print [word read/string %words.txt]
                """);

        try (AnOperatorAtThePage operator =
                     new AnOperatorAtThePage(browsers, "chrome", startServing()).opensThePage()) {
            operator.waitUntilOutputContains("before one");

            save("part.reb", "Rebol []\nword: {after}\n");
            waitToHear("changed: part.reb");
            operator.waitUntilOutputContains("after one");

            save("words.txt", "two");
            operator.waitUntilOutputContains("after two");
        }
    }

    @Test
    @DisplayName("a script that does not load is shown on the page's console, and the app runs on until it is mended")
    void showsWhatDoesNotLoad() throws Exception {
        save("main.reb", "Rebol []\nprint {the first}\n");

        try (AnOperatorAtThePage operator =
                     new AnOperatorAtThePage(browsers, "chrome", startServing()).opensThePage()) {
            operator.waitUntilOutputContains("the first");

            save("main.reb", "Rebol []\nprint {never closed\n");
            waitToHear("main.reb does not load, so nothing was started again:");
            operator.waitUntilErrorOutputHas("main.reb does not load");
            assertThat(operator.readOutput()).contains("the first");

            save("main.reb", "Rebol []\nprint {mended}\n");
            operator.waitUntilOutputContains("mended");
            assertThat(operator.readErrorOutput()).isEmpty();
        }
    }

    @Test
    @DisplayName("a page with unsaved work is started again without being asked, and has what it had saved")
    void doesNotAsk() throws Exception {
        save("main.reb", """
                Rebol []
                print either exists? %kept.txt [read/string %kept.txt] ["nothing kept"]
                write %kept.txt "kept by the first"
                view/no-wait make gob! [size: 200x100]
                unsaved-work true
                print "ready"
                do-events
                """);

        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", startServing())
                .whoseLeavingIsWatched().opensThePage()) {
            operator.waitUntilOutputContains("ready");
            assertThat(operator.readOutput()).contains("nothing kept");
            operator.clicksTheScreen();

            save("main.reb", "Rebol []\nprint read/string %kept.txt\n");

            operator.waitUntilOutputContains("kept by the first");
            assertThat(operator.isAskedBeforeLeaving()).isFalse();
        }
    }

    @Test
    @DisplayName("a page left open while the command is started again on the same port shows the app as it is then")
    void outlivesTheCommand() throws Exception {
        save("main.reb", "Rebol []\nprint {the first}\n");
        String served = startServing();

        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome", served).opensThePage()) {
            operator.waitUntilOutputContains("the first");
            session.destroy();
            session.waitFor();
            save("main.reb", "Rebol []\nprint {the second}\n");

            session = new ProcessBuilder(JAVA, "-jar", System.getProperty("jebol.devJar"),
                    "--port", Integer.toString(URI.create(served).getPort()),
                    "--site", directory.resolve("site").toString(), directory.resolve("app").toString())
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();

            operator.waitUntilOutputContains("the second");
        }
    }

    @Test
    @DisplayName("a change to app.reb says that the site is to be made again, and leaves the page alone")
    void saysWhenTheSiteIsStale() throws Exception {
        save("main.reb", "Rebol []\nprint {the first}\n");
        save("app.reb", "title: {Notes}\n");

        try (AnOperatorAtThePage operator =
                     new AnOperatorAtThePage(browsers, "chrome", startServing()).opensThePage()) {
            operator.waitUntilOutputContains("the first");

            save("app.reb", "title: {Jottings}\n");
            waitToHear("app.reb has changed: make the site again for the page to have what it declares.");
            save("main.reb", "Rebol []\nprint {the second}\n");

            operator.waitUntilOutputContains("the second");
            assertThat(List.copyOf(said)).doesNotContain("changed: app.reb");
        }
    }
}
