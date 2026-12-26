package dev.jebol.ios;

import dev.jebol.domain.eval.crypto.Pkcs12;
import dev.jebol.domain.host.DigestPort;
import dev.jebol.domain.host.HostNames;
import dev.jebol.domain.host.NetworkPort;
import dev.jebol.domain.host.WholeConnectionTls;
import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

final class NativeSockets implements NetworkPort {

    private static final int LARGEST_READ = 65_536;
    private static final int LONGEST_DATAGRAM_WAIT = 30_000;
    private static final int LONGEST_NAME = 1025;
    private static final int LONGEST_ERROR_TEXT = 256;
    private static final int LAST_ASCII_PLUS_ONE = 0x80;
    private static final int SECRET_OCTETS = 16;
    private static final SecureRandom SECRETS = new SecureRandom();
    private static final int READABLE = jebol_net_poll_flag(0);
    private static final int WRITABLE = jebol_net_poll_flag(1);
    private static final int BROKEN = jebol_net_poll_flag(2) | jebol_net_poll_flag(3) | jebol_net_poll_flag(4);

    private interface Watched {

        int descriptor();

        int wanted();

        void happened(int events);

        boolean isClosed();
    }

    private final List<Watched> watched = new ArrayList<>();
    private final ArrayDeque<Runnable> due = new ArrayDeque<>();
    private final WholeConnectionTls secure;
    private final DigestPort digests;
    private final Map<Integer, Stream> secureStreams = new HashMap<>();
    private final Map<Integer, SecureListening> secureListeners = new HashMap<>();
    private final TlsEvents tlsEvents = new TlsEvents();

    NativeSockets(WholeConnectionTls secure, DigestPort digests) {
        this.secure = secure;
        this.digests = digests;
    }

    boolean pollFor(int milliseconds) {
        boolean delivered = deliverDue();
        watched.removeIf(Watched::isClosed);
        List<Watched> waiting = new ArrayList<>();
        for (Watched each : watched) {
            if (each.wanted() != 0) {
                waiting.add(each);
            }
        }
        int[] descriptors = new int[waiting.size()];
        int[] wanted = new int[waiting.size()];
        int[] happened = new int[waiting.size()];
        for (int at = 0; at < descriptors.length; at++) {
            descriptors[at] = waiting.get(at).descriptor();
            wanted[at] = waiting.get(at).wanted();
        }
        int ready = jebol_net_poll(Address.ofData(descriptors), Address.ofData(wanted), Address.ofData(happened),
                descriptors.length, delivered ? 0 : milliseconds);
        for (int at = 0; ready > 0 && at < descriptors.length; at++) {
            if (happened[at] != 0 && !waiting.get(at).isClosed()) {
                waiting.get(at).happened(happened[at]);
                delivered = true;
            }
        }
        return delivered;
    }

    void closeEverything() {
        for (Watched each : watched) {
            if (each instanceof Connection connection) {
                connection.close();
            } else if (each instanceof Listener listener) {
                listener.close();
            }
        }
        for (SecureListening listening : List.copyOf(secureListeners.values())) {
            listening.close();
        }
        watched.clear();
        due.clear();
    }

    private boolean deliverDue() {
        List<Runnable> now = new ArrayList<>(due);
        due.clear();
        now.forEach(Runnable::run);
        return !now.isEmpty();
    }

    @Override
    public Optional<String> resolveFirstIpv4Address(String hostName) {
        return resolve(hostName).map(NativeSockets::formatAddress);
    }

    @Override
    public Optional<String> resolveHostName(String ipv4Address) {
        Optional<byte[]> address = resolve(ipv4Address);
        if (address.isEmpty()) {
            return Optional.empty();
        }
        byte[] name = new byte[LONGEST_NAME];
        int length = jebol_net_name_address(Address.ofData(address.get()), Address.ofData(name), name.length);
        String found = new String(name, 0, length, StandardCharsets.US_ASCII);
        return length == 0 || found.equals(ipv4Address) ? Optional.empty() : Optional.of(found);
    }

    @Override
    public String hostName() {
        byte[] name = new byte[LONGEST_NAME];
        int length = jebol_net_host_name(Address.ofData(name), name.length);
        return length == 0 ? "localhost" : new String(name, 0, length, StandardCharsets.US_ASCII);
    }

