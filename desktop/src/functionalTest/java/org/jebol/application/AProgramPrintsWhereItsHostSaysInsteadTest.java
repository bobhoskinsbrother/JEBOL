package org.jebol.application;

import org.jebol.adapter.host.JavaProcess;
import org.jebol.adapter.host.ShownOutput;
import org.jebol.adapter.host.TerminalLending;
import org.jebol.adapter.host.TerminalLending.StreamsInstead;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.jebol.testing.TestTarget.DESKTOP_MAC;

@Timeout(60)
class AProgramPrintsWhereItsHostSaysInsteadTest {

    private static final class Shown extends ByteArrayOutputStream {

        @Override
        public synchronized void write(byte[] printed, int from, int length) {
            super.write(printed, from, length);
            notifyAll();
        }

        private synchronized void awaitText(String expected) throws InterruptedException {
            while (!text().equals(expected)) {
                wait();
            }
        }

        private String text() {
            return toString(StandardCharsets.UTF_8).replace("\r", "").strip();
        }
    }

    private final Shown output = new Shown();
    private final Shown errors = new Shown();

    private final StreamsInstead instead = new StreamsInstead(new ShownOutput(output), new ShownOutput(errors));

    @AfterEach
    void close() {
        instead.close();
    }

    private final TerminalLending elsewhere = new TerminalLending() {
        @Override
        public <T> T lendDuring(Supplier<T> program) {
            return program.get();
        }

        @Override
        public Optional<StreamsInstead> streamsInstead() {
            return Optional.of(instead);
        }
    };

    private String answerTo(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withProcesses(new JavaProcess(elsewhere)),
                OutputPort.discard(),
                Bounds.standard().grant(HostService.PROCESSES));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("all that a program waited for prints has arrived when it has ended, its errors apart")
    void showsWhatAProgramWaitedForPrints() {
        assertThat(answerTo("call/wait/shell {echo printed&& echo wrong 1>&2&& exit 3}")).isEqualTo("3");

        assertThat(output.text()).isEqualTo("printed");
        assertThat(errors.text()).isEqualTo("wrong");
    }

    @Test
    @DisplayName("a program that reads the host's input finds it at its end")
    void givesNoInput() {
        assertThat(answerTo("call/wait/shell {sort}")).isEqualTo("0");

        assertThat(output.text()).isEmpty();
    }

    @Test
    @DisplayName("what a program nobody waits for prints arrives too")
    void showsWhatAProgramLeftRunningPrints() throws InterruptedException {
        answerTo("call/shell {echo printed}");

        output.awaitText("printed");
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "the shell of Windows has no & that leaves a program running")
    @DisplayName("a program that a shell leaves running is not waited for, runs on, and is shown until it ends")
    void leavesRunningWhatAShellDoes(@TempDir Path directory) throws Exception {
        Path go = directory.resolve("go");
        String leaving = "{(until [ -e '" + go + "' ]; do sleep 0.05; done; echo late; echo later) & echo now}";

        assertThat(answerTo("call/wait/shell " + leaving)).isEqualTo("0");
        assertThat(output.text()).isEqualTo("now");

        Files.createFile(go);
        output.awaitText("now\nlate\nlater");
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows has no seq to print a long run of numbers")
    @DisplayName("all of a long output has arrived in order when its program has ended, however often one is run")
    void showsLongOutput() {
        String expected = "";
        for (int last : List.of(1, 7, 9_000, 20_000, 3, 50_000)) {
            answerTo("call/wait/shell {seq 1 " + last + "}");
            expected += IntStream.rangeClosed(1, last).mapToObj(number -> number + "\n").collect(Collectors.joining());

            assertThat(output.text() + "\n").isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("what a script captures is still its own")
    void leavesWhatIsCaptured() {
        assertThat(answerTo("out: copy {} call/wait/shell/output {echo printed} out trim out"))
                .contains("printed");

        assertThat(output.text()).isEmpty();
    }
}
