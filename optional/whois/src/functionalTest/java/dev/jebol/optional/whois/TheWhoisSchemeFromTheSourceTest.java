package dev.jebol.optional.whois;

import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.TestThreads;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.tls.Ipv4Loopback;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheWhoisSchemeFromTheSourceTest {

    private static final String LOOPBACK = "127.0.0.1";
    private static final String ANOTHER_NAME_FOR_LOOPBACK = "localhost";

    private final List<String> queries = new CopyOnWriteArrayList<>();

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

    private String answerFromServerSaying(String host, List<String> answers) throws IOException {
        try (ServerSocket server = new ServerSocket(0, answers.size(), Ipv4Loopback.address())) {
            TestThreads.start(() -> serveUntilClosed(server, answers));
            return answerTo(String.format("write whois://%s:%d {example.test}", host, server.getLocalPort()));
        }
    }

    private void serveUntilClosed(ServerSocket server, List<String> answers) {
        try {
            for (String answer : answers) {
                serveOne(server, answer);
            }
        } catch (IOException closed) {
            return;
        }
    }

    private void serveOne(ServerSocket server, String answer) throws IOException {
        try (Socket client = server.accept();
             BufferedReader asked = new BufferedReader(
                     new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII))) {
            queries.add(asked.readLine());
            client.getOutputStream().write(answer.getBytes(StandardCharsets.US_ASCII));
        }
    }

    @Test
    @DisplayName("the scheme is there from the start, on port 43")
    void schemeNeedsNoImport() {
        assertThat(answerTo("system/schemes/whois/spec/port")).isEqualTo("43");
    }

    @Test
    @DisplayName("writing a name to a server sends it on a line of its own and gives the server's answer")
    void writesQuery() throws IOException {
        assertThat(answerFromServerSaying(LOOPBACK, List.of("status: ACTIVE\n"))).contains("status: ACTIVE");
        assertThat(queries).containsExactly("example.test");
    }

    @Test
    @DisplayName("an answer that names another server is followed, and that server's answer is given")
    void followsReferral() throws IOException {
        assertThat(answerFromServerSaying(ANOTHER_NAME_FOR_LOOPBACK,
                List.of("\nrefer\nwhois: 127.0.0.1\n", "status: ACTIVE\n"))).contains("status: ACTIVE");
        assertThat(queries).containsExactly("example.test", "example.test");
    }

    @Test
    @DisplayName("servers that name each other without end are followed five times, and the last answer is given")
    void followsNoEndlessReferrals() throws IOException {
        List<String> endless = new ArrayList<>();
        for (int pair = 0; pair < 30; pair++) {
            endless.add("\nwhois: 127.0.0.1\n");
            endless.add("\nwhois: localhost\n");
        }

        assertThat(answerFromServerSaying(ANOTHER_NAME_FOR_LOOPBACK, endless)).contains("whois: localhost");
        assertThat(queries).hasSize(6);
    }

    @Test
    @DisplayName("a question that holds a line break is refused before it is sent")
    void refusesSecondLine() {
        assertThat(answerTo("""
                failure: try [write whois://127.0.0.1:1 "example.test^M^/evil"]
                failure/id""")).isEqualTo("invalid-arg");
    }
}
