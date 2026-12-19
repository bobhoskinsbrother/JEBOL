package org.jebol.extension.postgres;

import org.jebol.application.TestThreads;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class PostgresServer implements ExtensionContext.Store.CloseableResource {

    public static final String USER = "postgres";

    public static final String PASSWORD = "password";

    private static final String IMAGE =
            "postgres:18.7@sha256:5bf055c7e002b432aea71501b03b09c53097f68e4456a87529efb48637fae579";

    private static final int PATIENCE_SECONDS = 180;

    private static final int DOWNLOAD_PATIENCE_SECONDS = 900;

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

    private final String container = "jebol-postgres-" + UUID.randomUUID();

    private final List<String> log = new ArrayList<>();

    private final Process serving;

    private final int port;

    public PostgresServer() {
        fetchMissingImage();
        try {
            ProcessBuilder docker = new ProcessBuilder("docker", "run", "--rm", "-i", "--name", container,
                    "--tmpfs", "/var/lib/postgresql", "-p", "127.0.0.1::5432",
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
        waitUntilReady();
        port = readPublishedPort();
    }

    private static void fetchMissingImage() {
        if (runDocker("image", "inspect", IMAGE).exitCode() == 0) {
            return;
        }
        Outcome pulled = runDocker("pull", "-q", IMAGE);
        if (pulled.exitCode() != 0) {
            throw new IllegalStateException("the Postgres tests need a running Docker. On Linux"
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

    private void waitUntilReady() {
        CompletableFuture<Boolean> ready = new CompletableFuture<>();
        TestThreads.start(() -> followLog(ready));
        try {
            if (!ready.get(PATIENCE_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Postgres ended before it was ready: " + readLog());
            }
        } catch (TimeoutException slow) {
            serving.destroy();
            throw new IllegalStateException("Postgres was not ready in time: " + readLog(), slow);
        } catch (ExecutionException failed) {
            throw new IllegalStateException(failed);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(stopped);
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

    private synchronized String readLog() {
        return String.join("\n", log);
    }

    private int readPublishedPort() {
        String published = runDocker("port", container, "5432/tcp").output().strip();
        return Integer.parseInt(published.substring(published.lastIndexOf(':') + 1));
    }

    private static String readCertificate(String name) {
        try (InputStream pem = TestCertificates.class.getResourceAsStream("/org/jebol/tls/" + name + ".pem")) {
            return new String(pem.readAllBytes(), StandardCharsets.US_ASCII);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
