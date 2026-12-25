package org.jebol.application;

import org.jebol.adapter.host.JavaProcess;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.testing.RunsOn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jebol.testing.TestTarget.DESKTOP_LINUX;
import static org.jebol.testing.TestTarget.DESKTOP_MAC;
import static org.jebol.testing.TestTarget.DESKTOP_WINDOWS;

@Timeout(30)
class AProcessIsSentTheSignalNamedFromTheSourceTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final int HANG_UP = 1;
    private static final int KILL = 9;

    private Process program;

    @BeforeEach
    void start() throws IOException {
        program = new ProcessBuilder(JAVA, "-cp", System.getProperty("java.class.path"),
                AProgramThatSaysWhenItEnds.class.getName()).start();
        assertThat(program.inputReader().readLine()).isEqualTo("ready");
    }

    @AfterEach
    void stop() {
        program.destroyForcibly().onExit().join();
    }

    private String send(int signal) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withProcesses(new JavaProcess()),
                OutputPort.discard(), Bounds.standard().grant(HostService.PROCESSES));
        String source = "either error? e: try [access-os/set 'pid [%d %d]] [e/id] [e]".formatted(program.pid(), signal);
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows has no signals but the two that end a program")
    @DisplayName("signal 0 asks whether the program runs, and leaves it running")
    void zeroOnlyAsks() throws IOException {
        assertThat(send(0)).isEqualTo("#(true)");

        program.outputWriter().append("still there?\n").flush();
        assertThat(program.inputReader().readLine()).isEqualTo("still there");
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows has no signals but the two that end a program")
    @DisplayName("a hang-up is sent as itself, so a program that ends in order on one does")
    void aHangUpArrivesAsItself() throws IOException {
        assertThat(send(HANG_UP)).isEqualTo("#(true)");

        assertThat(program.inputReader().readLine()).isEqualTo("ending in order");
        assertThat(program.onExit().join().exitValue()).isEqualTo(128 + HANG_UP);
    }

    @Test
    @RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "Windows has no signals but the two that end a program")
    @DisplayName("a number that is no signal is invalid-arg")
    void refusesANumberThatIsNoSignal() {
        assertThat(send(999)).isEqualTo("invalid-arg");
        assertThat(program.isAlive()).isTrue();
    }

    @Test
    @RunsOn(value = DESKTOP_WINDOWS, because = "only Windows has no signals but the two that end a program")
    @DisplayName("on Windows a signal that ends nothing is not-here, and the program runs on")
    void windowsHasTwo() {
        assertThat(send(0)).isEqualTo("not-here");
        assertThat(send(HANG_UP)).isEqualTo("not-here");
        assertThat(program.isAlive()).isTrue();
    }

    @Test
    @DisplayName("signal 9 ends it at once, on every system")
    void nineEndsIt() throws InterruptedException {
        assertThat(send(KILL)).isEqualTo("#(true)");

        assertThat(program.waitFor()).isNotZero();
    }

    static final class AProgramThatSaysWhenItEnds {

        private AProgramThatSaysWhenItEnds() {
        }

        public static void main(String[] arguments) throws IOException {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("ending in order")));
            System.out.println("ready");
            BufferedReader asked = new BufferedReader(new InputStreamReader(System.in));
            for (String line = asked.readLine(); line != null; line = asked.readLine()) {
                System.out.println("still there");
            }
        }
    }
}
