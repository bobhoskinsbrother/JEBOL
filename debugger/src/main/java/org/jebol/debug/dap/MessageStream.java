package org.jebol.debug.dap;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;

public final class MessageStream implements EditorsLine {

    private static final String LENGTH = "content-length";
    private static final String TYPE = "content-type";
    private static final int LONGEST_HEADER = 1000;
    private static final int LONGEST_MESSAGE = 64 * 1024 * 1024;

    private final InputStream arriving;
    private final OutputStream leaving;
    private boolean isBroken;

    public MessageStream(InputStream arriving, OutputStream leaving) {
        this.arriving = new BufferedInputStream(arriving);
        this.leaving = leaving;
    }

    public Optional<Message> read() throws IOException {
        Optional<String> header = readHeader();
        if (header.isEmpty()) {
            return Optional.empty();
        }
        OptionalInt length = OptionalInt.empty();
        while (header.isPresent() && !header.get().isEmpty()) {
            OptionalInt given = readLength(header.get());
            length = given.isPresent() ? given : length;
            header = readHeader();
        }
        if (header.isEmpty() || length.isEmpty()) {
            throw new IOException("a message without its length");
        }
        return Optional.of(readMessage(length.getAsInt()));
    }

    private Message readMessage(int length) throws IOException {
        byte[] body = arriving.readNBytes(length);
        if (body.length < length) {
            throw new EOFException("a message was cut short");
        }
        try {
            return Message.read(new String(body, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException notJson) {
            throw new IOException(notJson.getMessage(), notJson);
        }
    }

    private static OptionalInt readLength(String header) throws IOException {
        int colon = header.indexOf(':');
        String name = colon < 0 ? "" : header.substring(0, colon).strip().toLowerCase(Locale.ROOT);
        if (name.equals(TYPE)) {
            return OptionalInt.empty();
        }
        if (!name.equals(LENGTH)) {
            throw new IOException("not the Debug Adapter Protocol");
        }
        try {
            int length = Integer.parseInt(header.substring(colon + 1).strip());
            if (length >= 0 && length <= LONGEST_MESSAGE) {
                return OptionalInt.of(length);
            }
        } catch (NumberFormatException notANumber) {
            throw new IOException("a length that is not a number", notANumber);
        }
        throw new IOException("a length no message has");
    }

    private Optional<String> readHeader() throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int octet = arriving.read(); octet != '\n'; octet = arriving.read()) {
            if (octet < 0 && line.size() == 0) {
                return Optional.empty();
            }
            if (octet < 0) {
                throw new EOFException("a message was cut short");
            }
            if (line.size() == LONGEST_HEADER) {
                throw new IOException("a line that is too long");
            }
            line.write(octet);
        }
        return Optional.of(line.toString(StandardCharsets.UTF_8).strip());
    }

    @Override
    public synchronized void send(String message) {
        if (isBroken) {
            return;
        }
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream framed = new ByteArrayOutputStream();
        framed.writeBytes(("Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        framed.writeBytes(body);
        try {
            leaving.write(framed.toByteArray());
            leaving.flush();
        } catch (IOException gone) {
            isBroken = true;
        }
    }
}
