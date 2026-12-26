package dev.jebol.android;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;

final class DevServerConnection {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final int MILLISECONDS_TO_ANSWER = 10_000;
    private static final int LONGEST_LINE = 8_192;
    private static final int LONGEST_FILE = 512 * 1024 * 1024;
    private static final String LENGTH = "content-length:";

    private final int port;

    DevServerConnection(int port) {
        this.port = port;
    }

    Optional<byte[]> read(String address) throws IOException {
        try (Socket server = new Socket()) {
            server.setSoTimeout(MILLISECONDS_TO_ANSWER);
            server.connect(new InetSocketAddress(InetAddress.getByAddress(LOOPBACK), port), MILLISECONDS_TO_ANSWER);
            server.getOutputStream().write(("GET /" + address + " HTTP/1.1\r\nHost: 127.0.0.1:" + port
                    + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            return readAnswer(server.getInputStream());
        }
    }

    private static Optional<byte[]> readAnswer(InputStream answer) throws IOException {
        String status = readLine(answer);
        int length = -1;
        for (String line = readLine(answer); !line.isEmpty(); line = readLine(answer)) {
            if (line.toLowerCase(Locale.ROOT).startsWith(LENGTH)) {
                length = parseLength(line.substring(LENGTH.length()).trim());
            }
        }
        if (status.startsWith("HTTP/1.1 404 ")) {
            return Optional.empty();
        }
        if (!status.startsWith("HTTP/1.1 200 ") || length < 0) {
            throw new IOException("not a dev server's answer: " + status);
        }
        byte[] body = answer.readNBytes(length);
        if (body.length < length) {
            throw new EOFException("the dev server's answer ended after " + body.length + " of " + length + " bytes");
        }
        return Optional.of(body);
    }

    private static int parseLength(String written) throws IOException {
        try {
            int length = Integer.parseInt(written);
            if (length >= 0 && length <= LONGEST_FILE) {
                return length;
            }
        } catch (NumberFormatException notANumber) {
            throw new IOException("not a length: " + written, notANumber);
        }
        throw new IOException("not a length: " + written);
    }

    private static String readLine(InputStream answer) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int next = answer.read(); next != '\n'; next = answer.read()) {
            if (next < 0 || line.length() == LONGEST_LINE) {
                throw new EOFException("not a dev server's answer");
            }
            if (next != '\r') {
                line.append((char) next);
            }
        }
        return line.toString();
    }
}
