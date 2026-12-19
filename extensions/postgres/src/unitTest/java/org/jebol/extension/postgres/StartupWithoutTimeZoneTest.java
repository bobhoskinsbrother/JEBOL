package org.jebol.extension.postgres;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class StartupWithoutTimeZoneTest {

    private static final int PROTOCOL_3 = 3 << 16;

    private static final int CANCEL_REQUEST = 80877102;

    private final ByteArrayOutputStream sent = new ByteArrayOutputStream();

    private final StartupWithoutTimeZone output = new StartupWithoutTimeZone(sent);

    private static byte[] writePacket(int code, String parameters) {
        byte[] body = parameters.replace('|', '\0').getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(8 + body.length).putInt(8 + body.length).putInt(code).put(body).array();
    }

    @Test
    @DisplayName("the time zone is taken out of the startup packet, and its length says so")
    void dropsTimeZone() throws IOException {
        output.write(writePacket(PROTOCOL_3, "user|ann|TimeZone|Europe/Berlin|DateStyle|ISO||"));

        assertThat(sent.toByteArray()).isEqualTo(writePacket(PROTOCOL_3, "user|ann|DateStyle|ISO||"));
    }

    @Test
    @DisplayName("a value that reads TimeZone stays")
    void keepsValueSpelledTimeZone() throws IOException {
        output.write(writePacket(PROTOCOL_3, "user|TimeZone|database|shop||"));

        assertThat(sent.toByteArray()).isEqualTo(writePacket(PROTOCOL_3, "user|TimeZone|database|shop||"));
    }

    @Test
    @DisplayName("a packet that arrives a byte at a time is sent once it is whole")
    void gathersSplitPacket() throws IOException {
        for (byte each : writePacket(PROTOCOL_3, "TimeZone|UTC|user|ann||")) {
            output.write(each);
        }

        assertThat(sent.toByteArray()).isEqualTo(writePacket(PROTOCOL_3, "user|ann||"));
    }

    @Test
    @DisplayName("everything after the first packet goes through untouched")
    void passesTheRestThrough() throws IOException {
        output.write(writePacket(PROTOCOL_3, "user|ann||"));
        sent.reset();
        byte[] later = writePacket(PROTOCOL_3, "TimeZone|UTC||");

        output.write(later);

        assertThat(sent.toByteArray()).isEqualTo(later);
    }

    @Test
    @DisplayName("bytes that follow the first packet in one write follow it out")
    void passesWhatFollowsInTheSameWrite() throws IOException {
        output.write(writePacket(PROTOCOL_3, "TimeZone|UTC||"));
        output.write("more".getBytes(StandardCharsets.US_ASCII));

        assertThat(sent.toByteArray()).isEqualTo(ByteBuffer.allocate(13)
                .put(writePacket(PROTOCOL_3, "|")).put("more".getBytes(StandardCharsets.US_ASCII)).array());
    }

    @Test
    @DisplayName("a request to cancel goes out as it is")
    void leavesCancelAlone() throws IOException {
        byte[] cancel = writePacket(CANCEL_REQUEST, "TimeZone|key|");

        output.write(cancel);

        assertThat(sent.toByteArray()).isEqualTo(cancel);
    }
}
