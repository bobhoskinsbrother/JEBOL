package dev.jebol.optional.mysql;

import dev.jebol.tls.TestCertificates;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class AMariadbInDocker implements AutoCloseable {

    static final String PASSWORD = "secret";

    private static final String IMAGE =
            "mariadb:11.8@sha256:2b25eed044d8a905fc485627cd479a424b44561ae5f5a39b63cc3e89edbb20d8";

    private static final int PATIENCE_SECONDS = 180;

    private static final int MILLISECONDS_BETWEEN_KNOCKS = 100;

    private static final int MILLISECONDS_FOR_AN_ANSWER = 5_000;

    private static final int GREETING_OF_VERSION_TEN = 10;

    private static final String SERVE_UNTIL_STDIN_ENDS = """
            printf '%s' "$SERVER_CERTIFICATE" > /tmp/server.crt
            printf '%s' "$SERVER_KEY" > /tmp/server.key
            chown mysql /tmp/server.crt /tmp/server.key
            docker-entrypoint.sh mariadbd --ssl-cert=/tmp/server.crt --ssl-key=/tmp/server.key &
            cat > /dev/null
            """;

    private final Process serving;

    private final int port;

    AMariadbInDocker() throws IOException, InterruptedException {
        port = findFreePort();
        ProcessBuilder docker = new ProcessBuilder("docker", "run", "--rm", "-i",
                "--name", "jebol-mariadb-" + UUID.randomUUID(), "--tmpfs", "/var/lib/mysql",
                "-p", "127.0.0.1:" + port + ":3306",
                "-e", "MARIADB_ROOT_PASSWORD", "-e", "MARIADB_DATABASE=shop",
                "-e", "SERVER_CERTIFICATE", "-e", "SERVER_KEY",
                IMAGE, "sh", "-c", SERVE_UNTIL_STDIN_ENDS)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        docker.environment().put("MARIADB_ROOT_PASSWORD", PASSWORD);
        docker.environment().put("SERVER_CERTIFICATE",
                readCertificate("localhost-rsa") + readCertificate("test-intermediate"));
        docker.environment().put("SERVER_KEY", readCertificate("localhost-rsa-key"));
        serving = docker.start();
        awaitReadiness();
    }

    int port() {
        return port;
    }

    private static String readCertificate(String name) throws IOException {
        try (InputStream pem = TestCertificates.class.getResourceAsStream("/dev/jebol/tls/" + name + ".pem")) {
            return new String(pem.readAllBytes(), StandardCharsets.US_ASCII);
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return free.getLocalPort();
        }
    }

    private void awaitReadiness() throws InterruptedException {
        long patienceEnds = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
        while (!greets()) {
            if (serving.waitFor(MILLISECONDS_BETWEEN_KNOCKS, TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("MariaDB ended before it was ready; is Docker running?");
            }
            if (System.nanoTime() > patienceEnds) {
                close();
                throw new IllegalStateException("MariaDB was not ready in " + PATIENCE_SECONDS + " seconds");
            }
        }
    }

    private boolean greets() {
        try (Socket knocking = new Socket(InetAddress.getLoopbackAddress(), port)) {
            knocking.setSoTimeout(MILLISECONDS_FOR_AN_ANSWER);
            byte[] greeting = knocking.getInputStream().readNBytes(5);
            return greeting.length == 5 && greeting[4] == GREETING_OF_VERSION_TEN;
        } catch (IOException notYet) {
            return false;
        }
    }

    @Override
    public void close() {
        try {
            serving.getOutputStream().close();
            if (!serving.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("MariaDB did not stop");
            }
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }
}