    @Override
    public Optional<String> asciiHostName(String hostName) {
        if (hostName.chars().allMatch(each -> each < LAST_ASCII_PLUS_ONE)) {
            return Optional.of(hostName);
        }
        byte[] name = hostName.getBytes(StandardCharsets.UTF_8);
        byte[] ascii = new byte[LONGEST_NAME];
        int length = jebol_bridge_ascii_host_name(Address.ofData(name), name.length, Address.ofData(ascii),
                ascii.length);
        return HostNames.keepUsableAsHostName(length <= 0
                ? Optional.empty()
                : Optional.of(new String(ascii, 0, length, StandardCharsets.US_ASCII)));
    }

    @Override
    public void lookUp(String hostName, Lookup answer) {
        due.add(() -> resolveFirstIpv4Address(hostName)
                .ifPresentOrElse(answer::found, () -> answer.missing("no host of that name")));
    }

    @Override
    public Connection connect(String address, int portNumber, ConnectionEvents events) {
        Optional<WholeConnectionTls.Opening> opening = secure.claimClient(portNumber);
        Optional<byte[]> resolved = resolve(address);
        if (opening.isPresent() && resolved.isPresent()) {
            return connectSecurely(resolved.get(), portNumber, opening.get(), events);
        }
        int descriptor = resolved.map(ipv4 -> jebol_net_connect(Address.ofData(ipv4), portNumber)).orElse(-1);
        Stream connection = new Stream(descriptor, events, true);
        if (resolved.isEmpty()) {
            connection.failLater("no host of that name");
        } else if (descriptor < 0) {
            connection.failLater(explain(descriptor));
        } else {
            watched.add(connection);
        }
        return connection;
    }

    private Connection connectSecurely(byte[] ipv4, int portNumber, WholeConnectionTls.Opening opening,
                                       ConnectionEvents events) {
        NativeTls.Opened opened = NativeTls.connect(ipv4, portNumber, opening.hostName());
        if (opened.id() < 0) {
            Stream failed = new Stream(-1, events, true);
            failed.failLater(explain(opened.id()));
            return failed;
        }
        Stream stream = new Stream(opened.descriptor(), events, true);
        stream.secureId = opened.id();
        stream.opening = opening;
        secureStreams.put(opened.id(), stream);
        watched.add(stream);
        watchTlsEvents();
        return stream;
    }

    private Listener listenSecurely(byte[] ipv4, int portNumber, WholeConnectionTls.ServerIdentity identity,
                                    Accepting accepting) {
        String password = generatePassword();
        List<byte[]> chain = identity.certificateChain();
        int id = NativeTls.listen(ipv4, portNumber, Pkcs12.write(chain, identity.key(), password, digests), password,
                chain.subList(1, chain.size()));
        if (id == NativeTls.UNUSABLE_IDENTITY) {
            throw new Refused("no-connect", "the certificates and key given cannot serve TLS", "a listening server");
        }
        if (id < 0) {
            throw new Refused("no-connect", explain(id), String.valueOf(portNumber));
        }
        SecureListening listening = new SecureListening(id, accepting);
        secureListeners.put(id, listening);
        watchTlsEvents();
        return listening;
    }

    private static String generatePassword() {
        byte[] secret = new byte[SECRET_OCTETS];
        SECRETS.nextBytes(secret);
        StringBuilder written = new StringBuilder();
        for (byte octet : secret) {
            written.append(Character.forDigit((octet >> 4) & 0xF, 16)).append(Character.forDigit(octet & 0xF, 16));
        }
        return written.toString();
    }

    private void watchTlsEvents() {
        if (!watched.contains(tlsEvents)) {
            watched.add(tlsEvents);
        }
    }

    private void drainTlsEvents() {
        for (Optional<NativeTls.Event> next = NativeTls.nextEvent(); next.isPresent(); next = NativeTls.nextEvent()) {
            NativeTls.Event event = next.get();
            switch (event.kind()) {
                case NativeTls.VERIFY -> judgeChain(event.id());
                case NativeTls.READY -> Optional.ofNullable(secureStreams.get(event.id()))
                        .ifPresent(Stream::completeSecureConnect);
                case NativeTls.FAILED -> Optional.ofNullable(secureStreams.get(event.id()))
                        .ifPresent(stream -> stream.reportSecureFailure(event));
                case NativeTls.ACCEPTED -> acceptSecureConnection(event.id(), event.other(), event.code());
                default -> NativeTls.close(event.id());
            }
        }
    }

    private void judgeChain(int id) {
        Stream stream = secureStreams.get(id);
        if (stream == null || stream.closed) {
            NativeTls.answer(id, false);
            return;
        }
        boolean trusted = stream.opening.judge(NativeTls.readChain(id));
        NativeTls.answer(id, trusted);
        if (!trusted) {
            stream.completeSecureConnect();
        }
    }

