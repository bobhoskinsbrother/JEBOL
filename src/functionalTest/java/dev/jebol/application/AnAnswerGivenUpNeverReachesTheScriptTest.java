package dev.jebol.application;

import dev.jebol.domain.host.ClipboardPort;
import dev.jebol.domain.host.ConsoleKey;
import dev.jebol.domain.host.ConsolePort;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.WindowPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class AnAnswerGivenUpNeverReachesTheScriptTest {

    private static final String ANSWER = "never typed";

    private final List<String> printed = new CopyOnWriteArrayList<>();
    private Consumer<Interpreter> whileWaiting = interpreter -> {
    };
    private Interpreter interpreter;

    private final class OutputKept implements OutputPort {

        @Override
        public void write(String text) {
            printed.add(text);
        }

        @Override
        public void writeError(String text) {
            printed.add(text);
        }
    }

    private final class WaitingConsole implements ConsolePort {

        @Override
        public String readLine() {
            whileWaiting.accept(interpreter);
            return ANSWER;
        }

        @Override
        public String readHiddenLine() {
            return readLine();
        }

        @Override
        public Optional<ConsoleKey> readKey() {
            whileWaiting.accept(interpreter);
            return Optional.of(new ConsoleKey('n', 0, false, false, false));
        }
    }

    private final class WaitingWindows implements WindowPort {

        @Override
        public boolean browse(String target) {
            return true;
        }

        @Override
        public List<String> chooseFiles(boolean forSaving, boolean allowingMany, Optional<String> suggestedName,
                                        Optional<String> title, List<String> filterPairs) {
            whileWaiting.accept(interpreter);
            return List.of("/never/chosen");
        }

        @Override
        public Optional<String> chooseDirectory(Optional<String> startingAt, Optional<String> title) {
            whileWaiting.accept(interpreter);
            return Optional.of("/never/chosen/");
        }

        @Override
        public Optional<int[]> chooseColour(Optional<int[]> suggested) {
            whileWaiting.accept(interpreter);
            return Optional.of(new int[] {1, 2, 3});
        }

        @Override
        public Optional<String> askForPassword() {
            whileWaiting.accept(interpreter);
            return Optional.of(ANSWER);
        }
    }

    private final class WaitingClipboard implements ClipboardPort {

        @Override
        public Optional<String> read() {
            whileWaiting.accept(interpreter);
            return Optional.of(ANSWER);
        }

        @Override
        public boolean write(String text) {
            whileWaiting.accept(interpreter);
            return true;
        }
    }

    private ScriptOutcome run(String waiting) {
        Bounds bounds = Bounds.standard()
                .grant(HostService.CONSOLE).grant(HostService.WINDOWS).grant(HostService.CLIPBOARD);
        interpreter = Interpreter.createOn(AnInterpreter.standardPorts()
                .withConsole(new WaitingConsole())
                .withWindows(new WaitingWindows())
                .withClipboard(new WaitingClipboard()), new OutputKept(), bounds);
        return interpreter.run("answer: " + waiting + " print {it went on} true");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "input",
            "ask/hide {Password: }",
            "read-key",
            "request-file",
            "request-file/multi",
            "request-dir",
            "request-password",
            "read clipboard://",
            "write clipboard:// {copied}",
    })
    @DisplayName("a wait that ends because the host closed the interpreter, or asked its run to stop, ends the run there")
    void endsTheRunThere(String waiting) {
        assertThat(run(waiting).conclusion()).isEqualTo(Conclusion.PRODUCED_VALUE);
        assertThat(String.join("", printed)).contains("it went on");

        printed.clear();
        whileWaiting = Interpreter::close;
        assertThat(run(waiting).conclusion()).isEqualTo(Conclusion.CANCELLED);
        assertThat(String.join("", printed)).doesNotContain("it went on");

        whileWaiting = Interpreter::cancel;
        assertThat(run(waiting).conclusion()).isEqualTo(Conclusion.CANCELLED);
        assertThat(String.join("", printed)).doesNotContain("it went on");
    }
}
