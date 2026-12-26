package dev.jebol.adapter.cli;

import dev.jebol.testing.RunsOn;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static dev.jebol.testing.TestTarget.DESKTOP_LINUX;
import static dev.jebol.testing.TestTarget.DESKTOP_MAC;

@Timeout(120)
@RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "a shell's ulimit sets how many files a program may open")
class AServerOutOfFileHandlesCarriesOnEndToEndTest {

    private static final int FILES_ALLOWED = 120;
    private static final int LONGEST_WAIT_FOR_A_GREETING = 5_000;
    private static final int LONGEST_WAIT_ONCE_THE_OTHERS_LEFT = 30_000;

    private static final String GREETING_SERVER = """
            Rebol []
            server: open tcp://:%d
            server/awake: func [event /local client] [
                if event/type = 'accept [
                    client: first event/port
                    client/awake: func [event] [
                        if find [close error] event/type [close event/port]
                        if event/type = 'wrote [read event/port]
                        false
                    ]
                    write client to binary! "!"
                ]
                false
            ]
            print "ready"
            wait server""";

    @TempDir
    Path directory;

    private final List<Socket> clients = new ArrayList<>();

    private static int findFreePort() throws IOException {
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return free.getLocalPort();
        }
    }

    private Process startServer(int port) throws IOException {
        Path script = Files.writeString(directory.resolve("server.r3"), GREETING_SERVER.formatted(port));
        return new ProcessBuilder("sh", "-c", "ulimit -n " + FILES_ALLOWED + "; exec \"$@\"", "sh",
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-jar", System.getProperty("jebol.fullJar"), "-qs", script.toString())
                .redirectErrorStream(true).start();
    }

    private boolean isGreeted(int port, int longestWait) throws IOException {
        Socket client = new Socket();
        clients.add(client);
        client.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), longestWait);
        client.setSoTimeout(longestWait);
        try {
            return client.getInputStream().read() == '!';
        } catch (SocketTimeoutException notGreeted) {
            return false;
        }
    }

    private void closeClients() throws IOException {
        for (Socket client : clients) {
            client.close();
        }
    }

    @Test
    @DisplayName("a server with no file handle left for its next client greets the next one after the others have gone")
    void greetsClientsAgain() throws Exception {
        int port = findFreePort();
        Process server = startServer(port);
        try (BufferedReader printed = server.inputReader()) {
            assertThat(printed.readLine()).isEqualTo("ready");
            while (isGreeted(port, LONGEST_WAIT_FOR_A_GREETING)) {
                assertThat(clients).hasSizeLessThan(FILES_ALLOWED);
            }
            assertThat(clients).hasSizeGreaterThan(1);
            closeClients();
            assertThat(isGreeted(port, LONGEST_WAIT_ONCE_THE_OTHERS_LEFT)).isTrue();
        } finally {
            closeClients();
            server.destroy();
        }
    }
}
