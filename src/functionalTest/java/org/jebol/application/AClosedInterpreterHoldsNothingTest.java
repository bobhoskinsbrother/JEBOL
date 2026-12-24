package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.adapter.host.ThreadTasks;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NoneValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AClosedInterpreterHoldsNothingTest {

    private static final String A_SCHEME_THAT_SAYS_IT_CLOSED = """
            sys/make-scheme [
                name: 'spoken title: "A scheme that says so when it closes"
                actor: [
                    open:  func [port][port/state: true port]
                    close: func [port][
                        print ["closing" port/spec/host]
                        switch port/spec/host [
                            "failing" [do make error! "not today"]
                            "endless" [forever []]
                            "quitting" [quit]
                        ]
                        port/state: none
                        port
                    ]
                ]
            ]
            """;

    private static final String A_SERVER_THAT_TAKES_ITS_CLIENTS = """
            server: open tcp://:%d
            clients: copy []
            server/awake: func [event][
                if event/type = 'accept [append clients first event/port]
                true
            ]
            """;

    private static final String A_SERVER_THAT_ONLY_HEARS_ITS_CLIENTS = """
            server: open tcp://:%d
            heard: none
            server/awake: func [event][heard: event/type true]
            """;

    @TempDir
    private Path root;

    private final List<String> printed = new CopyOnWriteArrayList<>();
    private final BlockingQueue<Integer> portsTold = new LinkedBlockingQueue<>();

    private static Bounds granted() {
        return Bounds.standard().grant(HostService.NETWORK).grant(HostService.FILES);
    }

    private HostPorts ports() {
        return AnInterpreter.standardPorts()
                .withNetwork(AnInterpreter.socket())
                .withFiles(FileSystemPort.rootFileSystem(root));
    }

    private OutputPort printing() {
        return new OutputPort() {
            @Override
            public void write(String text) {
                printed.add(text);
            }

            @Override
            public void writeError(String text) {
                printed.add(text);
            }
        };
    }

    private Interpreter interpreter() {
        return Interpreter.createOn(ports(), printing(), granted());
    }

    private Interpreter interpreterTellingItsPorts() {
        Bounds bounds = granted().withoutTimeLimit().add(new Extension("telling", "1.0.0", List.of(
                new ExtensionCommand("tell-port", "number [integer!]", call -> {
                    portsTold.add((int) ((IntegerValue) call.arguments().get(0)).magnitude());
                    return NoneValue.none();
                }))));
        return Interpreter.createOn(ports().withTasks(new ThreadTasks(bounds, this::ports)), printing(), bounds);
    }

    private static String answerOf(Interpreter interpreter, String source) {
        ScriptOutcome outcome = interpreter.run(source);
        assertThat(outcome.succeeded()).as(interpreter.display(outcome)).isTrue();
        return interpreter.display(outcome);
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return free.getLocalPort();
        }
    }

    private static String onPort(int port, String script) {
        return String.format(Locale.ROOT, script, port);
    }

    private static Socket connectTo(int port) throws IOException {
        return new Socket(InetAddress.getLoopbackAddress(), port);
    }

    private static void assertCanBeListenedOn(int port) throws IOException {
        try (ServerSocket listening = new ServerSocket()) {
            listening.bind(new InetSocketAddress(port));
            assertThat(listening.isBound()).isTrue();
        }
    }

    private static void assertEnded(Socket client) throws IOException {
        assertThat(client.getInputStream().read()).isEqualTo(-1);
    }

    private String said() {
        return String.join("", printed);
    }

    @Test
    @DisplayName("a server its script left listening stops, and so does each client it had taken")
    void stopsListening() throws Exception {
        int port = findFreePort();
        Interpreter interpreter = interpreter();
        answerOf(interpreter, onPort(port, A_SERVER_THAT_TAKES_ITS_CLIENTS));

        try (Socket client = connectTo(port)) {
            assertThat(answerOf(interpreter, "wait [server 3] length? clients")).isEqualTo("1");

            interpreter.close();

            assertEnded(client);
        }
        assertCanBeListenedOn(port);
    }

    @Test
    @DisplayName("a client that had connected and was not yet taken is let go of as well")
    void letsGoOfAWaitingClient() throws Exception {
        int port = findFreePort();
        Interpreter interpreter = interpreter();
        answerOf(interpreter, onPort(port, A_SERVER_THAT_ONLY_HEARS_ITS_CLIENTS));

        try (Socket client = connectTo(port)) {
            assertThat(answerOf(interpreter, "wait [server 3] heard")).isEqualTo("accept");

            interpreter.close();

            assertEnded(client);
        }
    }

    @Test
    @DisplayName("a client asked of a server the script has closed is refused, and its connection has ended")
    void refusesAClientOfAClosedServer() throws Exception {
        int port = findFreePort();
        Interpreter interpreter = interpreter();
        answerOf(interpreter, onPort(port, A_SERVER_THAT_ONLY_HEARS_ITS_CLIENTS));

        try (Socket client = connectTo(port)) {
            assertThat(answerOf(interpreter, "wait [server 3] heard")).isEqualTo("accept");

            assertThat(answerOf(interpreter, "close server  error: try [first server] error/id"))
                    .isEqualTo("not-open");
            assertThat(answerOf(interpreter, "error: try [pick server 1] error/id")).isEqualTo("not-open");

            assertEnded(client);
        }
    }

    @Test
    @DisplayName("a port whose actor is written in REBOL has its close called, once, the newest first")
    void closesThroughAnActorInRebol() {
        Interpreter interpreter = interpreter();
        answerOf(interpreter, A_SCHEME_THAT_SAYS_IT_CLOSED + """
                first-one: open spoken://one
                closed-already: open spoken://two
                close closed-already
                last-one: open spoken://three
                """);
        printed.clear();

        interpreter.close();
        interpreter.close();

        assertThat(said()).isEqualTo("closing three\nclosing one\n");
    }

    @Test
    @DisplayName("a port that fails to close, one that never finishes and one that quits do not keep the others open")
    void closesTheRestWhenOneWillNot() throws Exception {
        int port = findFreePort();
        Interpreter interpreter = interpreter();
        answerOf(interpreter, A_SCHEME_THAT_SAYS_IT_CLOSED + onPort(port, """
                held: reduce [
                    open tcp://:%d
                    open spoken://first open spoken://failing open spoken://endless open spoken://quitting
                ]
                """));

        interpreter.close();

        assertThat(said()).isEqualTo("closing quitting\nclosing endless\nclosing failing\nclosing first\n");
        assertCanBeListenedOn(port);
    }

    @Test
    @DisplayName("a run that is under way ends as cancelled, and what it held is let go of before it returns")
    void endsTheRunUnderWay() throws Exception {
        int port = findFreePort();
        Interpreter interpreter = interpreterTellingItsPorts();
        BlockingQueue<ScriptOutcome> ended = new LinkedBlockingQueue<>();
        BlockingQueue<Boolean> free = new LinkedBlockingQueue<>();
        Thread running = new Thread(() -> {
            ended.add(interpreter.run(onPort(port, """
                    server: open tcp://:%1$d
                    tell-port %1$d
                    forever [wait 0.01]
                    """)));
            try {
                assertCanBeListenedOn(port);
                free.add(true);
            } catch (IOException stillHeld) {
                free.add(false);
            }
        });
        running.start();
        assertThat(portsTold.take()).isEqualTo(port);

        interpreter.close();

        assertThat(ended.take().conclusion()).isEqualTo(Conclusion.CANCELLED);
        assertThat(free.take()).isTrue();
        assertThat(interpreter.isClosed()).isTrue();
    }

    @Test
    @DisplayName("nothing runs in it afterwards")
    void runsNothingMore() {
        Interpreter interpreter = interpreter();
        interpreter.close();

        ScriptOutcome outcome = interpreter.run("print {still here}");

        assertThat(outcome.conclusion()).isEqualTo(Conclusion.CANCELLED);
        assertThat(interpreter.runNext("print {still here}").outcome().conclusion()).isEqualTo(Conclusion.CANCELLED);
        assertThat(printed).isEmpty();
    }

    @Test
    @DisplayName("a task it started is closed with it")
    void closesItsTasks() throws Exception {
        int port = findFreePort();
        Interpreter interpreter = interpreterTellingItsPorts();
        answerOf(interpreter, onPort(port, """
                do make task! [
                    server: open tcp://:%1$d
                    server/awake: func [event][tell-port 0 false]
                    tell-port %1$d
                    forever [wait [server 1]]
                ]
                """));
        assertThat(portsTold.take()).isEqualTo(port);

        try (Socket client = connectTo(port)) {
            assertThat(portsTold.take()).as("the server has heard the client").isZero();

            interpreter.close();

            assertEnded(client);
        }
    }

    @Test
    @DisplayName("a task lets go of what it held when its body ends")
    void closesATaskThatEnds() throws Exception {
        int port = findFreePort();
        Interpreter interpreter = interpreterTellingItsPorts();
        answerOf(interpreter, onPort(port, """
                do make task! [
                    server: open tcp://:%1$d
                    server/awake: func [event][true]
                    tell-port %1$d
                    wait [server 20]
                ]
                """));
        assertThat(portsTold.take()).isEqualTo(port);

        try (Socket client = connectTo(port)) {
            assertEnded(client);
        }
    }

    @Test
    @DisplayName("what an extension put behind a handle is closed, if it can be")
    void closesWhatAHandleHolds() {
        BlockingQueue<String> closed = new LinkedBlockingQueue<>();
        class Connection implements AutoCloseable {
            @Override
            public void close() {
                closed.add("connection");
            }
        }
        Interpreter interpreter = AnInterpreter.withBounds(Bounds.standard().add(
                new Extension("holding", "1.0.0", List.of(
                        new ExtensionCommand("hold-connection", "",
                                call -> call.makeHandle("connection", new Connection())),
                        new ExtensionCommand("hold-name", "",
                                call -> call.makeHandle("name", "a name"))))
                        .withHandleType(new HandleType("connection", Connection.class))
                        .withHandleType(new HandleType("name", String.class))));
        answerOf(interpreter, "held: reduce [hold-connection hold-name]");

        interpreter.close();

        assertThat(closed).containsExactly("connection");
    }

    @Test
    @DisplayName("a file left open is let go of, so it can be deleted, with all that was written in it")
    void finishesAFile() {
        AHostThatLocksOpenFiles files = new AHostThatLocksOpenFiles(FileSystemPort.rootFileSystem(root));
        Interpreter interpreter = Interpreter.createOn(ports().withFiles(files), printing(), granted());
        answerOf(interpreter, """
                file: open/new/write %left-open.txt
                write file "all of it"
                """);
        assertThat(files.countHeld()).isEqualTo(1);

        interpreter.close();

        assertThat(files.countHeld()).isZero();
        assertThat(answerOf(interpreter(), "equal? {all of it} read/string %left-open.txt")).isEqualTo("#(true)");
    }
}
