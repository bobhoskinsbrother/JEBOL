package dev.jebol.adapter.cli;

import com.sun.net.httpserver.HttpServer;
import dev.jebol.adapter.cli.AppRun.Ended;
import dev.jebol.adapter.cli.AppRun.Ending;
import dev.jebol.application.Extension;
import dev.jebol.application.ExtensionCommand;
import dev.jebol.application.FilesBesideUrlScript;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnAppIsRunAgainInOneProcessTest {

    @TempDir
    Path directory;

    private final Map<String, String> atUrl = new ConcurrentHashMap<>();
    private final Map<String, CountDownLatch> asked = new ConcurrentHashMap<>();
    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();
    private PipedOutputStream keyboard;
    private HttpServer server;
    private AppRunner runner;

    @BeforeEach
    void serveTheApp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String name = exchange.getRequestURI().getPath().substring(1);
            String contents = atUrl.get(name);
            asked.computeIfAbsent(name, first -> new CountDownLatch(1)).countDown();
            if (contents == null) {
                exchange.sendResponseHeaders(404, -1);
            } else {
                byte[] body = contents.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
            exchange.close();
        });
        server.start();
        runner = runnerFor("-s", "main.reb", "one", "two");
    }

    private AppRunner runnerFor(String... arguments) throws IOException {
        PrintStream out = new PrintStream(printed, true, StandardCharsets.UTF_8);
        keyboard = new PipedOutputStream();
        return new AppRunner(new JebolCommandLine(List.of(arguments)), FilesBesideUrlScript.LocalUse.UNWATCHED,
                directory.toString(), new PipedInputStream(keyboard), out, out);
    }

    @AfterEach
    void stop() throws IOException {
        runner.close();
        keyboard.close();
        server.stop(0);
    }

    private AppRun prepare() {
        return runner.prepare("http://127.0.0.1:" + server.getAddress().getPort() + "/main.reb", Optional.empty());
    }

    private Ended run(String script) {
        atUrl.put("main.reb", "Rebol []\n" + script);
        return prepare().run(() -> { });
    }

    private CompletableFuture<Ended> runInBackground(AppRun run) {
        return CompletableFuture.supplyAsync(() -> run.run(() -> { }), work -> Thread.ofPlatform().start(work));
    }

    private void waitUntilAsked(String name) throws InterruptedException {
        asked.computeIfAbsent(name, first -> new CountDownLatch(1)).await();
    }

    private String printedSoFar() {
        String text = printed.toString(StandardCharsets.UTF_8);
        printed.reset();
        return text;
    }

    @Test
    @DisplayName("each run begins afresh from the url as it is now, with the arguments it was given")
    void beginsAfresh() {
        assertThat(run("print [value? 'kept system/options/args] kept: 1"))
                .isEqualTo(new Ended(Ending.FINISHED, 0, false));
        assertThat(printedSoFar()).isEqualTo("false one two\n");

        assertThat(run("print [{again} value? 'kept]")).isEqualTo(new Ended(Ending.FINISHED, 0, false));
        assertThat(printedSoFar()).isEqualTo("again false\n");
    }

    @Test
    @DisplayName("QUIT ends the run with its status and an error with what it was, and either may be followed by another")
    void saysHowARunEnded() {
        assertThat(run("quit/return 3")).isEqualTo(new Ended(Ending.QUIT, 3, false));
        Ended failed = run("print {before} 1 / 0");
        assertThat(failed.ending()).isEqualTo(Ending.FAILED);
        assertThat(printedSoFar()).startsWith("before\n").contains("zero").doesNotContain("Closing in");
        assertThat(run("print {after}")).isEqualTo(new Ended(Ending.FINISHED, 0, false));
        assertThat(printedSoFar()).isEqualTo("after\n");
    }

    @Test
    @DisplayName("a run asked to end stops where it is and gives up its port, so that the next can listen on it")
    void stopsARunThatWaits() throws Exception {
        CompletableFuture<Integer> listening = new CompletableFuture<>();
        runner.watchRuns(new Extension("notifying", "1.0.0", List.of(
                new ExtensionCommand("tell-port", "number [integer!]", call -> {
                    listening.complete((int) ((IntegerValue) call.arguments().getFirst()).magnitude());
                    return NoneValue.none();
                }))), interpreter -> {});
        Files.writeString(directory.resolve("listen.reb"), """
                Rebol []
                server: open tcp://:0
                tell-port query server 'local-port
                forever [wait 10]
                """);
        AppRun first = runner.prepare("listen.reb", Optional.empty());
        CompletableFuture<Ended> running = runInBackground(first);
        int port;
        try {
            port = listening.get();
            Files.writeString(directory.resolve("restart.reb"),
                    "Rebol []\nclose open tcp://:" + port + " print {listened}");
        } finally {
            first.end();
        }

        assertThat(running.get().ending()).isEqualTo(Ending.STOPPED);
        assertThat(printedSoFar()).isEmpty();
        Ended next = runner.prepare("restart.reb", Optional.empty()).run(() -> { });
        String output = printedSoFar();
        assertThat(next.ending()).as("the second run's output on port %d: %s", port, output)
                .isEqualTo(Ending.FINISHED);
        assertThat(output).isEqualTo("listened\n");
    }

    @Test
    @DisplayName("a run waiting for a line to be typed stops too, and the line typed next is the next run's")
    void stopsARunThatReadsTheTerminal() throws Exception {
        atUrl.put("main.reb", "Rebol [] attempt [read %about-to-ask] print [{first} input]");
        AppRun first = prepare();
        CompletableFuture<Ended> running = runInBackground(first);
        waitUntilAsked("about-to-ask");

        first.end();
        assertThat(running.get().ending()).isEqualTo(Ending.STOPPED);
        printedSoFar();

        keyboard.write("typed\n".getBytes(StandardCharsets.UTF_8));
        keyboard.flush();
        run("print [{second} input]");
        assertThat(printedSoFar()).isEqualTo("second typed\n");
    }

    @Test
    @DisplayName("a run asked to end before it began runs nothing")
    void endsBeforeItBegins() {
        atUrl.put("main.reb", "Rebol [] print {ran}");
        AppRun run = prepare();

        run.end();

        assertThat(run.run(() -> { }).ending()).isEqualTo(Ending.STOPPED);
        assertThat(printedSoFar()).isEmpty();
    }

    @Test
    @DisplayName("--halt leaves a console in the app, and leaving it is quitting")
    void leavesAConsole() throws Exception {
        runner.close();
        runner = runnerFor("-s", "--halt", "main.reb");
        keyboard.write("print kept + 1\nquit/return 4\n".getBytes(StandardCharsets.UTF_8));
        keyboard.flush();

        assertThat(run("kept: 41")).isEqualTo(new Ended(Ending.QUIT, 4, false));
        assertThat(printedSoFar()).contains("42");
    }

    @Test
    @DisplayName("a file read in the folder it was started in is told, and so is one it is about to write")
    void tellsWhichFilesItUsesHere() throws Exception {
        Files.writeString(directory.resolve("here.txt"), "here");
        List<String> told = new CopyOnWriteArrayList<>();
        runner.close();
        runner = new AppRunner(new JebolCommandLine(List.of("-s", "main.reb")), new FilesBesideUrlScript.LocalUse() {

            @Override
            public void wasRead(String hostPath, byte[] contents) {
                told.add("read " + Path.of(hostPath).getFileName());
            }

            @Override
            public void willChange(String hostPath) {
                told.add("change " + Path.of(hostPath).getFileName());
            }
        }, directory.toString(), new PipedInputStream(), System.out, System.out);

        run("read %here.txt write %made.txt {made}");

        assertThat(told).containsExactly("read here.txt", "change made.txt");
        assertThat(directory.resolve("made.txt")).hasContent("made");
    }

    @Test
    @DisplayName("each run is given the words added to it, and is handed over before it begins")
    void handsEachRunOver() {
        List<String> handedOver = new CopyOnWriteArrayList<>();
        runner.watchRuns(
                new Extension("counting", "1.0.0", List.of(
                        new ExtensionCommand("count-runs", "{How many runs there have been}",
                                call -> IntegerValue.of(handedOver.size())))),
                interpreter -> handedOver.add(printedSoFar()));

        run("print count-runs");
        run("print count-runs");

        assertThat(handedOver).containsExactly("", "1\n");
        assertThat(printedSoFar()).isEqualTo("2\n");
    }

    @Test
    @DisplayName("without a terminal an app starts in the folder given, finds its input at its end, and has its errors apart")
    void runsWithoutATerminal() throws IOException {
        ByteArrayOutputStream wrong = new ByteArrayOutputStream();
        Path startedIn = Files.createDirectories(directory.resolve("elsewhere"));
        runner.close();
        runner = AppRunner.withoutTerminal(
                new JebolCommandLine(List.of("-s", "main.reb")), FilesBesideUrlScript.LocalUse.UNWATCHED, startedIn,
                new PrintStream(printed, true, StandardCharsets.UTF_8),
                new PrintStream(wrong, true, StandardCharsets.UTF_8));

        Ended ended = run("""
                print last split-path what-dir
                print empty? input
                call/wait/shell {echo called&& echo wrong 1>&2}
                """);

        assertThat(ended).isEqualTo(new Ended(Ending.FINISHED, 0, false));
        assertThat(printedSoFar().replace("\r", "")).isEqualTo("elsewhere/\ntrue\ncalled\n");
        assertThat(wrong.toString(StandardCharsets.UTF_8).strip()).isEqualTo("wrong");
    }
}
