package dev.jebol.debug.dap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
abstract class SeveralDebugOneApp {

    private static final String COUNTING = """
            a: 1
            b: a + 1
            c: b + 1
            print c
            """;
    private static final String WAITING = """
            x: 1
            y: none
            wait none
            """;

    final OneFile files = new OneFile(COUNTING);
    final BlockingQueue<String> askedOfApp = new LinkedBlockingQueue<>();
    private ConnectedEditors editors;
    private AnEditor window;
    private AnEditor model;

    abstract ConnectedEditors listenForEditors();

    abstract void startApp();

    abstract void closeApp();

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

    @BeforeEach
    void connectBoth() throws Exception {
        editors = listenForEditors();
        window = connect();
        model = connect();
    }

    AnEditor window() {
        return window;
    }

    AnEditor model() {
        return model;
    }

    private AnEditor connect() throws Exception {
        Wire wire = Wire.connect();
        editors.accept(new WireLine(wire.jebols()));
        AnEditor connected = wire.editor();
        connected.initialize();
        connected.attach();
        return connected;
    }

    @AfterEach
    void end() throws IOException {
        closeApp();
        window.vanish();
        model.vanish();
        editors.close();
    }

    private static void stopAt(AnEditor editor, Integer... lines) {
        editor.setBreakpoints(OneFile.PATH, lines);
        editor.ask("configurationDone");
    }

    private static String follow(AnEditor editor) {
        String copy = editor.checkFiles();
        editor.ask("configurationDone");
        return copy;
    }

    private static CompletableFuture<Message> await(AnEditor editor, String expression) {
        return editor.send(DapSession.AWAIT_VALUE, Message.empty().with("expression", expression));
    }

    private static String readResult(CompletableFuture<Message> answer) {
        return answer.join().part("body").text("result").orElseThrow();
    }

    @Test
    @DisplayName("the app stops where either has a breakpoint, both are told, and either can let it go on")
    void stopsWhereEitherAsks() {
        stopAt(window, 2);
        stopAt(model, 3);
        startApp();

        assertThat(window.awaitStop()).isEqualTo("breakpoint main.reb:2");
        assertThat(model.awaitStop()).isEqualTo("breakpoint main.reb:2");
        assertThat(model.evaluate("a: 10")).isEqualTo("10");
        assertThat(window.evaluate("a")).isEqualTo("10");
        window.ask("continue");
        model.awaitWentOn();

        assertThat(window.awaitStop()).isEqualTo("breakpoint main.reb:3");
        assertThat(model.awaitStop()).isEqualTo("breakpoint main.reb:3");
        model.ask("continue");
        window.awaitWentOn();
    }

    @Test
    @DisplayName("a step of one of them is a stop for both")
    void bothAreToldOfAStep() {
        stopAt(window, 2);
        stopAt(model);
        startApp();
        window.awaitStop();
        model.awaitStop();

        model.ask("next");

        assertThat(model.awaitStop()).isEqualTo("step main.reb:3");
        window.awaitWentOn();
        assertThat(window.awaitStop()).isEqualTo("step main.reb:3");
    }

    @Test
    @DisplayName("taking away one's breakpoints leaves the other's, on the same line too, where the app stops once")
    void eachKeepsItsOwnBreakpoints() {
        stopAt(window, 2, 3);
        stopAt(model, 2, 3);
        model.setBreakpoints(OneFile.PATH);
        model.setBreakpoints(OneFile.PATH, 2);
        startApp();

        assertThat(window.awaitStop()).isEqualTo("breakpoint main.reb:2");
        window.ask("continue");
        assertThat(window.awaitStop()).isEqualTo("breakpoint main.reb:3");
    }

    @Test
    @DisplayName("what a breakpoint prints goes to the one that set it")
    void printsToWhoSetIt() {
        model.ask("setBreakpoints", Message.empty()
                .with("source", Message.empty().with("path", OneFile.PATH))
                .with("breakpoints", List.of(Message.empty().with("line", 2).with("logMessage", "a is {a}"))));
        model.ask("configurationDone");
        stopAt(window, 3);
        startApp();

        assertThat(model.awaitPrinted("a is")).isEqualTo("a is 1\n");
        window.awaitStop();
        assertThat(window.everythingPrinted()).isEmpty();
    }

    @Test
    @DisplayName("an error stops the app when one of them asks for that, and both are told")
    void stopsAtTheErrorsOneAsksFor() {
        files.change("a: 1 / 0");
        window.stopAtErrors("none");
        window.ask("configurationDone");
        model.stopAtErrors("uncaught");
        model.ask("configurationDone");
        startApp();

        assertThat(model.awaitStop()).isEqualTo("exception main.reb:1");
        assertThat(window.awaitStop()).isEqualTo("exception main.reb:1");
    }

