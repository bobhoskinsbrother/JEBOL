package dev.jebol.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class AnNginxInDocker implements AutoCloseable {

    private static final String IMAGE =
            "nginx:1.29-alpine@sha256:5616878291a2eed594aee8db4dade5878cf7edcb475e59193904b198d9b830de";

    private static final int PATIENCE_SECONDS = 120;

    private static final int MILLISECONDS_BETWEEN_KNOCKS = 100;

    private static final int MILLISECONDS_FOR_AN_ANSWER = 5_000;

    private static final String SERVE_UNTIL_STDIN_ENDS = """
            printf '%s' "$NGINX_CONFIG" > /etc/nginx/nginx.conf
            nginx -g 'daemon off;' &
            cat > /dev/null
            """;

    private static final String ONE_CONNECTION_SHARED_BY_EVERY_CLIENT = """
            worker_processes 1;
            events { worker_connections 64; }
            http {
                upstream behind { server %s:%d; keepalive 1; }
                server {
                    listen 80;
                    location = /ready { return 200 ready; }
                    location / {
                        proxy_pass http://behind;
                        proxy_http_version 1.1;
                        proxy_set_header Connection "";
                    }
                }
            }
            """;

    private final Process serving;

    private final int port;

    AnNginxInDocker(String serverAddress, int serverPort) throws IOException, InterruptedException {
        port = findFreePort();
        ProcessBuilder docker = new ProcessBuilder("docker", "run", "--rm", "-i",
                "--name", "jebol-nginx-" + UUID.randomUUID(), "-p", "127.0.0.1:" + port + ":80",
                "-e", "NGINX_CONFIG", IMAGE, "sh", "-c", SERVE_UNTIL_STDIN_ENDS)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        docker.environment().put("NGINX_CONFIG",
                String.format(ONE_CONNECTION_SHARED_BY_EVERY_CLIENT, serverAddress, serverPort));
        serving = docker.start();
        awaitReadiness();
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket free = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return free.getLocalPort();
        }
    }

    private void awaitReadiness() throws InterruptedException {
        long patienceEnds = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);
        while (!isReady()) {
            if (serving.waitFor(MILLISECONDS_BETWEEN_KNOCKS, TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("nginx ended before it was ready; is Docker running?");
            }
            if (System.nanoTime() > patienceEnds) {
                close();
                throw new IllegalStateException("nginx was not ready in " + PATIENCE_SECONDS + " seconds");
            }
        }
    }

    private boolean isReady() {
        try {
            return ask("GET /ready HTTP/1.1\r\nHost: here\r\nConnection: close\r\n\r\n").endsWith("ready");
        } catch (IOException notYet) {
            return false;
        }
    }

    String ask(String request) throws IOException {
        try (Socket client = new Socket(InetAddress.getLoopbackAddress(), port)) {
            client.setSoTimeout(MILLISECONDS_FOR_AN_ANSWER);
            client.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            client.getInputStream().transferTo(answer);
            return answer.toString(StandardCharsets.ISO_8859_1);
        }
    }

    @Override
    public void close() {
        try {
            serving.getOutputStream().close();
            if (!serving.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("nginx did not stop");
            }
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }
}
