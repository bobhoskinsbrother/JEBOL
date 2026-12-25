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
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
@Timeout(180)
class ANewAppRunsAsItIsWrittenEndToEndTest {

    private static final String COUNT_BLUE_PIXELS = """
            const canvas = document.getElementById('screen');
            if (!canvas || !canvas.width || !canvas.height) return 0;
            const shown = canvas.getContext('2d').getImageData(0, 0, canvas.width, canvas.height).data;
            let blue = 0;
            for (let at = 0; at < shown.length; at += 4) {
                if (shown[at + 2] - shown[at] > 60) blue++;
            }
            return blue;
            """;
    private static final int LEAST_OF_A_BUTTON = 500;

    private final PageBrowsers browsers;
    private AnAppBeingWritten app;

    @TempDir
    Path scratch;

    ANewAppRunsAsItIsWrittenEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void findNewApp() {
        app = AnAppBeingWritten.in(scratch, Path.of(System.getProperty("jebol.newApp")));
    }

    @AfterEach
    void stop() {
        app.close();
    }

    @Test
    @DisplayName("the app newApp wrote for the web and Android has those projects alone, and shows its window with runApp --web")
    void showsItsWindow() throws Exception {
        assertThat(app.directory().resolve("web")).isDirectory();
        assertThat(app.directory().resolve("android")).isDirectory();
        assertThat(app.directory().resolve("ios")).doesNotExist();
        assertThat(Files.readAllLines(app.directory().resolve("gradle.properties")))
                .containsExactly("jebol.skip=ios,linux,macos,windows");

        app.run("--web");

        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome",
                app.waitForLine(line -> line.startsWith("http://127.0.0.1:"))).opensThePage()) {
            operator.waitUntilOutputContains("The app has started");
            new WebDriverWait(operator.browser(), Duration.ofSeconds(60)).until(browser ->
                    ((Number) ((JavascriptExecutor) browser).executeScript(COUNT_BLUE_PIXELS)).intValue()
                            >= LEAST_OF_A_BUTTON);
            assertThat(operator.browser().getTitle()).isEqualTo("My Notes");
            assertThat(operator.readErrorOutput()).isEmpty();
        }

        app.stopAndSeeThatNothingIsLeft();
    }
}