    private void acceptSecureConnection(int listenerId, int connectionId, int descriptor) {
        SecureListening listening = secureListeners.get(listenerId);
        if (listening == null || listening.closed) {
            NativeTls.close(connectionId);
            jebol_net_close(descriptor);
            return;
        }
        Stream accepted = new Stream(descriptor, null, false);
        accepted.secureId = connectionId;
        secureStreams.put(connectionId, accepted);
        watched.add(accepted);
        accepted.events = listening.accepting.accepted(accepted);
    }

    @Override
    public Listener listen(String localAddress, int portNumber, Accepting accepting) {
        byte[] ipv4 = resolve(localAddress).orElseThrow(() ->
                new Refused("no-connect", "not an address of this machine", String.valueOf(portNumber)));
        Optional<WholeConnectionTls.ServerIdentity> identity = secure.claimServer(portNumber);
        if (identity.isPresent()) {
            return listenSecurely(ipv4, portNumber, identity.get(), accepting);
        }
        int descriptor = jebol_net_listen(Address.ofData(ipv4), portNumber);
        if (descriptor < 0) {
            throw new Refused("no-connect", explain(descriptor), String.valueOf(portNumber));
        }
        Listening listening = new Listening(descriptor, accepting);
        watched.add(listening);
        return listening;
    }

    @Override
    public Datagrams bindTo(int portNumber) {
        int descriptor = jebol_net_bind_datagrams(portNumber);
        if (descriptor < 0) {
            throw new Refused("no-connect", explain(descriptor), String.valueOf(portNumber));
        }
        return new BoundDatagrams(descriptor);
    }

    private static Optional<byte[]> resolve(String hostName) {
        byte[] name = (hostName + "\0").getBytes(StandardCharsets.UTF_8);
        byte[] ipv4 = new byte[4];
        return jebol_net_resolve(Address.ofData(name), Address.ofData(ipv4)) == 1 ? Optional.of(ipv4) : Optional.empty();
    }

    private static String formatAddress(byte[] ipv4) {
        return (ipv4[0] & 0xFF) + "." + (ipv4[1] & 0xFF) + "." + (ipv4[2] & 0xFF) + "." + (ipv4[3] & 0xFF);
    }

    private static String formatAddress(int ipv4) {
        return (ipv4 >>> 24) + "." + (ipv4 >>> 16 & 0xFF) + "." + (ipv4 >>> 8 & 0xFF) + "." + (ipv4 & 0xFF);
    }

    private static String explain(int problem) {
        byte[] text = new byte[LONGEST_ERROR_TEXT];
        int length = jebol_net_error_text(problem, Address.ofData(text), text.length);
        return new String(text, 0, length, StandardCharsets.UTF_8);
    }

    private static int[] endsOf(int descriptor) {
        int[] ends = new int[4];
        return descriptor >= 0 && jebol_net_ends(descriptor, Address.ofData(ends)) == 0 ? ends : new int[4];
    }

    private final class Stream implements Connection, Watched {

        private final int descriptor;
        private ConnectionEvents events;
        private boolean connecting;
        private boolean reading;
        private boolean closed;
        private final ArrayDeque<byte[]> writes = new ArrayDeque<>();
        private int sentOfFirst;
        private int secureId;
        private WholeConnectionTls.Opening opening;

        private Stream(int descriptor, ConnectionEvents events, boolean connecting) {
            this.descriptor = descriptor;
            this.events = events;
            this.connecting = connecting;
        }

        private void failLater(String why) {
            closed = true;
            due.add(() -> {
                if (events != null) {
                    events.failed(why);
                }
            });
        }

        @Override
        public int descriptor() {
            return descriptor;
        }

        @Override
        public int wanted() {
            if (closed) {
                return 0;
            }
            if (connecting) {
                return secureId == 0 ? WRITABLE : 0;
            }
            return (reading ? READABLE : 0) | (writes.isEmpty() ? 0 : WRITABLE);
        }

        private void completeSecureConnect() {
            if (connecting) {
                connecting = false;
                report(ConnectionEvents::connected);
            }
        }

        private void reportSecureFailure(NativeTls.Event failure) {
            if (!connecting) {
                return;
            }
            if (failure.other() == NativeTls.FAILED_TO_SHAKE_HANDS) {
                opening.reportHandshakeFailure(NativeTls.readFailure(secureId));
                completeSecureConnect();
                return;
            }
            connecting = false;
            String why = failure.code() > 0 ? explain(-failure.code()) : NativeTls.readFailure(secureId);
            report(listening -> listening.failed(why));
        }

