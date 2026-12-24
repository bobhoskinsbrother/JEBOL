package org.jebol.android.fixtures;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

public final class StandInDevServer implements AutoCloseable {

    public static final String LIST = "/jebol-dev/files";

    private static final byte[] NOT_THERE =
            "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII);

    private final ServerSocket listening;
    private final Map<String, byte[]> answers = new ConcurrentHashMap<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final CountDownLatch wasAsked = new CountDownLatch(1);
    private volatile CountDownLatch mayAnswer = new CountDownLatch(0);

    public StandInDevServer() {
        try {
            listening = new ServerSocket(0, 5, InetAddress.getByAddress(new byte[] {127, 0, 0, 1}));
        } catch (IOException unopened) {
            throw new UncheckedIOException(unopened);
        }
        Thread serving = new Thread(this::serve, "stand-in-dev-server");
        serving.setDaemon(true);
        serving.start();
    }

    public int port() {
        return listening.getLocalPort();
    }

    public void giveApp(Map<String, String> files) {
        StringBuilder list = new StringBuilder();
        new TreeMap<>(files).forEach((name, text) -> {
            byte[] contents = text.getBytes(StandardCharsets.UTF_8);
            give("/" + name, contents);
            list.append(checksum(contents)).append(' ').append(name).append('\n');
        });
        give(LIST, list.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void give(String address, byte[] body) {
        answerWith(address, "HTTP/1.1 200 OK\r\nContent-Length: " + body.length + "\r\n\r\n", body);
    }

    public void answerWith(String address, String head, byte[] body) {
        ByteArrayOutputStream answer = new ByteArrayOutputStream();
        answer.writeBytes(head.getBytes(StandardCharsets.US_ASCII));
        answer.writeBytes(body);
        answers.put(address, answer.toByteArray());
    }

    public void holdAnswers() {
        mayAnswer = new CountDownLatch(1);
    }

    public void releaseAnswers() {
        mayAnswer.countDown();
    }

    public void awaitFirstAsking() throws InterruptedException {
        wasAsked.await();
    }

    public List<String> asked() {
        return List.copyOf(asked);
    }

    public void forgetAsked() {
        asked.clear();
    }

    public static String checksum(byte[] contents) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte each : MessageDigest.getInstance("SHA-256").digest(contents)) {
                hex.append(Character.forDigit(each >> 4 & 15, 16)).append(Character.forDigit(each & 15, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private void serve() {
        while (!listening.isClosed()) {
            try (Socket client = listening.accept()) {
                answer(client);
            } catch (IOException ended) {
                asked.add("ended");
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void answer(Socket client) throws IOException, InterruptedException {
        BufferedReader request = new BufferedReader(
                new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
        String address = request.readLine().split(" ")[1];
        asked.add(address);
        for (String line = request.readLine(); !line.isEmpty(); line = request.readLine()) {
            if (line.startsWith("Host: ")) {
                asked.add(line);
            }
        }
        wasAsked.countDown();
        mayAnswer.await();
        OutputStream answer = client.getOutputStream();
        answer.write(answers.getOrDefault(address, NOT_THERE));
        answer.flush();
    }

    @Override
    public void close() {
        releaseAnswers();
        try {
            listening.close();
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        }
    }
}
