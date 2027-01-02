package dev.jebol.debug.dap;

import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.PlatformUnderTest;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.SourceFiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnAppOnAPhoneIsDebuggedFromTheComputerTest {

    private static final String FILE = "/main.reb";
    private static final Duration AT_MOST = Duration.ofSeconds(30);
    private static final String COUNTING = """
            a: 1
            b: a + 1
            print b
            """;

    private final OneFile files = new OneFile();
    private final RunElsewhere here = new RunElsewhere(new Debugger(files));
    private final BlockingQueue<String> said = new LinkedBlockingQueue<>();
    private final Debugger onPhone = new Debugger(files);
    private final EditorOnComputer computer =
            new EditorOnComputer(onPhone, files, () -> said.add("told to end"), said::add);
    private volatile String source = COUNTING;
    private LineToApp line;
    private ConnectedEditors editors;
    private AnEditor editor;

    private final class OneFile implements SourceFiles {

        @Override
        public Optional<String> findPath(Interpreter running, String address) {
            return Optional.of(address);
        }

        @Override
        public String identify(String path) {
            return path;
        }

        @Override
        public Optional<String> read(String path) {
            return Optional.of(source).filter(found -> path.equals(FILE));
        }
    }

    private final class AppOnPhone implements ConnectedEditors.RunningApp {

        @Override
        public void startAgain() {
        }

        @Override
        public void end() {
        }

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            return here.describeRun(follower, List.of());
        }
    }

    private record WireLine(Socket socket) implements ConnectedEditors.Line {

        @Override
        public InputStream arriving() throws IOException {
            return socket.getInputStream();
        }

        @Override
        public OutputStream leaving() throws IOException {
            return socket.getOutputStream();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    private record Wire(WireLine here, WireLine there) {

        private static Wire lay() throws IOException {
            try (ServerSocket listening = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                Socket near = new Socket(InetAddress.getLoopbackAddress(), listening.getLocalPort());
                return new Wire(new WireLine(near), new WireLine(listening.accept()));
            }
        }
    }

    @BeforeEach
    void openEditor() throws Exception {
        editors = new ConnectedEditors(new Debugger(files), files, here, new AppOnPhone(), said::add);
        editor = connectEditor();
    }

    private AnEditor connectEditor() throws Exception {
        Wire wire = Wire.lay();
        editors.accept(wire.there());
        AnEditor connected = new AnEditor(wire.here().arriving(), wire.here().leaving());
        connected.initialize();
        connected.attach();
        return connected;
    }

    private void connectPhone() throws Exception {
        Wire wire = Wire.lay();
        computer.accept(wire.there());
        line = LineToApp.open(wire.here(), here);
    }

    @AfterEach
    void hangUp() throws Exception {
        editors.close();
        computer.close();
        line.close();
        assertThat(said).isEmpty();
    }

    private void awaitComputerHearsRunEnded() throws Exception {
        CompletableFuture<String> heard = new CompletableFuture<>();
        here.describeRun(new RunFollower() {

            @Override
            public void began(int run) {
            }

            @Override
            public void ended(int run, String how) {
                heard.complete(how);
            }

            @Override
            public void appPrinted(String text) {
            }
        }, List.of()).ending().ifPresent(heard::complete);
        assertThat(heard.get(AT_MOST.toSeconds(), TimeUnit.SECONDS)).isEqualTo("The app has ended.");
    }

    private Thread runOnPhone(int start) {
        Thread running = new Thread(() -> {
            try (Interpreter interpreter = Interpreter.createOn(PlatformUnderTest.current().ports(),
                    computer::runPrinted, Bounds.standard().withoutTimeLimit())) {
                onPhone.watch(interpreter);
                computer.awaitSetUp(AT_MOST);
                computer.runBegan(start);
                computer.runEnded(interpreter.runScript(source, FILE));
            }
        });
        running.start();
        return running;
    }

    @Test
    @DisplayName("an app that has started waits to be told of the breakpoints, and stops at the first line that has one")
    void waitsForItsBreakpoints() throws Exception {
        editor.setBreakpoints(FILE, 1);
        assertThat(editor.checkFiles()).isEqualTo("run 1, not open");
        editor.ask("configurationDone");

        Thread running = runOnPhone(0);
        connectPhone();

        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:1");
        editor.ask("continue");
        assertThat(editor.awaitPrinted("2")).startsWith("2");
        assertThat(editor.awaitRunEnded()).isEqualTo("The app has ended.");
        running.join();
        assertThat(editor.checkFiles()).isEqualTo("run 1: The app has ended.");
    }

    @Test
    @DisplayName("the app starts again on the same line, and a run that a later save has overtaken is not taken for the one that has the files")
    void knowsWhichRunHasTheFiles() throws Exception {
        editor.checkFiles();
        editor.ask("configurationDone");
        Thread first = runOnPhone(here.newestStart());
        connectPhone();
        assertThat(editor.awaitRunBegan()).isEqualTo(1);
        assertThat(editor.awaitRunEnded()).isEqualTo("The app has ended.");
        first.join();

        here.willStartAgain();
        int overtaken = here.newestStart();
        here.willStartAgain();
        runOnPhone(overtaken).join();
        assertThat(editor.checkFiles()).isEqualTo("run 2");
        source = "a: 1 / 0";
        runOnPhone(here.newestStart()).join();

        assertThat(editor.awaitRunBegan()).isEqualTo(2);
        assertThat(editor.awaitRunEnded()).isEqualTo("The app stopped at an error.");
        assertThat(editor.checkFiles()).isEqualTo("run 2: The app stopped at an error.");
    }

    @Test
    @DisplayName("an app the computer has lost is not open, and is told of as it is when the computer reaches it again")
    void isReachedAgain() throws Exception {
        source = """
                n: 0
                until [wait 0.01 n: n + 1 done?: value? 'over]
                print {over}
                """;
        editor.setBreakpoints(FILE, 3);
        editor.checkFiles();
        editor.ask("configurationDone");
        Thread running = runOnPhone(0);
        connectPhone();
        assertThat(editor.awaitRunBegan()).isEqualTo(1);

        line.close();
        assertThat(editor.awaitRunEnded()).isEqualTo("The app was closed.");
        assertThat(editor.checkFiles()).isEqualTo("run 1, not open: The app was closed.");
        connectPhone();

        assertThat(editor.awaitRunBegan()).isEqualTo(2);
        editor.ask("pause");
        assertThat(editor.awaitStop()).startsWith("pause main.reb:");
        editor.evaluate("over: true");
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
        editor.ask("continue");
        assertThat(editor.awaitPrinted("over")).startsWith("over");
        assertThat(editor.awaitRunEnded()).isEqualTo("The app has ended.");
        running.join();
    }

    @Test
    @DisplayName("an editor that leaves lets the app go on, one that comes after is told of the run, and one that ends the app ends it")
    void servesOneEditorAfterAnother() throws Exception {
        editor.setBreakpoints(FILE, 2);
        editor.ask("configurationDone");
        Thread running = runOnPhone(0);
        connectPhone();
        editor.awaitStop();
        editor.leave(false);
        running.join();
        awaitComputerHearsRunEnded();

        editor = connectEditor();
        assertThat(editor.checkFiles()).isEqualTo("run 1: The app has ended.");
        editor.ask("configurationDone");
        editor.leave(true);

        assertThat(said.take()).isEqualTo("told to end");
    }
}
