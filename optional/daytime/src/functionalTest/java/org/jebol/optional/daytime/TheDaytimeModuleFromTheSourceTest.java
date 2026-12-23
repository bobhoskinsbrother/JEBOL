package org.jebol.optional.daytime;

import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.tls.Ipv4Loopback;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheDaytimeModuleFromTheSourceTest {

    private static String answerTo(String source) {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withNetwork(AnInterpreter.socket()),
                OutputPort.discard(),
                AnInterpreter.stretchForThePlatform(Bounds.standard()
                        .withTimeLimit(Duration.ofSeconds(30))
                        .grant(HostService.NETWORK)
                        .grant(HostService.CLOCK)));
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String answerFromServerSaying(String line) throws IOException {
        try (ServerSocket server = new ServerSocket(0, 1, Ipv4Loopback.address())) {
            Thread serving = new Thread(() -> sendTo(server, line), "daytime-server");
            serving.setDaemon(true);
            serving.start();
            return answerTo("import 'daytime read daytime://127.0.0.1:" + server.getLocalPort());
        }
    }

    @Test
    @DisplayName("its connection is closed once it is read")
    void closesItsConnection() throws IOException {
        try (ServerSocket server = new ServerSocket(0, 1, Ipv4Loopback.address())) {
            Thread serving = new Thread(() -> sendTo(server, "Tuesday\r\n"), "daytime-server");
            serving.setDaemon(true);
            serving.start();

            assertThat(answerTo(String.format("""
                    import 'daytime
                    clock: open daytime://127.0.0.1:%d
                    connection: clock/extra
                    read clock
                    reduce [open? connection none? clock/extra]""", server.getLocalPort())))
                    .isEqualTo("[#(false) #(true)]");
        }
    }

    private static void sendTo(ServerSocket server, String line) {
        try (Socket client = server.accept()) {
            client.getOutputStream().write(line.getBytes(StandardCharsets.US_ASCII));
        } catch (IOException unanswered) {
            throw new UncheckedIOException(unanswered);
        }
    }

    @Test
    @DisplayName("the scheme appears once the module is imported, on port 13")
    void schemeWaitsForImport() {
        assertThat(answerTo("""
                before: none? find words-of system/schemes 'daytime
                import 'daytime
                reduce [before system/schemes/daytime/spec/port]""")).isEqualTo("[#(true) 13]");
    }

    @Test
    @DisplayName("reading a NIST server gives the day number, the date and the four figures after it")
    void readsNistLine() throws IOException {
        assertThat(answerFromServerSaying("\n61396 26-12-22 10:20:30 00 0 0 123.4 UTC(NIST) * \n"))
                .isEqualTo("[61396 22-Dec-2026/10:20:30 0 0 0 123.4]");
    }

    @Test
    @DisplayName("a line in any other form gives none")
    void otherLineIsNone() throws IOException {
        assertThat(answerFromServerSaying("Tuesday\r\n")).isEqualTo("_");
    }
}
