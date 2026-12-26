package org.jebol.dev;

import org.jebol.adapter.web.AnOperatorAtThePage;
import org.jebol.adapter.web.PageBrowsers;
import org.jebol.adapter.web.TheSuitesPageBrowsers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.Keys;
import org.openqa.selenium.interactions.Actions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(180)
@ExtendWith(TheSuitesPageBrowsers.class)
class AReloadedAppKeepsItsPageEndToEndTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String PAGE_IS_AT = "Screen: a page at ";

    @TempDir
    Path directory;

    private final PageBrowsers browsers;
    private final List<String> said = new CopyOnWriteArrayList<>();
    private final CompletableFuture<String> pagesAddress = new CompletableFuture<>();
    private Path app;
    private Process session;

    AReloadedAppKeepsItsPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @AfterEach
    void stop() throws InterruptedException {
        session.destroyForcibly().waitFor();
    }

    private void save(String name, String contents) throws IOException {
        Path beside = Files.writeString(directory.resolve("being-saved"), contents);
        Files.move(beside, app.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void titleWindow(String title) throws IOException {
        save("part.reb", "Rebol []\nwindow-title: {" + title + "}\n");
    }

    private void startOnPage() throws IOException {
        session = new ProcessBuilder(JAVA, "-jar", System.getProperty("jebol.devJar"), "--screen=web", app.toString())
                .directory(directory.toFile()).redirectErrorStream(true).start();
        Thread.ofVirtual().start(() -> session.inputReader(StandardCharsets.UTF_8).lines().forEach(this::hear));
    }

    private void hear(String line) {
        said.add(line);
        if (line.startsWith(PAGE_IS_AT)) {
            pagesAddress.complete(line.substring(PAGE_IS_AT.length()).split(" ")[0]);
        }
    }

    @Test
    @DisplayName("with --screen=web the page stays open and shows the app that was started afresh")
    void showsTheNextRunOnTheSamePage() throws Exception {
        app = Files.createDirectories(directory.resolve("app"));
        titleWindow("before");
        save("main.reb", """
                Rebol []
                do %part.reb
                view/options make gob! [size: 320x200 color: 10.20.30] compose [title: (window-title)]
                """);
        startOnPage();

        try (AnOperatorAtThePage operator =
                     new AnOperatorAtThePage(browsers, "chrome", pagesAddress.get()).opensThePage()) {
            operator.waitUntilTheTitleIs("before");

            titleWindow("after");
            operator.waitUntilTheTitleIs("after");

            new Actions(operator.browser()).sendKeys(Keys.ESCAPE).perform();
            assertThat(session.waitFor()).isZero();
        } catch (AssertionError stuck) {
            throw new AssertionError(stuck.getMessage() + "; the session said: " + said, stuck);
        }
    }
}
