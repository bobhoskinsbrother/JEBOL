package dev.jebol.dev;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;

final class CountingRelay implements AutoCloseable {

    private final ServerSocket browsers;
    private final int server;
    private final AtomicLong given = new AtomicLong();
    private final StringBuffer asked = new StringBuffer();

    private CountingRelay(ServerSocket browsers, int server) {
        this.browsers = browsers;
        this.server = server;
    }

    static CountingRelay to(int server) throws IOException {
        CountingRelay relay = new CountingRelay(new ServerSocket(0, 0, InetAddress.getLoopbackAddress()), server);
        Thread.ofVirtual().start(relay::accept);
        return relay;
    }

    int port() {
        return browsers.getLocalPort();
    }

    long countGiven() {
        return given.get();
    }

    String everythingAsked() {
        return asked.toString();
    }

    void startCountingAgain() {
        given.set(0);
        asked.setLength(0);
    }

    private void accept() {
        try {
            while (true) {
                Socket browser = browsers.accept();
                Socket answering = new Socket(InetAddress.getLoopbackAddress(), server);
                Thread.ofVirtual().start(() -> carry(browser, answering, (bytes, length) ->
                        asked.append(new String(bytes, 0, length, StandardCharsets.ISO_8859_1))));
                Thread.ofVirtual().start(() -> carry(answering, browser, (bytes, length) -> given.addAndGet(length)));
            }
        } catch (IOException closed) {
            Thread.currentThread().interrupt();
        }
    }

    private interface Noted {

        void note(byte[] bytes, int length);
    }

    private static void carry(Socket from, Socket to, Noted noted) {
        try (from; to; InputStream in = from.getInputStream(); OutputStream out = to.getOutputStream()) {
            byte[] some = new byte[64 * 1024];
            for (int length = in.read(some); length >= 0; length = in.read(some)) {
                noted.note(some, length);
                out.write(some, 0, length);
            }
        } catch (IOException closed) {
            return;
        }
    }

    @Override
    public void close() throws IOException {
        browsers.close();
    }
}
