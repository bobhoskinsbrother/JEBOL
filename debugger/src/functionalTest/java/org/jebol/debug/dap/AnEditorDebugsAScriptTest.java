package org.jebol.debug.dap;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.PlatformUnderTest;
import org.jebol.debug.Debugger;
import org.jebol.debug.SourceFiles;
import org.jebol.domain.host.HostService;
import org.jebol.domain.value.Lists;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class AnEditorDebugsAScriptTest {

    private static final String SHOP = """
            REBOL []
            prices: make map! ["tea" 2 "milk" 1]
            basket: make object! [
                items: []
                count: 0
                add-one: func [name /local cost] [
                    cost: select prices name
                    append items name
                    count: count + 1
                    cost
                ]
            ]
            basket/add-one "tea"
            basket/add-one "milk"
            """;

    @TempDir
    private Path folder;

    private final Debugger debugger = new Debugger(new FilesInFolder());
    private final RunInFolder app = new RunInFolder();
    private DapSession session;
    private AnEditor editor;
    private CompletableFuture<Void> served;

    private final class FilesInFolder implements SourceFiles {

        @Override
        public Optional<String> findPath(Interpreter running, String address) {
            return Optional.of(running.hostPath(address));
        }

        @Override
        public String identify(String path) {
            return path;
        }

        @Override
        public Optional<String> read(String path) {
            try {
                return Optional.of(new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8));
            } catch (IOException notThere) {
                return Optional.empty();
            }
        }
    }

    private final class RunInFolder implements DebuggedApp {

        private final List<String> asked = new ArrayList<>();
        private boolean endsWithItsEditor = true;
        private Optional<Interpreter> running = Optional.empty();
        private CompletableFuture<Void> run = CompletableFuture.completedFuture(null);
        private final BlockingQueue<String> printed = new LinkedBlockingQueue<>();

        private void awaitPrinted(String wanted) {
            try {
                String next = printed.take();
                while (!next.equals(wanted)) {
                    next = printed.take();
                }
            } catch (InterruptedException interrupted) {
                throw new IllegalStateException(interrupted);
            }
        }

        @Override
        public void launch(Launch launch) {
            if (!Files.exists(folder.resolve(launch.program()))) {
                throw new IllegalArgumentException("there is no " + launch.program() + " to run");
            }
            asked.add("launch " + launch.arguments() + " " + launch.switches());
        }

        @Override
        public void attach() {
            asked.add("attach");
        }

        @Override
        public void begin() {
            Interpreter interpreter = Interpreter.createOn(
                    PlatformUnderTest.current().ports().withFiles(FileSystemPort.rootFileSystem(folder)),
                    printed::add,
                    Bounds.standard().withoutTimeLimit()
                            .grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY)
                            .add(debugger.breakpointWord()));
            debugger.watch(interpreter);
            running = Optional.of(interpreter);
            run = CompletableFuture.runAsync(() -> {
                boolean succeeded = interpreter.run("do %main.reb").succeeded();
                session.tellEnded(succeeded ? 0 : 1);
            }, work -> new Thread(work).start());
        }

        @Override
        public void startAgain() {
            asked.add("start again");
        }

        @Override
        public void end() {
            asked.add("end");
            running.ifPresent(Interpreter::close);
        }

        @Override
        public boolean endsWithItsEditor() {
            return endsWithItsEditor;
        }
    }

    @BeforeEach
    void connect() throws IOException {
        Wire wire = Wire.connect();
        Socket jebols = wire.jebols();
        MessageStream messages = new MessageStream(jebols.getInputStream(), jebols.getOutputStream());
        session = new DapSession(messages, debugger, new FilesInFolder(), app);
        editor = wire.editor();
        served = CompletableFuture.runAsync(() -> {
            try (jebols) {
                session.serve(messages);
            } catch (IOException notAnEditor) {
                throw new IllegalStateException(notAnEditor);
            }
        }, work -> new Thread(work).start());
    }

    @AfterEach
    void end() throws IOException {
        editor.vanish();
        app.running.ifPresent(Interpreter::close);
        app.run.join();
    }

    private String write(String source) throws IOException {
        return Files.write(folder.resolve("main.reb"), source.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private String start(String source, Integer... lines) throws IOException {
        String path = write(source);
        editor.initialize();
        editor.launch("main.reb", folder.toString());
        editor.setBreakpoints(path, lines);
        editor.ask("configurationDone");
        return path;
    }

    private static Message at(int frame) {
        return Message.empty().with("frameId", frame);
    }

    private List<Message> openScope(int frame, String name) {
        Message scope = editor.ask("scopes", at(frame)).parts("scopes").stream()
                .filter(each -> each.text("name").equals(Optional.of(name))).findFirst().orElseThrow();
        return open(scope);
    }

    private List<Message> open(Message described) {
        return editor.ask("variables", referTo(described)).parts("variables");
    }

    private static Message referTo(Message described) {
        return Message.empty().with("variablesReference", described.number("variablesReference").orElseThrow());
    }

    private static Message find(List<Message> parts, String name) {
        return parts.stream().filter(part -> part.text("name").equals(Optional.of(name))).findFirst().orElseThrow();
    }

    private static List<String> written(List<Message> parts) {
        return parts.stream()
                .map(part -> part.text("name").orElseThrow() + "=" + part.text("value").orElseThrow()).collect(Lists.snapshot());
    }

    private static String quoted(String text) {
        return '"' + text + '"';
    }

    private Message evaluating(String source, String context) {
        return at(1).with("expression", source).with("context", context);
    }

    @Test
    @DisplayName("a script is launched, stopped, looked into, gone on with and ended")
    void aWholeSession() throws IOException {
        String path = start(SHOP, 9);

        assertThat(editor.awaitStop()).isEqualTo("breakpoint add-one:9 main.reb:13");
        assertThat(editor.findPathOfNewestCall()).isEqualTo(path);
        assertThat(editor.ask("threads", Message.empty()).parts("threads")).hasSize(1);
        assertThat(written(openScope(1, "Local"))).containsExactly("name=" + quoted("tea"), "cost=2");
        assertThat(written(openScope(1, "Object"))).contains("count=0");
        assertThat(editor.evaluate("count + cost")).isEqualTo("2");
        editor.ask("next");
        assertThat(editor.awaitStop()).isEqualTo("step add-one:10 main.reb:13");
        assertThat(editor.evaluate("count")).isEqualTo("1");
        editor.ask("stepOut");
        assertThat(editor.awaitStop()).isEqualTo("step main.reb:14");
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint add-one:9 main.reb:14");
        editor.ask("continue");
        assertThat(editor.awaitEnd()).isZero();
        editor.leave(false);
        served.join();

        assertThat(app.asked).containsExactly("launch [] []", "end");
    }

    @Test
    @DisplayName("the answer to a step is sent before the stop it leads to")
    void theAnswerComesFirst() throws IOException {
        start("REBOL []\n" + "a: 1\n".repeat(50), 2);
        editor.awaitStop();

        for (int step = 0; step < 40; step++) {
            editor.ask("next");
            editor.awaitStop();
        }

        List<String> arrived = editor.listArrivals().stream()
                .filter(each -> !each.contains("stackTrace")).collect(Lists.snapshot());
        assertThat(arrived.subList(arrived.indexOf("answer to next"), arrived.size()))
                .containsExactlyElementsOf(alternate("answer to next", "stopped", 40));
    }

    private static List<String> alternate(String first, String second, int times) {
        List<String> both = new ArrayList<>();
        for (int time = 0; time < times; time++) {
            both.add(first);
            both.add(second);
        }
        return both;
    }

    @Test
    @DisplayName("blocks, maps, objects and errors are opened, and what is in them is set")
    void partsAreOpenedAndSet() throws IOException {
        start("""
                REBOL []
                list: [1 [2 3] "four"]
                table: make map! ["one" 1 two 2]
                Person: make object! [Name: 'ann ages: [40]]
                failure: try [1 / 0]
                later: next list
                empty: []
                flag: true
                done: true
                """, 9);
        editor.awaitStop();
        List<Message> words = openScope(1, "Script");

        assertThat(find(words, "list").text("type")).contains("block!");
        assertThat(written(open(find(words, "list")))).containsExactly("1=1", "2=[2 3]", "3=" + quoted("four"));
        assertThat(written(open(find(words, "later"))).get(0)).isEqualTo("1=[2 3]");
        assertThat(written(open(find(words, "table")))).containsExactly(quoted("one") + "=1", "two=2");
        assertThat(written(open(find(words, "Person")))).containsExactly("Name=ann", "ages=[40]");
        assertThat(written(open(find(words, "failure")))).contains("id=zero-divide", "type=Math");
        assertThat(find(words, "empty").number("variablesReference")).hasValue(0);
        assertThat(find(words, "flag").text("value")).contains("#(true)");

        setPart(find(words, "list"), "1", "10 + 1");
        setPart(find(words, "table"), "two", "22");
        setPart(find(words, "Person"), "Name", "'bob");
        Message inner = find(open(find(words, "Person")), "ages");
        setPart(inner, "1", "41");

        assertThat(editor.evaluate("reduce [list/1 table/two Person/name Person/ages]"))
                .isEqualTo("[11 22 bob [41]]");
        assertThat(editor.refusalOf("setVariable", referTo(find(words, "list")).with("name", "1").with("value", "1 / 0")))
                .contains("divide by zero");
        assertThat(editor.refusalOf("setVariable", referTo(find(words, "list")).with("name", "9").with("value", "1")))
                .contains("no 9 here");
    }

    private void setPart(Message whole, String name, String source) {
        editor.ask("setVariable", referTo(whole).with("name", name).with("value", source));
    }

    @Test
    @DisplayName("a word is set in the scope it is listed in, and a protected one is refused")
    void wordsAreSet() throws IOException {
        start("""
                REBOL []
                n: 1
                kept: 2
                protect 'kept
                f: func [n] [
                    n
                ]
                f 3
                """, 6);
        editor.awaitStop();
        Message scopes = editor.ask("scopes", at(1));
        Message script = scopes.parts("scopes").get(1);

        Message set = editor.ask("setVariable", referTo(script).with("name", "n").with("value", "7 * 2"));

        assertThat(set.text("value")).contains("14");
        assertThat(editor.evaluate("n")).isEqualTo("3");
        assertThat(find(open(script), "n").text("value")).contains("14");
        assertThat(editor.refusalOf("setVariable", referTo(script).with("name", "kept").with("value", "1")))
                .contains("protected");
    }

    @Test
    @DisplayName("a long value is cut, and a long block is given a page at a time")
    void longValuesAreCut() throws IOException {
        start("""
                REBOL []
                long: append/dup copy "" "x" 5000
                many: collect [repeat i 3000 [keep i]]
                done: true
                """, 4);
        editor.awaitStop();
        List<Message> words = openScope(1, "Script");
        Message many = find(words, "many");

        assertThat(find(words, "long").text("value").orElseThrow()).hasSize(203).endsWith("...");
        assertThat(editor.evaluate("long")).hasSize(5002);
        assertThat(many.number("indexedVariables")).hasValue(3000);
        assertThat(written(editor.ask("variables", referTo(many).with("start", 2000).with("count", 2))
                .parts("variables"))).containsExactly("2001=2001", "2002=2002");
        assertThat(editor.ask("variables", referTo(many).with("start", 2999).with("count", 50))
                .parts("variables")).hasSize(1);
        assertThat(editor.ask("variables", referTo(many).with("start", 5000).with("count", 50))
                .parts("variables")).isEmpty();
        List<Message> unpaged = open(many);
        assertThat(unpaged).hasSize(1001);
        assertThat(unpaged.get(1000).text("value")).contains("2000 more");
    }

    @Test
    @DisplayName("pointing at a name shows what it holds and calls nothing")
    void pointingRunsNothing() throws IOException {
        start("""
                REBOL []
                calls: 0
                touch: does [calls: calls + 1]
                holder: make object! [press: :touch list: [5 6]]
                done: true
                """, 5);
        editor.awaitStop();

        assertThat(editor.ask("evaluate", evaluating("touch", "hover")).text("result").orElseThrow())
                .startsWith("make function!");
        assertThat(editor.ask("evaluate", evaluating("holder/press", "hover")).text("type")).contains("function!");
        assertThat(editor.ask("evaluate", evaluating("holder/list/2", "hover")).text("result")).contains("6");
        assertThat(editor.ask("evaluate", evaluating("calls:", "hover")).text("result")).contains("0");
        assertThat(editor.refusalOf("evaluate", evaluating("touch touch", "hover"))).contains("only a word");
        assertThat(editor.refusalOf("evaluate", evaluating("holder/(touch)", "hover"))).contains("only a word");
        assertThat(editor.refusalOf("evaluate", evaluating("[", "hover"))).contains("only a word");
        assertThat(editor.refusalOf("evaluate", evaluating("nowhere", "hover"))).contains("no value");
        assertThat(editor.evaluate("calls")).isEqualTo("0");
        assertThat(editor.ask("evaluate", evaluating("touch", "watch")).text("result")).contains("1");
    }

    private static final String COUNTING_AS_IT_WAITS = """
            REBOL []
            count: 0
            forever [
                wait 0.01
                count: count + 1
            ]
            """;

    private static Message waitingFor(String source) {
        return Message.empty().with("expression", source);
    }

    @Test
    @DisplayName("a value is awaited while the script goes on, and is answered as soon as it is true")
    void aValueIsAwaited() throws IOException {
        start(COUNTING_AS_IT_WAITS);

        Message given = editor.ask("awaitValue", waitingFor("all [count > 20 reduce [count > 20 {counted}]]"));

        assertThat(given.text("result")).contains("[#(true) " + quoted("counted") + "]");
        assertThat(editor.listArrivals()).doesNotContain("stopped", "continued");
    }

    @Test
    @DisplayName("an awaited value whose code fails is refused with the error, and the script goes on")
    void anAwaitedValueFails() throws IOException {
        start(COUNTING_AS_IT_WAITS);

        assertThat(editor.refusalOf("awaitValue", waitingFor("1 / 0"))).contains("zero");
        assertThat(editor.ask("awaitValue", waitingFor("count > 2")).text("result")).contains("#(true)");
        assertThat(editor.listArrivals()).doesNotContain("stopped");
    }

    @Test
    @DisplayName("a second awaited value takes the place of the first, and the end of the script refuses the last")
    void anotherValueIsAwaited() throws IOException {
        start("""
                REBOL []
                may-end: false
                until [
                    wait 0.01
                    may-end
                ]
                """);

        CompletableFuture<Message> first = editor.send("awaitValue", waitingFor("false"));
        CompletableFuture<Message> second = editor.send("awaitValue", waitingFor("may-end: true false"));

        assertThat(first.join().text("message")).contains("another value is awaited in its place");
        assertThat(editor.awaitEnd()).isZero();
        assertThat(second.join().isSet("success")).isFalse();
    }

    @Test
    @DisplayName("a breakpoint still stops a script that a value is awaited from, and the value comes after it goes on")
    void aBreakpointStopsWhileAwaiting() throws IOException {
        start("""
                REBOL []
                count: 0
                wait 0.05
                count: 5
                forever [wait 0.01]
                """, 4);
        CompletableFuture<Message> awaited = editor.send("awaitValue", waitingFor("count = 5"));

        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:4");
        assertThat(awaited).isNotDone();
        editor.ask("continue");

        assertThat(awaited.join().part("body").text("result")).contains("#(true)");
    }

    @Test
    @DisplayName("an evaluation that never ends is halted by a pause and by going on")
    void anEndlessEvaluationIsHalted() throws IOException {
        start("REBOL []\na: 1\nb: 2\n", 3);
        editor.awaitStop();

        CompletableFuture<Message> endless = editor.send("evaluate", evaluating("a: 2 prin 'begun forever []", "repl"));
        app.awaitPrinted("begun");
        editor.ask("pause");
        assertThat(endless.join().text("message")).contains("halted");
        assertThat(editor.evaluate("a")).isEqualTo("2");

        CompletableFuture<Message> another = editor.send("evaluate", evaluating("prin 'again forever []", "repl"));
        app.awaitPrinted("again");
        editor.ask("continue");
        assertThat(another.join().isSet("success")).isFalse();
        assertThat(editor.awaitEnd()).isZero();
    }

    @Test
    @DisplayName("lines are counted from nought for an editor that counts so")
    void linesFromNought() throws IOException {
        String path = write(SHOP);
        editor.ask("initialize", Message.empty().with("linesStartAt1", false));
        editor.launch("main.reb", folder.toString());
        assertThat(editor.setBreakpoints(path, 8)).isEqualTo("8");
        editor.ask("configurationDone");

        assertThat(editor.awaitStop()).isEqualTo("breakpoint add-one:8 main.reb:12");
    }

    @Test
    @DisplayName("a breakpoint without code to stand on is given back with the reason")
    void breakpointsThatCannotStand() throws IOException {
        String path = write("REBOL []\n; first\na: 1\n; last\n");
        editor.initialize();
        editor.launch("main.reb", folder.toString());

        assertThat(editor.setBreakpoints(path, 2, 4)).isEqualTo("3, there is no code on this line or below it");
        assertThat(editor.setBreakpoints("/no/such/file.reb", 1)).isEqualTo("there is no /no/such/file.reb");
        assertThat(editor.refusalOf("setBreakpoints", Message.empty())).contains("names none");
    }

    @Test
    @DisplayName("a condition is asked and a message is printed to the console")
    void conditionsAndMessages() throws IOException {
        String path = write("""
                REBOL []
                repeat i 5 [
                    a: i
                ]
                """);
        editor.initialize();
        editor.launch("main.reb", folder.toString());
        editor.ask("setBreakpoints", Message.empty().with("source", Message.empty().with("path", path))
                .with("breakpoints", List.of(Message.empty()
                        .with("line", 3).with("condition", "i > 3").with("logMessage", "round {i}"))));
        editor.ask("configurationDone");

        assertThat(editor.awaitEnd()).isZero();
        assertThat(editor.everythingPrinted()).isEqualTo("round 4\nround 5\n");
    }

    @Test
    @DisplayName("an error nothing catches stops the script where it is raised, with its text")
    void errorsStopTheScript() throws IOException {
        String path = write("""
                REBOL []
                try [1 / 0]
                2 / 0
                """);
        editor.initialize();
        editor.launch("main.reb", folder.toString());
        editor.setBreakpoints(path);
        editor.ask("setExceptionBreakpoints", Message.empty().with("filters", List.of("uncaught")));
        editor.ask("configurationDone");

        Message stopped = editor.awaitEvent("stopped");
        assertThat(stopped.text("reason")).contains("exception");
        assertThat(stopped.text("text").orElseThrow()).contains("divide by zero");
        assertThat(editor.describeCalls()).isEqualTo("main.reb:3");
        editor.ask("continue");
        assertThat(editor.awaitEnd()).isEqualTo(1);
    }

    @Test
    @DisplayName("a script stops on entry when asked to, and one run without debugging does not stop")
    void entryAndNoDebugging() throws IOException {
        write("REBOL []\na: 1\nbreakpoint\n");
        editor.initialize();
        editor.ask("launch", Message.empty().with("program", "main.reb").with("stopOnEntry", true)
                .with("args", List.of("one", "two")).with("switches", List.of("--quiet")));
        editor.awaitEvent("initialized");
        editor.ask("configurationDone");

        assertThat(editor.awaitStop()).isEqualTo("entry main.reb:2");
        assertThat(app.asked).containsExactly("launch [one, two] [--quiet]");
        editor.ask("continue");
        assertThat(editor.awaitStop()).isEqualTo("breakpoint main.reb:3");
    }

    @Test
    @DisplayName("run without debugging, a script is not stopped by anything")
    void withoutDebugging() throws IOException {
        String path = write("REBOL []\na: 1\nbreakpoint\n");
        editor.initialize();
        editor.ask("launch", Message.empty().with("program", "main.reb").with("noDebug", true)
                .with("stopOnEntry", true));
        editor.awaitEvent("initialized");
        editor.setBreakpoints(path, 2);
        editor.ask("configurationDone");

        assertThat(editor.awaitEnd()).isZero();
    }

    @Test
    @DisplayName("what cannot be done is refused with the reason, and the session goes on")
    void refusals() throws IOException {
        editor.initialize();
        assertThat(editor.refusalOf("launch", Message.empty())).contains("program");
        assertThat(editor.refusalOf("launch", Message.empty().with("program", "gone.reb"))).contains("no gone.reb");
        assertThat(editor.refusalOf("goto", Message.empty())).contains("no goto");
        assertThat(editor.refusalOf("stackTrace", Message.empty())).contains("no script is being run");
        assertThat(editor.refusalOf("continue", Message.empty())).contains("not stopped");
        start("REBOL []\na: 1\n", 2);
        editor.awaitStop();
        assertThat(editor.refusalOf("scopes", at(5))).contains("no such call");
        assertThat(editor.refusalOf("variables", Message.empty().with("variablesReference", 99))).contains("gone on");
        assertThat(editor.refusalOf("evaluate", evaluating("nowhere", "repl"))).contains("nowhere has no value");
        assertThat(editor.evaluate("print 1")).isEqualTo("#(unset)");
    }

    @Test
    @DisplayName("without a call named, code is evaluated in the script itself")
    void withoutACallTheScriptIsAsked() throws IOException {
        start("""
                REBOL []
                n: 1
                f: func [n] [
                    n
                ]
                f 2
                """, 4);
        editor.awaitStop();

        assertThat(editor.ask("evaluate", Message.empty().with("expression", "n")).text("result")).contains("1");
    }

    @Test
    @DisplayName("an app that runs without its editor is left running, unless the editor asks for its end")
    void anAttachedAppIsLeft() throws IOException {
        app.endsWithItsEditor = false;
        String path = write("REBOL []\na: 1\nb: 2\n");
        editor.initialize();
        editor.attach();
        editor.setBreakpoints(path, 2);
        editor.ask("configurationDone");
        editor.awaitStop();
        editor.ask("restart");

        editor.leave(false);
        served.join();
        app.run.join();

        assertThat(app.asked).containsExactly("attach", "start again");
    }

    @Test
    @DisplayName("an editor that vanishes lets the script go")
    void anEditorVanishes() throws IOException {
        app.endsWithItsEditor = false;
        start("REBOL []\na: 1\nb: 2\n", 2);
        editor.awaitStop();

        editor.vanish();

        served.join();
        app.run.join();
        assertThat(app.asked).doesNotContain("end");
    }

    @Test
    @DisplayName("a script ended while it is stopped tells the editor that it has gone on")
    void aScriptEndedWhileStopped() throws IOException {
        start("REBOL []\na: 1\nb: 2\n", 2);
        editor.awaitStop();

        app.end();

        editor.awaitWentOn();
        editor.awaitEnd();
    }
}
