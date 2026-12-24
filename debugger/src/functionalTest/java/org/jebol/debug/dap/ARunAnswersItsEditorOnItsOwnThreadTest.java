package org.jebol.debug.dap;

import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.PlatformUnderTest;
import org.jebol.debug.Debugger;
import org.jebol.debug.EditorsMessages;
import org.jebol.debug.SourceFiles;
import org.jebol.domain.value.Lists;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(20)
class ARunAnswersItsEditorOnItsOwnThreadTest {

    private static final String FILE = "/main.reb";
    private static final int VALUES_BEFORE_A_MESSAGE_ARRIVES = 500;

    private final List<String> heard = new ArrayList<>();
    private final EditorOnTheSameThread editor = new EditorOnTheSameThread();
    private final Debugger debugger = new Debugger(new OneFile(), editor);
    private final DapSession session = new DapSession(this::note, debugger, new OneFile(), new AppAlreadyRunning());
    private final StringBuilder printed = new StringBuilder();
    private String source = "";
    private Interpreter interpreter;

    private static final class EditorOnTheSameThread implements EditorsMessages {

        private final Deque<Runnable> whileHeld = new ArrayDeque<>();
        private final Deque<Runnable> whileRunning = new ArrayDeque<>();
        private int valuesSinceLast;

        @Override
        public void awaitNext() {
            whileHeld.remove().run();
        }

        @Override
        public void takeArrived() {
            if (!whileRunning.isEmpty() && ++valuesSinceLast > VALUES_BEFORE_A_MESSAGE_ARRIVES) {
                valuesSinceLast = 0;
                whileRunning.remove().run();
            }
        }
    }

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

    private static final class AppAlreadyRunning implements DebuggedApp {

        @Override
        public void launch(Launch asked) {
            throw new IllegalArgumentException("it runs already");
        }

        @Override
        public void attach() {
        }

        @Override
        public void begin() {
        }

        @Override
        public void startAgain() {
        }

        @Override
        public void end() {
        }

        @Override
        public boolean endsWithItsEditor() {
            return false;
        }
    }

    @BeforeEach
    void open() {
        interpreter = Interpreter.createOn(PlatformUnderTest.current().ports(), printed::append,
                Bounds.standard().withoutTimeLimit());
    }

    @AfterEach
    void close() {
        interpreter.close();
    }

    private void note(String sent) {
        Message message = Message.read(sent);
        if (message.text("type").equals(Optional.of("event"))) {
            heard.add(message.text("event").orElseThrow() + message.part("body").text("reason")
                    .map(why -> " " + why).orElse(""));
            return;
        }
        String command = message.text("command").orElseThrow();
        if (!message.isSet("success")) {
            heard.add(command + " refused: " + message.text("message").orElseThrow());
        } else if (command.equals("evaluate")) {
            heard.add("evaluate " + message.part("body").text("result").orElseThrow());
        } else if (command.equals("stackTrace")) {
            heard.add("line " + message.part("body").parts("stackFrames").get(0).number("line").orElseThrow());
        }
    }

    private Runnable asks(String command, Message arguments) {
        return () -> session.take(Message.empty().with("type", "request").with("seq", 1)
                .with("command", command).with("arguments", arguments).write());
    }

    private Runnable asks(String command) {
        return asks(command, Message.empty());
    }

    private Runnable evaluates(String code) {
        return asks("evaluate", Message.empty().with("expression", code).with("frameId", 1).with("context", "repl"));
    }

    private void run(String script, Integer... breakpoints) {
        source = script;
        asks("initialize").run();
        asks("attach").run();
        asks("setBreakpoints", Message.empty()
                .with("source", Message.empty().with("path", FILE))
                .with("breakpoints", List.of(breakpoints).stream()
                        .map(line -> Message.empty().with("line", line)).collect(Lists.snapshot()))).run();
        asks("configurationDone").run();
        heard.clear();
        debugger.watch(interpreter);
        interpreter.runScript(source, FILE);
    }

    @Test
    @DisplayName("a held run takes its editor's messages one at a time, answers each and goes on when told to")
    void heldRunAnswers() {
        editor.whileHeld.addAll(List.of(asks("stackTrace"), evaluates("a"), evaluates("a: 7"),
                asks("next"), asks("stackTrace"), asks("continue")));

        run("""
                a: 1
                b: a + 1
                print a
                """, 2);

        assertThat(heard).containsExactly("stopped breakpoint", "line 2", "evaluate 1", "evaluate 7",
                "stopped step", "line 3");
        assertThat(printed.toString()).isEqualTo("7\n");
        assertThat(editor.whileHeld).isEmpty();
    }

    @Test
    @DisplayName("a run in a loop that never waits hears Pause, and a breakpoint set while it loops")
    void busyRunHears() {
        editor.whileRunning.add(asks("pause"));
        editor.whileHeld.addAll(List.of(evaluates("n > 0"), asks("continue")));
        editor.whileRunning.add(asks("setBreakpoints", Message.empty()
                .with("source", Message.empty().with("path", FILE))
                .with("breakpoints", List.of(Message.empty().with("line", 4)))));
        editor.whileHeld.addAll(List.of(asks("stackTrace"), evaluates("done: true"), asks("disconnect")));

        run("""
                n: 0
                done: false
                until [
                    n: n + 1
                    done
                ]
                print "ended"
                """);

        assertThat(heard).containsExactly("stopped pause", "evaluate #(true)",
                "stopped breakpoint", "line 4", "evaluate #(true)");
        assertThat(printed.toString()).isEqualTo("ended\n");
    }

    @Test
    @DisplayName("code evaluated in a held run that never ends is stopped by Pause, and the run is still held")
    void endlessEvaluationIsStopped() {
        editor.whileRunning.add(asks("pause"));
        editor.whileHeld.addAll(List.of(evaluates("forever [a: a + 1]"), evaluates("a > 1"), asks("continue")));

        run("""
                a: 1
                print "after"
                """, 2);

        assertThat(heard.get(0)).isEqualTo("stopped breakpoint");
        assertThat(heard.get(1)).startsWith("evaluate");
        assertThat(heard.subList(2, heard.size())).containsExactly("evaluate #(true)");
        assertThat(printed.toString()).isEqualTo("after\n");
    }

    @Test
    @DisplayName("an editor whose connection is lost while the run is held lets it go on")
    void lostEditorLetsGo() {
        editor.whileHeld.add(session::end);

        run("""
                a: 1
                print a
                """, 2);

        assertThat(heard).containsExactly("stopped breakpoint");
        assertThat(printed.toString()).isEqualTo("1\n");
    }

    @Test
    @DisplayName("what is not a message of the protocol is refused by name and the run is not disturbed")
    void nonsenseIsRefused() {
        editor.whileHeld.add(() -> {
            try {
                session.take("GET / HTTP/1.1");
            } catch (IllegalArgumentException refused) {
                heard.add("refused");
            }
        });
        editor.whileHeld.add(asks("continue"));

        run("print 1", 1);

        assertThat(heard).containsExactly("stopped breakpoint", "refused");
        assertThat(printed.toString()).isEqualTo("1\n");
    }
}
