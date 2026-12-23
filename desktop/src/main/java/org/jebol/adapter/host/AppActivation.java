package org.jebol.adapter.host;

import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Firing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class AppActivation implements AutoCloseable {

    private static final int LONGEST_MESSAGE = 1024;
    private static final String SEPARATOR = " ";

    private final Path socket;
    private final ServerSocketChannel server;
    private final Set<SocketChannel> connected = ConcurrentHashMap.newKeySet();
    private final Thread listening;

    private AppActivation(Path socket, ServerSocketChannel server, Consumer<Fired> hearing) {
        this.socket = socket;
        this.server = server;
        this.listening = Thread.ofVirtual().name("jebol-app-activation").start(() -> acceptEach(hearing));
    }

    public static AppActivation listen(Path socket, Consumer<Fired> hearing) {
        try {
            Files.createDirectories(socket.toAbsolutePath().getParent());
            Files.deleteIfExists(socket);
            ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            server.bind(UnixDomainSocketAddress.of(socket));
            return new AppActivation(socket, server, hearing);
        } catch (IOException unbound) {
            throw new UncheckedIOException(unbound);
        }
    }

    public static boolean handOver(Path socket, Fired fired) {
        if (!Files.exists(socket)) {
            return false;
        }
        try (SocketChannel channel = SocketChannel.open(UnixDomainSocketAddress.of(socket))) {
            String message = fired.kind().name().toLowerCase(Locale.ROOT) + SEPARATOR + fired.name();
            channel.write(ByteBuffer.wrap(message.getBytes(StandardCharsets.UTF_8)));
            return true;
        } catch (IOException nobodyListening) {
            return false;
        }
    }

    private void acceptEach(Consumer<Fired> hearing) {
        while (server.isOpen()) {
            try {
                SocketChannel channel = server.accept();
                connected.add(channel);
                Thread.ofVirtual().name("jebol-app-firing").start(() -> hearFrom(channel, hearing));
            } catch (IOException closed) {
                return;
            }
        }
    }

    private void hearFrom(SocketChannel channel, Consumer<Fired> hearing) {
        Optional<Fired> fired;
        try (channel) {
            fired = readFired(channel);
        } catch (IOException brokenOff) {
            fired = Optional.empty();
        } finally {
            connected.remove(channel);
        }
        fired.ifPresent(hearing);
    }

    private void endConnections() throws IOException {
        for (SocketChannel channel : connected) {
            channel.close();
        }
    }

    private static Optional<Fired> readFired(SocketChannel channel) throws IOException {
        ByteBuffer read = ByteBuffer.allocate(LONGEST_MESSAGE);
        int got;
        do {
            got = channel.read(read);
        } while (got >= 0 && read.hasRemaining());
        String[] parts = new String(read.array(), 0, read.position(), StandardCharsets.UTF_8).split(SEPARATOR, 2);
        if (parts.length != 2) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Fired(Firing.Kind.valueOf(parts[0].toUpperCase(Locale.ROOT)), parts[1]));
        } catch (IllegalArgumentException unknownKind) {
            return Optional.empty();
        }
    }

    @Override
    public void close() {
        try {
            server.close();
            listening.join();
            endConnections();
            Files.deleteIfExists(socket);
        } catch (IOException unclosed) {
            throw new UncheckedIOException(unclosed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
