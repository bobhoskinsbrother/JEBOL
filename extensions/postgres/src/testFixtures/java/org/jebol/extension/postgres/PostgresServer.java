package org.jebol.extension.postgres;

import org.jebol.application.TestThreads;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntSupplier;

public final class PostgresServer implements ExtensionContext.Store.CloseableResource {

    public static final String USER = "postgres";

    public static final String PASSWORD = "password";

    private static final String IMAGE =
            "postgres:18.7@sha256:5bf055c7e002b432aea71501b03b09c53097f68e4456a87529efb48637fae579";

    private static final int PATIENCE_SECONDS = 180;

    private static final int DOWNLOAD_PATIENCE_SECONDS = 900;

    private static final int ASKS_FOR_TLS = 80_877_103;

    private static final int OFFERS_TLS = 'S';

    private static final int MILLISECONDS_FOR_AN_ANSWER = 5_000;

    private static final int MILLISECONDS_BETWEEN_KNOCKS = 100;

    private static final String DATABASE_MADE = "PostgreSQL init process complete";

    private static final String READY = "database system is ready to accept connections";

    private static final String SERVE_UNTIL_STDIN_ENDS = """
            printf '%s' "$SERVER_CERTIFICATE" > /tmp/server.crt
            printf '%s' "$SERVER_KEY" > /tmp/server.key
            chown postgres /tmp/server.crt /tmp/server.key
            chmod 600 /tmp/server.key
            docker-entrypoint.sh postgres -c fsync=off -c ssl=on \
                -c ssl_cert_file=/tmp/server.crt -c ssl_key_file=/tmp/server.key 2>&1 &
            cat > /dev/null
            """;

    private static final List<String> PORT_IS_TAKEN = List.of("address already in use", "port is already allocated");

    private final List<String> log = new ArrayList<>();

    private String container;

    private Process serving;

    private int port;

    public PostgresServer() {
        this(PostgresServer::findFreePort);
    }

    PostgresServer(IntSupplier ports) {
        fetchMissingImage();
        do {
            start(nextFreePort(ports));
        } while (!awaitReadiness());
    }

    private static int nextFreePort(IntSupplier ports) {
        int offered = ports.getAsInt();
        while (!isFree(offered)) {
            offered = ports.getAsInt();
        }
        return offered;
    }

    private static boolean isFree(int port) {
        try (ServerSocket trying = new ServerSocket(port, 0, InetAddress.getLoopbackAddress())) {
            return trying.isBound();
        } catch (IOException taken) {
            return false;
        }
    }

