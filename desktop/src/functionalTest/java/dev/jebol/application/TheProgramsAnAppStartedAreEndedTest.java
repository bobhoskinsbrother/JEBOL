package dev.jebol.application;

import dev.jebol.adapter.host.JavaProcess;
import dev.jebol.adapter.host.StartedPrograms;
import dev.jebol.adapter.host.TerminalLending;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheProgramsAnAppStartedAreEndedTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final String IN_ORDER = "in-order";
    private static final String REFUSING = "refusing";
    private static final String STARTS_ANOTHER = "starts-another";
    private static final String ALONE = "alone";

    private final StartedPrograms programs = new StartedPrograms();
    private final List<ProcessHandle> seen = new ArrayList<>();
    private ServerSocket hearing;

    @BeforeEach
    void hear() throws IOException {
        hearing = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
    }

    @AfterEach
    void stop() throws IOException {
        seen.forEach(ProcessHandle::destroyForcibly);
        hearing.close();
    }

    private void call(String howItEnds, String whatItStarts) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withProcesses(new JavaProcess(TerminalLending.none(), programs)),
                OutputPort.discard(), Bounds.standard().grant(HostService.PROCESSES));
        String source = "call [{%s} {-cp} {%s} {%s} {%d} {%s} {%s}]".formatted(JAVA,
                System.getProperty("java.class.path"), AProgramThatStays.class.getName(),
                hearing.getLocalPort(), howItEnds, whatItStarts);
        interpreter.defineNewWordsIn(source);
        interpreter.run(source);
    }

    private ProcessHandle hearProgram() throws IOException {
        try (Socket from = hearing.accept();
             BufferedReader said = new BufferedReader(new InputStreamReader(from.getInputStream()))) {
            ProcessHandle program = ProcessHandle.of(Long.parseLong(said.readLine())).orElseThrow();
            seen.add(program);
            return program;
        }
    }

    @Test
    @DisplayName("a program started with call is ended, and so is the one it started")
    void endsWhatTheProgramStarted() throws IOException {
        call(IN_ORDER, STARTS_ANOTHER);
        ProcessHandle one = hearProgram();
        ProcessHandle other = hearProgram();

        programs.endAll();

        assertThat(one.isAlive()).isFalse();
        assertThat(other.isAlive()).isFalse();
    }

    @Test
    @DisplayName("a program that does not end when it is asked to is made to")
    void endsAProgramThatRefuses() throws IOException {
        call(REFUSING, ALONE);
        ProcessHandle refusing = hearProgram();

        programs.endAll();

        assertThat(refusing.isAlive()).isFalse();
    }

    @Test
    @DisplayName("with no program running there is nothing to end, and one that is started later is ended")
    void endsNothingWhenNothingRuns() throws IOException {
        programs.endAll();
        call(IN_ORDER, ALONE);
        ProcessHandle later = hearProgram();
        assertThat(later.isAlive()).isTrue();

        programs.endAll();
        programs.endAll();

        assertThat(later.isAlive()).isFalse();
    }

    static final class AProgramThatStays {

        private AProgramThatStays() {
        }

        public static void main(String[] arguments) throws IOException, InterruptedException {
            CountDownLatch never = new CountDownLatch(1);
            if (arguments[1].equals(REFUSING)) {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> awaitForever(never)));
            }
            if (arguments[2].equals(STARTS_ANOTHER)) {
                new ProcessBuilder(JAVA, "-cp", System.getProperty("java.class.path"),
                        AProgramThatStays.class.getName(), arguments[0], arguments[1], ALONE).inheritIO().start();
            }
            try (Socket telling = new Socket(InetAddress.getLoopbackAddress(), Integer.parseInt(arguments[0]))) {
                telling.getOutputStream().write((ProcessHandle.current().pid() + "\n").getBytes());
            }
            never.await();
        }

        private static void awaitForever(CountDownLatch never) {
            try {
                never.await();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
