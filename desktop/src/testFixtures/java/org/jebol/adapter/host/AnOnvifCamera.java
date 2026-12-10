package org.jebol.adapter.host;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AnOnvifCamera implements AutoCloseable {

    public static final int SERVICE_PORT = 8902;
    public static final String DEVICE =
            "urn:uuid:" + UUID.nameUUIDFromBytes("jebol-test-camera".getBytes(StandardCharsets.UTF_8));

    private static final String DISCOVERY_GROUP = "239.255.255.250";
    private static final int DISCOVERY_PORT = 3702;
    private static final Pattern MESSAGE_ID = Pattern.compile("MessageID[^>]*>([^<]+)<");
    private static final Pattern CLIENT_PORTS = Pattern.compile("client_port=(\\d+)-(\\d+)");
    private static final int H264_PAYLOAD_TYPE = 96;
    private static final int RTP_CLOCK = 90_000;
    private static final int RTP_VERSION_2 = 0x80;
    private static final int MARKER = 0x80;
    private static final int SOURCE_ID = 0x4A45424F;
    private static final int SERVER_ERROR = 500;

    private final OnvifAnswers answers;
    private final HttpServer services;
    private final ServerSocket streams;
    private final MulticastSocket discovery;
    private final ScheduledExecutorService frameClock = Executors.newSingleThreadScheduledExecutor(work -> {
        Thread thread = new Thread(work, "onvif-camera-frames");
        thread.setDaemon(true);
        return thread;
    });
    private final List<byte[]> pictures = List.of(ColourBarsInH264.picture(0), ColourBarsInH264.picture(1));
    private final List<String> heard = new CopyOnWriteArrayList<>();

    private AnOnvifCamera(InetAddress address) throws IOException {
        answers = new OnvifAnswers(DEVICE, address.getHostAddress(), SERVICE_PORT);
        services = HttpServer.create(new InetSocketAddress(address, SERVICE_PORT), 0);
        services.createContext("/", this::answerService);
        streams = new ServerSocket(answers.rtspPort(), 50, address);
        discovery = new MulticastSocket(DISCOVERY_PORT);
        discovery.joinGroup(new InetSocketAddress(DISCOVERY_GROUP, DISCOVERY_PORT),
                NetworkInterface.getByInetAddress(address));
        services.start();
        Thread.ofPlatform().daemon().name("onvif-camera-streams").start(this::acceptStreams);
        Thread.ofPlatform().daemon().name("onvif-camera-discovery").start(this::answerProbes);
    }

    public static AnOnvifCamera onThisMachine() {
        try {
            return new AnOnvifCamera(networkFacingAddress());
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    public List<String> heard() {
        return List.copyOf(heard);
    }

    @Override
    public void close() throws IOException {
        services.stop(0);
        discovery.close();
        frameClock.shutdownNow();
        streams.close();
    }

    private static InetAddress networkFacingAddress() throws IOException {
        try (DatagramSocket probe = new DatagramSocket()) {
            probe.connect(InetAddress.getByName(DISCOVERY_GROUP), DISCOVERY_PORT);
            return probe.getLocalAddress();
        }
    }

    private void answerService(HttpExchange exchange) throws IOException {
        String operation = OnvifAnswers.readOperation(
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        Optional<String> answer = answers.answer(operation);
        heard.add(answer.isPresent() ? operation : operation + " (unanswered)");
        if (answer.isEmpty()) {
            exchange.sendResponseHeaders(SERVER_ERROR, -1);
            exchange.close();
            return;
        }
        byte[] bytes = answers.envelope(answer.get()).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/soap+xml; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream body = exchange.getResponseBody()) {
            body.write(bytes);
        }
    }

    private void answerProbes() {
        byte[] buffer = new byte[65_536];
        while (!discovery.isClosed()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                discovery.receive(packet);
                String probe = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);
                Matcher id = MESSAGE_ID.matcher(probe);
                if (probe.contains(":Probe>") && id.find()) {
                    heard.add("Probe");
                    byte[] match = answers.probeMatch(id.group(1)).getBytes(StandardCharsets.UTF_8);
                    discovery.send(new DatagramPacket(match, match.length, packet.getSocketAddress()));
                }
            } catch (IOException closed) {
                return;
            }
        }
    }

    private void acceptStreams() {
        while (!streams.isClosed()) {
            try {
                Socket client = streams.accept();
                Thread.ofPlatform().daemon().name("onvif-camera-session").start(() -> serveSession(client));
            } catch (IOException closed) {
                return;
            }
        }
    }

    private void serveSession(Socket client) {
        AtomicReference<ScheduledFuture<?>> playing = new AtomicReference<>();
        int[] clientPorts = {0, 0};
        try (client; DatagramSocket rtp = new DatagramSocket(new InetSocketAddress(client.getLocalAddress(), 0))) {
            BufferedReader requests = new BufferedReader(new InputStreamReader(client.getInputStream(),
                    StandardCharsets.UTF_8));
            OutputStream replies = client.getOutputStream();
            for (List<String> request = readRequest(requests); !request.isEmpty(); request = readRequest(requests)) {
                String method = request.getFirst().split(" ")[0];
                heard.add(method);
                StringBuilder reply = new StringBuilder("RTSP/1.0 200 OK\r\nCSeq: ")
                        .append(header(request, "CSeq")).append("\r\n");
                String body = "";
                switch (method) {
                    case "OPTIONS" -> reply.append("Public: OPTIONS, DESCRIBE, SETUP, PLAY, TEARDOWN\r\n");
                    case "DESCRIBE" -> {
                        body = answers.sessionDescription();
                        reply.append("Content-Type: application/sdp\r\n");
                    }
                    case "SETUP" -> {
                        Matcher ports = CLIENT_PORTS.matcher(header(request, "Transport"));
                        if (ports.find()) {
                            clientPorts[0] = Integer.parseInt(ports.group(1));
                            clientPorts[1] = Integer.parseInt(ports.group(2));
                        }
                        reply.append("Transport: RTP/AVP;unicast;client_port=").append(clientPorts[0]).append('-')
                                .append(clientPorts[1]).append(";server_port=").append(rtp.getLocalPort())
                                .append('-').append(rtp.getLocalPort() + 1).append("\r\nSession: 1;timeout=60\r\n");
                    }
                    case "PLAY" -> {
                        reply.append("Session: 1\r\nRange: npt=0.000-\r\n");
                        InetSocketAddress target = new InetSocketAddress(client.getInetAddress(), clientPorts[0]);
                        playing.compareAndSet(null, startFrames(rtp, target));
                    }
                    case "TEARDOWN" -> {
                        stopFrames(playing);
                        reply.append("Session: 1\r\n");
                    }
                    default -> reply.append("Session: 1\r\n");
                }
                byte[] content = body.getBytes(StandardCharsets.UTF_8);
                reply.append("Content-Length: ").append(content.length).append("\r\n\r\n");
                replies.write(reply.toString().getBytes(StandardCharsets.UTF_8));
                replies.write(content);
                replies.flush();
            }
        } catch (IOException ended) {
            heard.add("session ended: " + ended.getMessage());
        } finally {
            stopFrames(playing);
        }
    }

    private ScheduledFuture<?> startFrames(DatagramSocket rtp, InetSocketAddress target) {
        FrameSender sender = new FrameSender(rtp, target);
        return frameClock.scheduleAtFixedRate(sender::sendNext, 0, 1000 / ColourBarsInH264.RATE,
                TimeUnit.MILLISECONDS);
    }

    private static void stopFrames(AtomicReference<ScheduledFuture<?>> playing) {
        ScheduledFuture<?> frames = playing.getAndSet(null);
        if (frames != null) {
            frames.cancel(false);
        }
    }

    private static List<String> readRequest(BufferedReader requests) throws IOException {
        List<String> request = new ArrayList<>();
        for (String line = requests.readLine(); line != null && !line.isEmpty(); line = requests.readLine()) {
            request.add(line);
        }
        return request;
    }

    private static String header(List<String> request, String name) {
        return request.stream().filter(line -> line.regionMatches(true, 0, name + ":", 0, name.length() + 1))
                .map(line -> line.substring(name.length() + 1).trim()).findFirst().orElse("");
    }

    private final class FrameSender {
        private final DatagramSocket rtp;
        private final InetSocketAddress target;
        private int sequence;
        private long sent;

        FrameSender(DatagramSocket rtp, InetSocketAddress target) {
            this.rtp = rtp;
            this.target = target;
        }

        void sendNext() {
            byte[] picture = pictures.get((int) (sent % pictures.size()));
            int timestamp = (int) (sent * RTP_CLOCK / ColourBarsInH264.RATE);
            List<byte[]> payloads = ColourBarsInH264.payloads(picture);
            try {
                for (int at = 0; at < payloads.size(); at++) {
                    byte[] packet = packet(payloads.get(at), timestamp, at == payloads.size() - 1);
                    rtp.send(new DatagramPacket(packet, packet.length, target));
                    sequence = (sequence + 1) & 0xFFFF;
                }
            } catch (IOException closed) {
                throw new UncheckedIOException(closed);
            }
            sent++;
        }

        private byte[] packet(byte[] payload, int timestamp, boolean lastOfPicture) {
            ByteArrayOutputStream packet = new ByteArrayOutputStream();
            packet.write(RTP_VERSION_2);
            packet.write((lastOfPicture ? MARKER : 0) | H264_PAYLOAD_TYPE);
            packet.write(sequence >> 8);
            packet.write(sequence);
            writeInt(packet, timestamp);
            writeInt(packet, SOURCE_ID);
            packet.writeBytes(payload);
            return packet.toByteArray();
        }

        private static void writeInt(ByteArrayOutputStream out, int value) {
            out.write(value >>> 24);
            out.write(value >>> 16);
            out.write(value >>> 8);
            out.write(value);
        }
    }
}
