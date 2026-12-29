package dev.jebol.adapter.web;

import org.openqa.selenium.json.Json;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;

final class ADevToolsTargetThatSpeaksFirst implements AutoCloseable {

    private static final String WEBSOCKET_KEY_SUFFIX = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final String GREETING = """
            {"method":"Inspector.workerScriptLoaded","params":{}}""";
    private static final String EMPTY_ANSWER = """
            {"id":%s,"result":{}}""";
    private static final int FINAL_TEXT_FRAME = 0x81;
    private static final int BINARY_OPCODE = 0x2;
    private static final int CLOSE_OPCODE = 0x8;

    private final ServerSocket listening;
    private final Thread serving;

    ADevToolsTargetThatSpeaksFirst() throws IOException {
        listening = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        serving = Thread.ofVirtual().start(this::serveOneClient);
    }

    URI address() {
        return URI.create("ws://127.0.0.1:" + listening.getLocalPort() + "/devtools");
    }

    private void serveOneClient() {
        try (Socket client = listening.accept()) {
            InputStream in = client.getInputStream();
            OutputStream out = client.getOutputStream();
            ByteArrayOutputStream handshakeAndGreeting = new ByteArrayOutputStream();
            handshakeAndGreeting.write(acceptance(readKey(in)));
            handshakeAndGreeting.write(textFrame(GREETING));
            out.write(handshakeAndGreeting.toByteArray());
            answerUntilClosed(new DataInputStream(in), out);
        } catch (IOException clientGone) {
            throw new UncheckedIOException(clientGone);
        }
    }

    private String readKey(InputStream in) throws IOException {
        BufferedReader request = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII));
        String key = "";
        for (String line = request.readLine(); line != null && !line.isEmpty(); line = request.readLine()) {
            if (line.regionMatches(true, 0, "Sec-WebSocket-Key:", 0, "Sec-WebSocket-Key:".length())) {
                key = line.substring("Sec-WebSocket-Key:".length()).trim();
            }
        }
        return key;
    }

    private byte[] acceptance(String key) {
        try {
            String accepted = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                    .digest((key + WEBSOCKET_KEY_SUFFIX).getBytes(StandardCharsets.US_ASCII)));
            return ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + accepted + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        } catch (NoSuchAlgorithmException everyJvmHasSha1) {
            throw new IllegalStateException(everyJvmHasSha1);
        }
    }

    private byte[] textFrame(String text) {
        return frame(FINAL_TEXT_FRAME, text.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] frame(int firstOctet, byte[] payload) {
        byte[] frame = new byte[payload.length + 2];
        frame[0] = (byte) firstOctet;
        frame[1] = (byte) payload.length;
        System.arraycopy(payload, 0, frame, 2, payload.length);
        return frame;
    }

    private void answerUntilClosed(DataInputStream in, OutputStream out) throws IOException {
        while (true) {
            int opcode = in.readUnsignedByte() & 0x0F;
            int shortLength = in.readUnsignedByte() & 0x7F;
            int length = shortLength == 126 ? in.readUnsignedShort() : shortLength;
            byte[] mask = in.readNBytes(4);
            byte[] payload = in.readNBytes(length);
            for (int i = 0; i < payload.length; i++) {
                payload[i] ^= mask[i % mask.length];
            }
            if (opcode == CLOSE_OPCODE) {
                out.write(new byte[]{(byte) (0x80 | CLOSE_OPCODE), 0});
                return;
            }
            if (opcode == BINARY_OPCODE) {
                out.write(frame(0x80 | BINARY_OPCODE, payload));
                continue;
            }
            Map<String, Object> asked = new Json().toType(new String(payload, StandardCharsets.UTF_8), Json.MAP_TYPE);
            out.write(textFrame(EMPTY_ANSWER.formatted(asked.get("id"))));
        }
    }

    @Override
    public void close() throws IOException {
        listening.close();
        serving.interrupt();
    }
}
