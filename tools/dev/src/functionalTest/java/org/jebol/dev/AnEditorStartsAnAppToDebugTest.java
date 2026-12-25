package org.jebol.dev;

import org.jebol.debug.dap.AnEditor;
import org.jebol.debug.dap.Wire;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnEditorStartsAnAppToDebugTest {

    @TempDir
    private Path directory;

    private Path folder;
    private LaunchedApp app;
    private AnEditor editor;
    private CompletableFuture<Void> served;

    @BeforeEach
    void connect() throws IOException {
        folder = Files.createDirectories(directory.resolve("an app"));
        Wire wire = Wire.connect();
        Socket jebols = wire.jebols();
        app = new LaunchedApp(jebols.getInputStream(), jebols.getOutputStream());
        editor = wire.editor();
        served = CompletableFuture.runAsync(() -> {
            try (jebols) {
                app.serveEditor();
            } catch (IOException notAnEditor) {
                throw new IllegalStateException(notAnEditor);
            }
        }, work -> Thread.ofPlatform().start(work));
        editor.initialize();
    }

    @AfterEach
    void close() throws IOException {
        editor.vanish();
        served.join();
        app.close();
    }

    private String write(String name, String source) throws IOException {
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        Path beside = Files.writeString(directory.resolve("being-saved"), source);
        Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return file.toString();
    }

    @Test
    @DisplayName("an app's folder is run, and stops at breakpoints in its script and in a script that one does")
    void stopsInItsFiles() throws IOException {
        String main = write("main.reb", """
                REBOL []
                do %parts/part%20one.reb
                n: twice 4
                quit/return n
                """);
        String part = write("parts/part one.reb", """
                REBOL []
                twice: func [n] [
                    n * 2
                ]
                """);
        editor.launch(folder.toString(), directory.toString());
        assertThat(editor.setBreakpoints(main, 3)).isEqualTo("3");
        assertThat(editor.setBreakpoints(part, 3)).isEqualTo("3");
        editor.ask("configurationDone");

        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
        assertThat(editor.findPathOfNewestCall()).isEqualTo(main);
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint twice:3 main.reb:3");
        assertThat(editor.findPathOfNewestCall()).isEqualTo(part);
        editor.ask("continue");
        assertThat(editor.awaitEnd()).isEqualTo(8);
    }

    @Test
    @DisplayName("a script is named from the folder it is started in, and has its arguments")
    void startsAScript() throws IOException {
        write("tool.reb", "REBOL []\nprint [mold system/options/args what-dir]\n");

        editor.launch("an app/tool.reb", directory.toString(), "one", "--two");
        editor.ask("configurationDone");

        assertThat(editor.awaitEnd()).isZero();
        assertThat(editor.awaitPrinted("\n")).startsWith("""
                ["one" "--two"]""");
    }

    @Test
    @DisplayName("what the script and the programs it calls print goes to the editor, and there is no input to read")
    void printsToTheEditor() throws IOException {
        write("main.reb", """
                REBOL []
                print "é and 😀"
                call/wait/shell {echo a program}
                print mold input
                call/wait/shell {sort}
                print "done"
                """);

        editor.launch("main.reb", folder.toString());
        editor.ask("configurationDone");

        assertThat(editor.awaitEnd()).isZero();
        assertThat(editor.awaitPrinted("done").replace("\r", ""))
                .isEqualTo("é and 😀\na program\n" + '"' + '"' + "\ndone\n");
    }

    @Test
    @DisplayName("a script stops at its own first value, and at an error nothing of its own catches")
    void stopsAtEntryAndAtAnError() throws IOException {
        write("main.reb", """
                REBOL []
                a: 1
                try [1 / 0]
                2 / 0
                """);

        editor.launchStoppingAtEntry("main.reb", folder.toString());
        editor.stopAtErrors("uncaught");
        editor.ask("configurationDone");

        assertThat(editor.awaitStop()).isEqualTo("entry main.reb:2");
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("exception main.reb:4");
        editor.ask("continue");
        assertThat(editor.awaitEnd()).isEqualTo(1);
        assertThat(editor.awaitPrinted("zero")).contains("attempt to divide by zero");
    }

    @Test
    @DisplayName("an app saved while it is stopped starts again, and stops where the breakpoint still is")
    void startsAgainWhenSaved() throws IOException {
        String main = write("main.reb", "REBOL []\na: 1\nb: a\n");
        editor.launch("main.reb", folder.toString());
        editor.setBreakpoints(main, 3);
        editor.ask("configurationDone");
        editor.awaitStop();
        assertThat(editor.evaluate("a")).isEqualTo("1");

        write("main.reb", "REBOL []\na: 2\nb: a\n");

        editor.awaitWentOn();
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
        assertThat(editor.evaluate("a")).isEqualTo("2");
        assertThat(editor.awaitPrinted("changed")).contains("changed: main.reb");
    }

    @Test
    @DisplayName("breakpoints are placed again in a file that was saved, and the editor is told of those that moved")
    void placesBreakpointsAgainWhenSaved() throws IOException {
        String main = write("main.reb", "REBOL []\na: 1\nb: 2\nc: 3\nd: 4\n");
        editor.launch("main.reb", folder.toString());
        assertThat(editor.setBreakpoints(main, 2, 3, 5)).isEqualTo("2, 3, 5");
        editor.ask("configurationDone");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");

        write("main.reb", "REBOL []\na: 1\n\nb: 2\n");

        editor.awaitWentOn();
        assertThat(editor.awaitMoved()).isEqualTo("second to 4");
        assertThat(editor.awaitMoved()).isEqualTo("third to nowhere");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:4");

        write("main.reb", "REBOL []\na: 1\nb: 2\nc: 3\nd: 4\n");

        editor.awaitWentOn();
        assertThat(editor.awaitMoved()).isEqualTo("second to 3");
        assertThat(editor.awaitMoved()).isEqualTo("third to 5");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:2");
    }

    @Test
    @DisplayName("an app is started again when it is asked for, and ends when its editor leaves")
    void startsAgainWhenAsked() throws IOException {
        String main = write("main.reb", "REBOL []\nprint 'begun\nforever [wait 1]\n");
        editor.launch("main.reb", folder.toString());
        editor.setBreakpoints(main, 2);
        editor.ask("configurationDone");
        editor.awaitStop();
        editor.ask("continue");
        editor.awaitPrinted("begun");

        editor.ask("restart");
        editor.awaitStop();
        editor.leave(false);

        served.join();
    }

    @Test
    @DisplayName("what is not there to run is refused with the reason, and the editor can ask again")
    void refusesWhatIsNotThere() throws IOException {
        write("main.reb", "REBOL []\nprint 1\n");

        assertThat(editor.refusalToLaunch("gone.reb", folder.toString())).contains("gone.reb");
        assertThat(editor.refusalToLaunch("main.reb", folder.resolve("gone").toString())).contains("no folder");
        assertThat(editor.refusalToLaunch("main.reb", folder.toString(), "--serve")).contains("desktop");
        assertThat(editor.refusalToAttach()).contains("--debug-port");

        editor.launch("main.reb", folder.toString());
        assertThat(editor.refusalToLaunch("main.reb", folder.toString())).contains("already");
        editor.ask("configurationDone");
        assertThat(editor.awaitEnd()).isZero();
    }
}
