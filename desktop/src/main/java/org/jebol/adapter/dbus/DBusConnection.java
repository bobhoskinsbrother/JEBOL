package org.jebol.adapter.dbus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class DBusConnection implements AutoCloseable {

    public static final String BUS_NAME = "org.freedesktop.DBus";
    private static final String BUS_PATH = "/org/freedesktop/DBus";
    private static final String UNKNOWN_METHOD = "org.freedesktop.DBus.Error.UnknownMethod";
    private static final Duration LONGEST_CALL = Duration.ofSeconds(25);
    private static final int NAME_IS_OURS = 1;
    private static final int IN_QUEUE = 2;
    private static final int ALREADY_OURS = 4;
    private static final int READ_CHUNK = 64 * 1024;

    public interface Methods {
        Reply answer(DBusMessage call);
    }

    public record Reply(String signature, List<?> body) {

        public static Reply nothing() {
            return new Reply("", List.of());
        }
    }

    public static final class Failure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final String errorName;

        public Failure(String errorName, String text) {
            super(errorName + ": " + text, null, false, false);
            this.errorName = errorName;
        }

        public String errorName() {
            return errorName;
        }
    }

    private record Heard(String interfaceName, String member, Consumer<DBusMessage> hearing) {
    }

    private final SocketChannel channel;
    private final AtomicInteger serials = new AtomicInteger();
    private final Map<Integer, CompletableFuture<DBusMessage>> waiting = new ConcurrentHashMap<>();
    private final List<Heard> heard = new CopyOnWriteArrayList<>();
    private final Map<String, Map<String, Methods>> served = new ConcurrentHashMap<>();
    private final ExecutorService signalsInOrder = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
    private final Thread reading;
    private volatile String uniqueName = "";

    private DBusConnection(SocketChannel channel) {
        this.channel = channel;
        this.reading = Thread.ofVirtual().name("jebol-dbus").start(this::readEach);
    }

    public static Optional<String> sessionBusAddress(Map<String, String> environment) {
        return Optional.ofNullable(environment.get("DBUS_SESSION_BUS_ADDRESS"))
                .or(() -> Optional.ofNullable(environment.get("XDG_RUNTIME_DIR"))
                        .map(folder -> Path.of(folder, "bus"))
                        .filter(Files::exists)
                        .map(socket -> "unix:path=" + socket));
    }

    public static DBusConnection open(String address) {
        Path socket = socketIn(address);
        try {
            SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
            channel.connect(UnixDomainSocketAddress.of(socket));
            authenticate(channel);
            DBusConnection connection = new DBusConnection(channel);
            connection.uniqueName = (String) connection.call(BUS_NAME, BUS_PATH, BUS_NAME, "Hello", "", List.of())
                    .getFirst();
            return connection;
        } catch (IOException unreached) {
            throw new UncheckedIOException(unreached);
        }
    }

    private static Path socketIn(String address) {
        for (String each : address.split(";")) {
            if (!each.startsWith("unix:")) {
                continue;
            }
            for (String pair : each.substring("unix:".length()).split(",")) {
                if (pair.startsWith("path=")) {
                    return Path.of(pair.substring("path=".length()));
                }
            }
        }
        throw new UncheckedIOException(new IOException("no unix:path in the D-Bus address " + address));
    }

    private static void authenticate(SocketChannel channel) throws IOException {
        String identity = HexFormat.of().formatHex(String.valueOf(userId()).getBytes(StandardCharsets.US_ASCII));
        writeLine(channel, "\0AUTH EXTERNAL " + identity + "\r\n");
        String answer = readLine(channel);
        if (!answer.startsWith("OK ")) {
            throw new IOException("the bus refused JEBOL: " + answer);
        }
        writeLine(channel, "BEGIN\r\n");
    }

    private static long userId() throws IOException {
        for (String line : Files.readAllLines(Path.of("/proc/self/status"))) {
            if (line.startsWith("Uid:")) {
                return Long.parseLong(line.substring("Uid:".length()).trim().split("\\s+")[0]);
            }
        }
        throw new IOException("/proc/self/status names no user");
    }

    private static void writeLine(SocketChannel channel, String line) throws IOException {
        ByteBuffer bytes = ByteBuffer.wrap(line.getBytes(StandardCharsets.US_ASCII));
        while (bytes.hasRemaining()) {
            channel.write(bytes);
        }
    }

    private static String readLine(SocketChannel channel) throws IOException {
        StringBuilder line = new StringBuilder();
        ByteBuffer one = ByteBuffer.allocate(1);
        while (!line.toString().endsWith("\r\n")) {
            one.clear();
            if (channel.read(one) < 0) {
                throw new IOException("the bus closed while JEBOL was signing in");
            }
            line.append((char) one.get(0));
        }
        return line.substring(0, line.length() - 2);
    }

    public String uniqueName() {
        return uniqueName;
    }

    public List<Object> call(String destination, String path, String interfaceName, String member,
                             String signature, List<?> arguments) {
        int serial = serials.incrementAndGet();
        CompletableFuture<DBusMessage> answer = new CompletableFuture<>();
        waiting.put(serial, answer);
        send(DBusMessage.methodCall(serial, destination, path, interfaceName, member, signature, arguments));
        try {
            DBusMessage reply = answer.get(LONGEST_CALL.toMillis(), TimeUnit.MILLISECONDS);
            if (reply.type() == DBusMessage.Type.ERROR) {
                throw new Failure(reply.errorName().orElse("unnamed"),
                        reply.body().isEmpty() ? "" : String.valueOf(reply.body().getFirst()));
            }
            return reply.body();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Failure("org.jebol.Interrupted", member);
        } catch (ExecutionException | TimeoutException unanswered) {
            throw new Failure("org.jebol.NoReply", member + " was not answered");
        } finally {
            waiting.remove(serial);
        }
    }

    public void hear(String interfaceName, String member, Consumer<DBusMessage> hearing) {
        heard.add(new Heard(interfaceName, member, hearing));
        call(BUS_NAME, BUS_PATH, BUS_NAME, "AddMatch", "s",
                List.of("type='signal',interface='" + interfaceName + "',member='" + member + "'"));
    }

    public void serve(String path, String interfaceName, Methods methods) {
        served.computeIfAbsent(path, ignored -> new ConcurrentHashMap<>()).put(interfaceName, methods);
    }

    public boolean takeName(String name) {
        long answer = (Long) call(BUS_NAME, BUS_PATH, BUS_NAME, "RequestName", "su", List.of(name, 4L)).getFirst();
        return answer == NAME_IS_OURS || answer == ALREADY_OURS;
    }

    public boolean queueForName(String name) {
        long answer = (Long) call(BUS_NAME, BUS_PATH, BUS_NAME, "RequestName", "su", List.of(name, 0L)).getFirst();
        return answer == NAME_IS_OURS || answer == IN_QUEUE || answer == ALREADY_OURS;
    }

    public boolean isNameOwned(String name) {
        return (Boolean) call(BUS_NAME, BUS_PATH, BUS_NAME, "NameHasOwner", "s", List.of(name)).getFirst();
    }

    public void emit(String path, String interfaceName, String member, String signature, List<?> body) {
        send(DBusMessage.signal(serials.incrementAndGet(), path, interfaceName, member, signature, body));
    }

    private synchronized void send(DBusMessage message) {
        ByteBuffer bytes = ByteBuffer.wrap(message.encode());
        try {
            while (bytes.hasRemaining()) {
                channel.write(bytes);
            }
        } catch (IOException lost) {
            throw new UncheckedIOException(lost);
        }
    }

    private void readEach() {
        ByteBuffer arrived = ByteBuffer.allocate(READ_CHUNK);
        try {
            while (channel.read(arrived) >= 0) {
                arrived.flip();
                Optional<DBusMessage> next = DBusMessage.read(arrived);
                while (next.isPresent()) {
                    deliver(next.get());
                    next = DBusMessage.read(arrived);
                }
                arrived = roomFor(arrived);
            }
        } catch (IOException | RuntimeException closed) {
            waiting.values().forEach(answer -> answer.completeExceptionally(closed));
        }
    }

    private static ByteBuffer roomFor(ByteBuffer arrived) {
        arrived.compact();
        if (arrived.hasRemaining()) {
            return arrived;
        }
        ByteBuffer wider = ByteBuffer.allocate(arrived.capacity() * 2);
        arrived.flip();
        return wider.put(arrived);
    }

    private void deliver(DBusMessage message) {
        switch (message.type()) {
            case METHOD_RETURN, ERROR -> message.replySerial()
                    .map(waiting::get)
                    .ifPresent(answer -> answer.complete(message));
            case SIGNAL -> heard.stream()
                    .filter(each -> message.interfaceName().filter(each.interfaceName()::equals).isPresent()
                            && message.member().filter(each.member()::equals).isPresent())
                    .forEach(each -> signalsInOrder.execute(() -> each.hearing().accept(message)));
            case METHOD_CALL -> Thread.ofVirtual().start(() -> answerCall(message));
            default -> {
            }
        }
    }

    private void answerCall(DBusMessage call) {
        Optional<Methods> methods = call.path().map(served::get)
                .flatMap(byInterface -> call.interfaceName().map(byInterface::get));
        DBusMessage reply;
        if (methods.isEmpty()) {
            reply = DBusMessage.error(serials.incrementAndGet(), call, UNKNOWN_METHOD,
                    "JEBOL serves no " + call.interfaceName().orElse("") + " at " + call.path().orElse(""));
        } else {
            try {
                Reply answered = methods.get().answer(call);
                reply = DBusMessage.methodReturn(serials.incrementAndGet(), call, answered.signature(), answered.body());
            } catch (Failure refused) {
                reply = DBusMessage.error(serials.incrementAndGet(), call, refused.errorName(), refused.getMessage());
            }
        }
        if (call.expectsReply()) {
            send(reply);
        }
    }

    @Override
    public void close() {
        try {
            channel.close();
            reading.join();
            signalsInOrder.close();
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