        @Override
        public void happened(int happened) {
            if (connecting) {
                finishConnecting();
                return;
            }
            if (!writes.isEmpty() && (happened & (WRITABLE | BROKEN)) != 0) {
                sendWhatFits();
            }
            if (reading && !closed && (happened & (READABLE | BROKEN)) != 0) {
                readOnce();
            }
        }

        private void finishConnecting() {
            connecting = false;
            int problem = jebol_net_connection_error(descriptor);
            if (problem != 0) {
                report(listening -> listening.failed(explain(problem)));
            } else {
                report(ConnectionEvents::connected);
            }
        }

        private void sendWhatFits() {
            while (!writes.isEmpty() && !closed) {
                byte[] first = writes.peek();
                int sent = first.length == sentOfFirst ? 0 : jebol_net_write(descriptor,
                        Address.ofData(first).add(sentOfFirst), first.length - sentOfFirst);
                if (sent < 0) {
                    if (jebol_net_would_block(sent) == 0) {
                        writes.clear();
                        report(listening -> listening.failed(explain(sent)));
                    }
                    return;
                }
                sentOfFirst += sent;
                if (sentOfFirst == first.length) {
                    writes.poll();
                    sentOfFirst = 0;
                    report(ConnectionEvents::wrote);
                }
            }
        }

        private void readOnce() {
            byte[] room = new byte[LARGEST_READ];
            int arrived = jebol_net_read(descriptor, Address.ofData(room), room.length);
            if (arrived < 0 && jebol_net_would_block(arrived) == 1) {
                return;
            }
            reading = false;
            if (arrived > 0) {
                byte[] bytes = Arrays.copyOf(room, arrived);
                report(listening -> listening.arrived(bytes));
            } else if (arrived == 0) {
                report(ConnectionEvents::closed);
            } else {
                report(listening -> listening.failed(explain(arrived)));
            }
        }

        private void report(Consumer<ConnectionEvents> happened) {
            if (!closed && events != null) {
                happened.accept(events);
            }
        }

        @Override
        public boolean isClosed() {
            return closed;
        }

        @Override
        public void read() {
            reading = true;
        }

        @Override
        public void write(byte[] bytes) {
            writes.add(bytes.clone());
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                if (secureId != 0) {
                    NativeTls.close(secureId);
                    secureStreams.remove(secureId);
                }
                if (descriptor >= 0) {
                    jebol_net_close(descriptor);
                }
            }
        }

