package dev.jebol.adapter.cli;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(60)
class AScriptComesFromThisMachineInTheClearEndToEndTest {

    private static final Map<String, String> SERVED = Map.of(
            "/app/main.reb", "Rebol []\nprint system/options/script\ndo %part.reb\n",
            "/app/part.reb", "Rebol []\nprint {the part}\n");

    @TempDir
    Path directory;

    private final List<String> asked = new CopyOnWriteArrayList<>();
    private HttpServer server;

    private record Ran(int exitStatus, String printed, String reported) {
    }

    @BeforeEach
    void serve() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            asked.add(path);
            byte[] body = SERVED.getOrDefault(path, "").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(body.length == 0 ? 404 : 200, body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private Ran run(String script) {
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        ByteArrayOutputStream reported = new ByteArrayOutputStream();
        int status = Repl.runCommandLine(new String[] {Repl.DATA_SWITCH, directory.toString(), script},
                new PrintStream(printed, true, StandardCharsets.UTF_8),
                new PrintStream(reported, true, StandardCharsets.UTF_8),
                directory.toString());
        return new Ran(status, printed.toString(StandardCharsets.UTF_8), reported.toString(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("a script this machine serves over http runs, with the files beside it")
    void runsAScriptThisMachineServes() {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/app/main.reb";

        assertThat(run(url)).isEqualTo(new Ran(0, url + "\nthe part\n", ""));
        assertThat(asked).containsExactly("/app/main.reb", "/app/part.reb");
    }

    @Test
    @DisplayName("one another machine would serve over http is refused, saying https is needed, and nothing is asked")
    void refusesAnotherMachines() {
        assertThatThrownBy(() -> run("http://127.0.0.1.example.test:" + server.getAddress().getPort() + "/app/main.reb"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("https");
        assertThat(asked).isEmpty();
    }
}