    @Test
    @DisplayName("one that leaves takes its breakpoints with it, and the app stays stopped for the other")
    void leavingKeepsTheAppStopped() {
        stopAt(window, 2, 4);
        stopAt(model, 3);
        startApp();
        window.awaitStop();
        model.awaitStop();

        model.leave(false);
        model.awaitConnectionEnded();

        assertThat(window.evaluate("a")).isEqualTo("1");
        window.ask("continue");
        assertThat(window.awaitStop()).isEqualTo("breakpoint main.reb:4");
    }

    @Test
    @DisplayName("one that leaves in the middle of a step takes the step with it")
    void leavingForgetsAStep() {
        files.change("""
                b: 2
                until [wait 0.01 b = 3]
                c: 3
                wait none
                """);
        follow(window);
        stopAt(model, 2);
        startApp();
        window.awaitRunBegan();
        model.awaitStop();
        window.awaitStop();
        model.ask("next");
        window.awaitWentOn();

        model.leave(false);
        model.awaitConnectionEnded();
        assertThat(readResult(await(window, "b: 3"))).isEqualTo("3");

        window.awaitRunWaits();
    }

    @Test
    @DisplayName("one that connects to an app that is stopped is told so, and can let it go on")
    void joinsAStoppedApp() {
        stopAt(window, 2);
        startApp();
        window.awaitStop();

        stopAt(model, 4);

        assertThat(model.awaitStop()).isEqualTo("breakpoint main.reb:2");
        assertThat(model.evaluate("a")).isEqualTo("1");
        model.ask("continue");
        window.awaitWentOn();
        assertThat(window.awaitStop()).isEqualTo("breakpoint main.reb:4");
        assertThat(model.awaitStop()).isEqualTo("breakpoint main.reb:4");
    }

    @Test
    @DisplayName("one that connects to an app that waits is told which run it is and that it waits")
    void joinsAWaitingApp() {
        files.change(WAITING);
        follow(window);
        startApp();
        assertThat(window.awaitRunBegan()).isEqualTo(1);
        window.awaitRunWaits();

        assertThat(follow(model)).isEqualTo("run 1");

        model.awaitRunWaits();
    }

    @Test
    @DisplayName("one that asks about the runs only once it is connected is told that the app waits")
    void isToldThatTheAppWaitsOnceItAsks() {
        files.change(WAITING);
        follow(window);
        stopAt(model);
        startApp();
        window.awaitRunBegan();
        window.awaitRunWaits();
        assertThat(readResult(await(model, "x"))).isEqualTo("1");

        assertThat(model.checkFiles()).isEqualTo("run 1");

        model.awaitRunWaits();
    }

    @Test
    @DisplayName("both are told of each run and how it ended")
    void bothFollowTheRuns() {
        follow(window);
        follow(model);
        startApp();

        assertThat(window.awaitRunBegan()).isEqualTo(1);
        assertThat(model.awaitRunBegan()).isEqualTo(1);
        assertThat(window.awaitRunEnded()).isEqualTo("The app has ended.");
        assertThat(model.awaitRunEnded()).isEqualTo("The app has ended.");
    }

    @Test
    @DisplayName("each awaits a value of its own")
    void eachAwaitsAValue() {
        files.change(WAITING);
        follow(window);
        follow(model);
        startApp();
        window.awaitRunBegan();
        window.awaitRunWaits();

        CompletableFuture<Message> later = await(window, "y");
        assertThat(readResult(await(model, "x"))).isEqualTo("1");
        window.ask("pause");
        window.awaitStop();
        assertThat(window.evaluate("y: 5")).isEqualTo("5");
        window.ask("continue");

        assertThat(readResult(later)).isEqualTo("5");
    }

    @Test
    @DisplayName("the app is ended when one of them asks for it, and not when one just leaves")
    void endsWhenAsked() throws Exception {
        stopAt(window);
        stopAt(model, 2);
        startApp();
        model.awaitStop();

        model.leave(false);
        model.awaitConnectionEnded();
        assertThat(askedOfApp).isEmpty();
        window.leave(true);

        assertThat(askedOfApp.take()).isEqualTo("end");
    }

    @Test
    @DisplayName("both are told when the app is over")
    void bothAreToldOfTheEnd() {
        stopAt(window);
        stopAt(model);

        editors.close();

        window.awaitOver();
        model.awaitOver();
    }

    @Test
    @DisplayName("what one says it does is told to the others who follow the app, with who does it, and not to itself")
    void saysWhatItDoes() {
        window.checkFiles();
        model.checkFiles();

        model.ask("noteWork", Message.empty().with("text", "clicks Add"));
        window.ask("noteWork", Message.empty().with("text", "runs the tests"));

        assertThat(window.awaitEvent("workNoted").write()).isEqualTo("""
                {"by":"a test","text":"clicks Add"}""");
        assertThat(model.awaitEvent("workNoted").text("text")).contains("runs the tests");
    }
}
