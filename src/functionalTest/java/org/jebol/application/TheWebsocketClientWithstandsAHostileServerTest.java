package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheWebsocketClientWithstandsAHostileServerTest {

    private static final String KEY_SUFFIX = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final String KEY_HEADER = "Sec-WebSocket-Key: ";
    private static final String TOO_LONG = "longer than max-content";

    private final ACannedPeer peer = new ACannedPeer();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withNetwork(peer),
            OutputPort.discard(),
            Bounds.standard()
                    .withTimeLimit(Duration.ofSeconds(60))
                    .grant(HostService.NETWORK)
                    .grant(HostService.CLOCK));

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String readKey(String request) {
        int at = request.indexOf(KEY_HEADER) + KEY_HEADER.length();
        return request.substring(at, request.indexOf("\r\n", at));
    }

    private static String accept(String request) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1")
                    .digest((readKey(request) + KEY_SUFFIX).getBytes(StandardCharsets.US_ASCII));
            return "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + Base64.getEncoder().encodeToString(digest) + "\r\n\r\n";
        } catch (NoSuchAlgorithmException everyMachineHasSha1) {
            throw new IllegalStateException(everyMachineHasSha1);
        }
    }

    private static String frame(int firstByte, int declaredLength, String payload) {
        StringBuilder frame = new StringBuilder().append((char) firstByte);
        if (declaredLength < 126) {
            frame.append((char) declaredLength);
        } else {
            frame.append((char) 126).append((char) (declaredLength >> 8)).append((char) (declaredLength & 0xFF));
        }
        return frame.append(payload).toString();
    }

    private static String text(String payload) {
        return frame(0x81, payload.length(), payload);
    }

    private void openTakingNoMoreThan(int bytes) {
        run(String.format("""
                import 'websocket
                system/schemes/ws/spec/max-content: %d
                ws: open ws://ws.example/chat
                wait [ws 10]""", bytes));
    }

    private String takeMessage() {
        return run("read ws wait [ws 10] mold take ws/data");
    }

    private String errorFromReading() {
        return run("select try [read ws wait [ws 10] none] 'arg1");
    }

    @Nested
    @DisplayName("a message is read only so far")
    class AMessageIsReadOnlySoFar {

        @Test
        @DisplayName("one of max-content bytes exactly is read")
        void readsAMessageOfTheLimit() {
            peer.willReplyTo(TheWebsocketClientWithstandsAHostileServerTest::accept).willReply(text("a".repeat(100)));
            openTakingNoMoreThan(100);

            assertThat(takeMessage()).contains("a".repeat(100));
        }

        @Test
        @DisplayName("one declared longer than it ever arrives is waited for only as far as max-content")
        void stopsWaitingForAMessage() {
            peer.willReplyTo(TheWebsocketClientWithstandsAHostileServerTest::accept)
                    .willReply(frame(0x81, 60_000, "a".repeat(101)));
            for (int piece = 0; piece < 20; piece++) {
                peer.willReply("a".repeat(100));
            }
            openTakingNoMoreThan(100);

            assertThat(errorFromReading()).contains(TOO_LONG);
        }

        @Test
        @DisplayName("one sent as fragments that never end is refused once they pass max-content")
        void refusesEndlessFragments() {
            peer.willReplyTo(TheWebsocketClientWithstandsAHostileServerTest::accept)
                    .willReply(frame(0x01, 60, "a".repeat(60)));
            for (int piece = 0; piece < 20; piece++) {
                peer.willReply(frame(0x00, 60, "a".repeat(60)));
            }
            openTakingNoMoreThan(100);

            assertThat(errorFromReading()).contains(TOO_LONG);
        }

        @Test
        @DisplayName("a length with its first bit set is refused")
        void refusesANegativeLength() {
            peer.willReplyTo(TheWebsocketClientWithstandsAHostileServerTest::accept)
                    .willReply("\u0081\u007F" + "\u00FF".repeat(8) + "abc");
            openTakingNoMoreThan(100);

            assertThat(errorFromReading()).contains("Invalid WebSocket frame length");
        }

        @Test
        @DisplayName("the server's answer to the handshake is read only as far as max-header")
        void refusesAnEndlessHeader() {
            for (int piece = 0; piece < 20; piece++) {
                peer.willReply("X-Long: " + "a".repeat(10_000) + "\r\n");
            }

            assertThat(run("""
                    import 'websocket
                    select try [ws: open ws://ws.example/chat wait [ws 10] none] 'arg1"""))
                    .contains("longer than max-header");
        }
    }

    @Nested
    @DisplayName("a frame is read however it arrives")
    class AFrameIsReadHoweverItArrives {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "8100, [#(true) 1 {}]",
                "8900, '[#(true) 9 #{}]'",
                "8105 48656C6C6F, [#(true) 1 {Hello}]",
                "8105 48656C6C, []",
                "81, []",
                "817E 0005 48656C6C6F, [#(true) 1 {Hello}]",
                "8185 01020304 49676F686E, [#(true) 1 {Hello}]",
                "8185 01020304 49, []",
                "8180 01020304, [#(true) 1 {}]",
                "8180 0102, []",
        })
        @DisplayName("an empty one is a message, and one that has only partly come is left for later")
        void decodesAFrame(String octets, String expected) {
            assertThat(run("import 'websocket (codecs/ws/decode #{" + octets + "}) = " + expected))
                    .isEqualTo("#(true)");
        }

        @Test
        @DisplayName("a message in fragments wakes its reader once, whole")
        void waitsForEveryFragment() {
            peer.willReplyTo(TheWebsocketClientWithstandsAHostileServerTest::accept)
                    .willReply(frame(0x01, 3, "one"))
                    .willReply(frame(0x00, 3, "two"))
                    .willReply(frame(0x80, 5, "three"));
            openTakingNoMoreThan(100);

            assertThat(takeMessage()).contains("onetwothree");
        }

        @Test
        @DisplayName("a message sent along with the answer to the handshake is the first one read")
        void readsAMessageSentWithTheHandshake() {
            peer.willReplyTo(request -> accept(request) + text("first")).willReply(text("second"));
            openTakingNoMoreThan(100);

            assertThat(takeMessage()).contains("first");
            assertThat(takeMessage()).contains("second");
        }
    }

    @Nested
    @DisplayName("what it asks the server")
    class WhatItAsks {

        @Test
        @DisplayName("holds no line break an address brought, and has the address's query")
        void escapesTheAddress() {
            run("""
                    import 'websocket
                    try [wait [open ws://ws.example/dir/a%0D%0AInjected:%20yes?q=1&r=%0D%0AInjected:%20too 1]]""");

            assertThat(peer.whatItWasSent().get(0))
                    .startsWith("GET /dir/a%0D%0AInjected:%20yes?q=1&r=%0D%0AInjected:%20too HTTP/1.1\r\n")
                    .doesNotContain("\nInjected");
        }

        @Test
        @DisplayName("holds no line break a spec's query brought")
        void escapesASpecsQuery() {
            run("""
                    import 'websocket
                    try [wait [open [scheme: 'ws host: "ws.example" path: %/ query: "q=1^M^/Injected: yes"] 1]]""");

            assertThat(peer.whatItWasSent().get(0))
                    .startsWith("GET /?q=1%0D%0AInjected:%20yes HTTP/1.1\r\n");
        }

        @Test
        @DisplayName("is not sent at all when the host has a line break")
        void refusesALineBreakInTheHost() {
            run("""
                    import 'websocket
                    try [wait [open [scheme: 'ws host: "ws.example^M^/Injected: yes" path: %/] 1]]""");

            assertThat(peer.whatItWasSent()).noneMatch(sent -> sent.contains("Injected"));
        }

        @Test
        @DisplayName("has a key of sixteen bytes that is new each time")
        void hasANewKey() {
            run("import 'websocket loop 20 [try [wait [open ws://ws.example/ 0.01]]]");

            Set<String> keys = new HashSet<>();
            peer.whatItWasSent().forEach(request -> keys.add(readKey(request)));
            assertThat(keys).hasSize(20).allMatch(key -> Base64.getDecoder().decode(key).length == 16);
        }
    }
}