    static int findFreePort() {
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return free.getLocalPort();
        } catch (IOException none) {
            throw new UncheckedIOException(none);
        }
    }

    private void start(int wantedPort) {
        port = wantedPort;
        container = "jebol-postgres-" + UUID.randomUUID();
        try {
            ProcessBuilder docker = new ProcessBuilder("docker", "run", "--rm", "-i", "--name", container,
                    "--tmpfs", "/var/lib/postgresql", "-p", "127.0.0.1:" + port + ":5432",
                    "-e", "POSTGRES_PASSWORD", "-e", "SERVER_CERTIFICATE", "-e", "SERVER_KEY",
                    IMAGE, "sh", "-s").redirectErrorStream(true);
            docker.environment().put("POSTGRES_PASSWORD", PASSWORD);
            docker.environment().put("SERVER_CERTIFICATE",
                    readCertificate("localhost-rsa") + readCertificate("test-intermediate"));
            docker.environment().put("SERVER_KEY", readCertificate("localhost-rsa-key"));
            serving = docker.start();
            serving.getOutputStream().write(SERVE_UNTIL_STDIN_ENDS.getBytes(StandardCharsets.UTF_8));
            serving.getOutputStream().flush();
        } catch (IOException unstarted) {
            throw new UncheckedIOException(unstarted);
        }
    }

    private static void fetchMissingImage() {
        if (runDocker("image", "inspect", IMAGE).exitCode() == 0) {
            return;
        }
        Outcome pulled = runDocker("pull", "-q", IMAGE);
        if (pulled.exitCode() != 0) {
            throw new IllegalStateException("the Postgres tests need a running Docker that `docker version` reaches. On Ubuntu"
                    + " scripts/setup-machine.sh installs one and `systemctl --user start docker` starts it: "
                    + pulled.output());
        }
    }

    private record Outcome(int exitCode, String output) {
    }

    private static Outcome runDocker(String... arguments) {
        List<String> command = new ArrayList<>(List.of("docker"));
        command.addAll(List.of(arguments));
        try {
            Process docker = new ProcessBuilder(command).redirectErrorStream(true).start();
            docker.getOutputStream().close();
            CompletableFuture<String> output = new CompletableFuture<>();
            TestThreads.start(() -> output.complete(readAll(docker)));
            if (!docker.waitFor(DOWNLOAD_PATIENCE_SECONDS, TimeUnit.SECONDS)) {
                docker.destroy();
                throw new IllegalStateException(command + " did not finish");
            }
            return new Outcome(docker.exitValue(), output.join());
        } catch (IOException unstarted) {
            throw new UncheckedIOException(unstarted);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(stopped);
        }
    }

    private static String readAll(Process process) {
        try {
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ended) {
            return ended.toString();
        }
    }

    public int port() {
        return port;
    }

    public String url() {
        return "postgres://" + USER + ":" + PASSWORD + "@localhost:" + port + "/postgres";
    }

    public String container() {
        return container;
    }

    @Override
    public void close() {
        try {
            serving.getOutputStream().close();
            if (!serving.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException(container + " did not stop");
            }
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean awaitReadiness() {
        CompletableFuture<Boolean> ready = new CompletableFuture<>();
        TestThreads.start(() -> followLog(ready));
        try {
            if (ready.get(PATIENCE_SECONDS, TimeUnit.SECONDS)) {
                awaitForwardedPort();
                return true;
            }
            String ended = takeLog();
            if (PORT_IS_TAKEN.stream().anyMatch(ended::contains)) {
                return false;
            }
            throw new IllegalStateException("Postgres ended before it was ready: " + ended);
        } catch (TimeoutException slow) {
            serving.destroy();
            throw new IllegalStateException("Postgres was not ready in time: " + takeLog(), slow);
        } catch (ExecutionException failed) {
            throw new IllegalStateException(failed);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(stopped);
        }
    }

    private void awaitForwardedPort() throws InterruptedException {
        long patienceEnds = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
        while (!answers(port)) {
            if (serving.waitFor(MILLISECONDS_BETWEEN_KNOCKS, TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("Postgres ended before its port answered: " + takeLog());
            }
            if (System.nanoTime() > patienceEnds) {
                serving.destroy();
                throw new IllegalStateException("Postgres is ready, but port " + port + " never answered");
            }
        }
    }

    static boolean answers(int port) {
        try (Socket knocking = new Socket(InetAddress.getLoopbackAddress(), port)) {
            knocking.setSoTimeout(MILLISECONDS_FOR_AN_ANSWER);
            knocking.getOutputStream().write(
                    ByteBuffer.allocate(Integer.BYTES * 2).putInt(Integer.BYTES * 2).putInt(ASKS_FOR_TLS).array());
            return knocking.getInputStream().read() == OFFERS_TLS;
        } catch (IOException notYet) {
            return false;
        }
    }

    private void followLog(CompletableFuture<Boolean> ready) {
        boolean databaseMade = false;
        try (BufferedReader lines = serving.inputReader(StandardCharsets.UTF_8)) {
            String line = lines.readLine();
            while (line != null) {
                remember(line);
                databaseMade |= line.contains(DATABASE_MADE);
                if (databaseMade && line.contains(READY)) {
                    ready.complete(true);
                }
                line = lines.readLine();
            }
        } catch (IOException ended) {
            remember(ended.toString());
        }
        ready.complete(false);
    }

    private synchronized void remember(String line) {
        log.add(line);
    }

    private synchronized String takeLog() {
        String taken = String.join("\n", log);
        log.clear();
        return taken;
    }

    private static String readCertificate(String name) {
        try (InputStream pem = TestCertificates.class.getResourceAsStream("/org/jebol/tls/" + name + ".pem")) {
            return new String(pem.readAllBytes(), StandardCharsets.US_ASCII);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
