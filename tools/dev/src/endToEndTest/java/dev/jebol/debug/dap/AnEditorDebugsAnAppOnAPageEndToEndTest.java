package dev.jebol.debug.dap;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
@ExtendWith(TheSuitesPageBrowsers.class)
class AnEditorDebugsAnAppOnAPageEndToEndTest {

    private static final String JAVA =
            Path.of(System.getProperty("java.home")).resolve("bin").resolve("java").toString();
    private static final Pattern PAGE = Pattern.compile("http://127\\.0\\.0\\.1:\\d+/\\S+");

    @TempDir
    Path directory;

    private final PageBrowsers browsers;
    private Process started;

    AnEditorDebugsAnAppOnAPageEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @AfterEach
    void stop() throws InterruptedException {
        if (started != null) {
            started.destroyForcibly().waitFor();
        }
    }

    @Test
    @DisplayName("an app shown on a page tells the editor where the page is, and stops at a breakpoint once it is open")
    void stopsAnAppOnAPage() throws Exception {
        String script = Files.writeString(directory.resolve("main.reb"), """
                Rebol []
                name: {before}
                view/options make gob! [size: 320x200 color: 10.20.30] compose [title: (name)]
                """).toString();
        started = new ProcessBuilder(JAVA, "-jar", System.getProperty("jebol.devJar"), "--debug")
                .directory(directory.toFile()).start();
        AnEditor editor = new AnEditor(started.getInputStream(), started.getOutputStream());
        editor.initialize();
        editor.ask("launch", Message.empty().with("program", script).with("cwd", directory.toString())
                .with("switches", List.of("--screen=web")));
        editor.awaitEvent("initialized");
        assertThat(editor.setBreakpoints(script, 3)).isEqualTo("3");
        editor.ask("configurationDone");

        Matcher page = PAGE.matcher(editor.awaitPrinted("Screen: a page at "));
        assertThat(page.find()).isTrue();
        try (AnOperatorAtThePage operator =
                     new AnOperatorAtThePage(browsers, "chrome", page.group()).opensThePage()) {
            assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
            editor.evaluate("name: {changed while stopped}");
            editor.ask("continue");

            operator.waitUntilTheTitleIs("changed while stopped");
            editor.leave(true);
            assertThat(started.waitFor()).isZero();
        }
    }
}
