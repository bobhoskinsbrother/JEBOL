package dev.jebol.extension.postgres;

import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class StartupWithoutTimeZone extends FilterOutputStream {

    private static final int LENGTH_SIZE = 4;
    private static final int HEADER_SIZE = 8;
    private static final int PROTOCOL_MAJOR = 3;
    private static final byte[] TIME_ZONE = "TimeZone".getBytes(StandardCharsets.US_ASCII);

    private ByteArrayOutputStream gathered = new ByteArrayOutputStream();

    StartupWithoutTimeZone(OutputStream to) {
        super(to);
    }

    @Override
    public void write(int octet) throws IOException {
        write(new byte[]{(byte) octet}, 0, 1);
    }

    @Override
    public void write(byte[] octets, int from, int count) throws IOException {
        if (gathered == null) {
            out.write(octets, from, count);
            return;
        }
        gathered.write(octets, from, count);
        byte[] held = gathered.toByteArray();
        if (held.length < HEADER_SIZE) {
            return;
        }
        int length = ByteBuffer.wrap(held).getInt();
        if (held.length < length) {
            return;
        }
        gathered = null;
        out.write(dropTimeZone(Arrays.copyOf(held, length)));
        out.write(held, length, held.length - length);
    }

    private static byte[] dropTimeZone(byte[] packet) {
        if (ByteBuffer.wrap(packet).getInt(LENGTH_SIZE) >> Short.SIZE != PROTOCOL_MAJOR) {
            return packet;
        }
        ByteArrayOutputStream kept = new ByteArrayOutputStream();
        int at = HEADER_SIZE;
        while (at < packet.length && packet[at] != 0) {
            int valueAt = findNul(packet, at) + 1;
            int next = findNul(packet, valueAt) + 1;
            if (!Arrays.equals(packet, at, valueAt - 1, TIME_ZONE, 0, TIME_ZONE.length)) {
                kept.write(packet, at, next - at);
            }
            at = next;
        }
        kept.write(packet, at, packet.length - at);
        return ByteBuffer.allocate(HEADER_SIZE + kept.size())
                .putInt(HEADER_SIZE + kept.size())
                .put(packet, LENGTH_SIZE, HEADER_SIZE - LENGTH_SIZE)
                .put(kept.toByteArray())
                .array();
    }

    private static int findNul(byte[] packet, int from) {
        int at = from;
        while (packet[at] != 0) {
            at++;
        }
        return at;
    }
}
