package dev.jebol.devtools;

import dev.jebol.adapter.web.AnOperatorAtThePage;
import dev.jebol.adapter.web.PageBrowsers;
import dev.jebol.adapter.web.TheSuitesPageBrowsers;
import dev.jebol.debug.dap.AnEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(TheSuitesPageBrowsers.class)
@Timeout(180)
class TheExampleAppRunsWhileItIsWrittenEndToEndTest {

    private final PageBrowsers browsers;
    private AnAppBeingWritten app;

    @TempDir
    Path scratch;

    TheExampleAppRunsWhileItIsWrittenEndToEndTest(PageBrowsers browsers) {
        this.browsers = browsers;
    }

    @BeforeEach
    void copyApp() {
        app = AnAppBeingWritten.fromTheExampleIn(scratch);
    }

    @AfterEach
    void stop() {
        app.close();
    }

    @Test
    @DisplayName("runApp --web runs the app on the page it is packaged with, an edit shows there, and it ends with the build")
    void runsOnItsPage() throws Exception {
        app.run("--web");

        try (AnOperatorAtThePage operator = new AnOperatorAtThePage(browsers, "chrome",
                app.waitForLine(line -> line.startsWith("http://127.0.0.1:"))).opensThePage()) {
            operator.waitUntilOutputContains("open");
            assertThat(operator.browser().getTitle()).isEqualTo(TheExampleApp.TITLE);

            app.save("main.reb", """
                    REBOL [title: "Notes"]
                    print "edited"
                    """);
            operator.waitUntilOutputContains("edited");
        }

        app.stopAndSeeThatNothingIsLeft();
    }

    @Test
    @DisplayName("runApp --web --debug-port lets an editor here stop the app on its page, in its other files too, and keeps the breakpoint over a save")
    void isDebuggedOnItsPage() throws Exception {
        String part = app.directory().resolve("part.reb").toString();
        app.save("part.reb", "REBOL []\ndouble: func [n] [\n    n * 2\n]\n");
        app.save("main.reb", "REBOL []\ndo %part.reb\nprint [{doubled} double 4]\n");
        app.run("--web", "--debug-port", "0");
        String address = app.waitForLine(line -> line.startsWith("http://127.0.0.1:"));
        String debugging = app.waitForLine(line -> line.startsWith("Debugging at 127.0.0.1:"));
        int port = Integer.parseInt(debugging.substring(debugging.lastIndexOf(':') + 1, debugging.length() - 1));

        try (Socket connection = new Socket(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port)) {
            AnEditor editor = new AnEditor(connection.getInputStream(), connection.getOutputStream());
            editor.initialize();
            editor.attach();
            assertThat(editor.setBreakpoints(part, 3)).isEqualTo("3");
            editor.ask("configurationDone");
            try (AnOperatorAtThePage operator =
                         new AnOperatorAtThePage(browsers, "chrome", address).opensThePage()) {
                assertThat(editor.awaitStop()).isEqualTo("breakpoint double:3 main.reb:3");
                assertThat(editor.findPathOfNewestCall()).isEqualTo(part);
                editor.evaluate("n: 21");
                editor.ask("continue");
                operator.waitUntilOutputContains("doubled 42");

                app.save("main.reb", "REBOL []\ndo %part.reb\nprint [{doubled} double 5]\n");
                assertThat(editor.awaitStop()).isEqualTo("breakpoint double:3 main.reb:3");
                editor.ask("continue");
                operator.waitUntilOutputContains("doubled 10");
            }
        }

        app.stopAndSeeThatNothingIsLeft();
    }

    @Test
    @DisplayName("runApp gives the app a window to draw in without being asked for one")
    void runsInWindow() throws Exception {
        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["measured" pair? size-text make gob! [text: "Notes"]]
                """);

        app.run();

        app.waitForLine("measured true");

        app.stopAndSeeThatNothingIsLeft();
    }

    @Test
    @DisplayName("runApp runs the app here with the product and extensions app.reb names, and what it writes stays out of its folder")
    void runsHere() throws Exception {
        Path folder = app.directory();
        app.save("app.reb", Files.readString(folder.resolve("app.reb")) + "product: core\nrequires: [brotli]\n");
        app.save("words.txt", "one");
        app.save("main.reb", """
                REBOL [title: "Notes"]
                print ["product" system/product]
                print ["brotli" either error? try [import 'brotli] ["absent"] ["present"]]
                write %kept.txt "kept"
                print ["words" read/string %words.txt]
                """);

        app.run();

        app.waitForLine("product Core");
        app.waitForLine("brotli present");
        app.waitForLine("words one");
        app.save("words.txt", "two");
        app.waitForLine("words two");
        assertThat(folder.resolve("kept.txt")).doesNotExist();
        assertThat(folder.resolve("build/jebol/run/files/kept.txt")).hasContent("kept");

        app.stopAndSeeThatNothingIsLeft();
    }
}