        @Override
        public Endpoints endpoints() {
            int[] ends = secureId != 0 && !closed ? NativeTls.readEnds(secureId) : endsOf(closed ? -1 : descriptor);
            return new Endpoints(formatAddress(ends[0]), ends[1], formatAddress(ends[2]), ends[3]);
        }
    }

    private final class Listening implements Listener, Watched {

        private final int descriptor;
        private final Accepting accepting;
        private final int localPort;
        private boolean closed;

        private Listening(int descriptor, Accepting accepting) {
            this.descriptor = descriptor;
            this.accepting = accepting;
            this.localPort = endsOf(descriptor)[1];
        }

        @Override
        public int descriptor() {
            return descriptor;
        }

        @Override
        public int wanted() {
            return closed ? 0 : READABLE;
        }

        @Override
        public void happened(int happened) {
            for (int client; !closed && (client = jebol_net_accept(descriptor)) >= 0;) {
                Stream accepted = new Stream(client, null, false);
                watched.add(accepted);
                accepted.events = accepting.accepted(accepted);
            }
        }

        @Override
        public boolean isClosed() {
            return closed;
        }

        @Override
        public int localPort() {
            return localPort;
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                jebol_net_close(descriptor);
            }
        }
    }

    private final class TlsEvents implements Watched {

        @Override
        public int descriptor() {
            return NativeTls.eventsDescriptor();
        }

        @Override
        public int wanted() {
            return secureStreams.isEmpty() && secureListeners.isEmpty() ? 0 : READABLE;
        }

        @Override
        public void happened(int happened) {
            drainTlsEvents();
        }

        @Override
        public boolean isClosed() {
            return false;
        }
    }

    private final class SecureListening implements Listener {

        private final int id;
        private final Accepting accepting;
        private boolean closed;

        private SecureListening(int id, Accepting accepting) {
            this.id = id;
            this.accepting = accepting;
        }

        @Override
        public int localPort() {
            return NativeTls.listenerPort(id);
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                secureListeners.remove(id);
                NativeTls.close(id);
            }
        }
    }

    private static final class BoundDatagrams implements Datagrams {

        private final int descriptor;
        private boolean closed;

        private BoundDatagrams(int descriptor) {
            this.descriptor = descriptor;
        }

        @Override
        public int localPort() {
            return endsOf(descriptor)[1];
        }

        @Override
        public void sendTo(String hostName, int portNumber, byte[] bytes) {
            byte[] ipv4 = resolve(hostName)
                    .orElseThrow(() -> new Refused("no-connect", "no host of that name", hostName));
            int sent = jebol_net_send_to(descriptor, Address.ofData(ipv4), portNumber, Address.ofData(bytes),
                    bytes.length);
            if (sent < 0) {
                throw new Refused("write-error", explain(sent), hostName + ":" + portNumber);
            }
        }

        @Override
        public byte[] receive() {
            int[] descriptors = {descriptor};
            int[] wanted = {READABLE};
            int[] happened = new int[1];
            if (jebol_net_poll(Address.ofData(descriptors), Address.ofData(wanted), Address.ofData(happened), 1,
                    LONGEST_DATAGRAM_WAIT) <= 0) {
                return new byte[0];
            }
            byte[] room = new byte[LARGEST_READ];
            int arrived = jebol_net_receive_from(descriptor, Address.ofData(room), room.length);
            if (arrived < 0) {
                throw new Refused("read-error", explain(arrived), String.valueOf(endsOf(descriptor)[1]));
            }
            return Arrays.copyOf(room, arrived);
        }

        @Override
        public boolean isOpen() {
            return !closed;
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                jebol_net_close(descriptor);
            }
        }
    }

    @Import(name = "jebol_bridge_ascii_host_name")
    @Include("jebol_engine.h")
    private static native int jebol_bridge_ascii_host_name(Address name, int length, Address ascii, int capacity);

    @Import(name = "jebol_net_poll_flag")
    @Include("jebol_net.h")
    private static native int jebol_net_poll_flag(int which);

    @Import(name = "jebol_net_poll")
    @Include("jebol_net.h")
    private static native int jebol_net_poll(Address descriptors, Address wanted, Address happened, int count,
                                             int milliseconds);

    @Import(name = "jebol_net_would_block")
    @Include("jebol_net.h")
    private static native int jebol_net_would_block(int problem);

    @Import(name = "jebol_net_connect")
    @Include("jebol_net.h")
    private static native int jebol_net_connect(Address ipv4, int port);

    @Import(name = "jebol_net_connection_error")
    @Include("jebol_net.h")
    private static native int jebol_net_connection_error(int descriptor);

    @Import(name = "jebol_net_listen")
    @Include("jebol_net.h")
    private static native int jebol_net_listen(Address ipv4, int port);

    @Import(name = "jebol_net_accept")
    @Include("jebol_net.h")
    private static native int jebol_net_accept(int descriptor);

    @Import(name = "jebol_net_bind_datagrams")
    @Include("jebol_net.h")
    private static native int jebol_net_bind_datagrams(int port);

    @Import(name = "jebol_net_read")
    @Include("jebol_net.h")
    private static native int jebol_net_read(int descriptor, Address into, int capacity);

    @Import(name = "jebol_net_write")
    @Include("jebol_net.h")
    private static native int jebol_net_write(int descriptor, Address from, int length);

    @Import(name = "jebol_net_send_to")
    @Include("jebol_net.h")
    private static native int jebol_net_send_to(int descriptor, Address ipv4, int port, Address from, int length);

    @Import(name = "jebol_net_receive_from")
    @Include("jebol_net.h")
    private static native int jebol_net_receive_from(int descriptor, Address into, int capacity);

    @Import(name = "jebol_net_close")
    @Include("jebol_net.h")
    private static native int jebol_net_close(int descriptor);

    @Import(name = "jebol_net_ends")
    @Include("jebol_net.h")
    private static native int jebol_net_ends(int descriptor, Address ends);

    @Import(name = "jebol_net_resolve")
    @Include("jebol_net.h")
    private static native int jebol_net_resolve(Address name, Address ipv4);

    @Import(name = "jebol_net_name_address")
    @Include("jebol_net.h")
    private static native int jebol_net_name_address(Address ipv4, Address name, int capacity);

    @Import(name = "jebol_net_host_name")
    @Include("jebol_net.h")
    private static native int jebol_net_host_name(Address name, int capacity);

    @Import(name = "jebol_net_error_text")
    @Include("jebol_net.h")
    private static native int jebol_net_error_text(int problem, Address text, int capacity);
}
