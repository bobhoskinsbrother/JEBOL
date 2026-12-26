package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.LeftOpen;
import dev.jebol.domain.eval.Postbox;
import dev.jebol.domain.host.NetworkPort;
import dev.jebol.domain.host.PausePort;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.EventCatalogue;
import dev.jebol.domain.value.EventValue;
import dev.jebol.domain.value.GetWordValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.JavaObjectValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

public final class TcpPort {

    private static final int CLIENT_DEFAULT_PORT = 80;
    private static final int LISTENER_DEFAULT_PORT = 8000;
    private static final int OPEN_FAILED = -12;
    private static final int IPV4_SEGMENTS = 4;
    private static final List<String> FIELDS_IN_ORDER = List.of("local-ip", "local-port", "remote-ip", "remote-port");
    private static final String HTTP = "http";
    private static final String READ = "read";
    private static final String WROTE = "wrote";
    private static final String CLEARTEXT_REFUSED =
            "the platform's network security policy refuses cleartext traffic to this host";

    public PortValue open(PortValue port, Evaluator evaluator) {
        Optional<Connecting> held = findConnectingBehind(port);
        if (held.isPresent() && held.get().isOpen()) {
            return connectLookedUp(port, held.get(), evaluator);
        }
        Connecting connecting = new Connecting();
        port.setField("state", JavaObjectValue.of(connecting));
        Value host = readSpecField(port, "host");
        NetworkPort network = evaluator.ports().network();
        refuseForbiddenCleartext(port, host, network);
        switch (host) {
            case AnyStringValue named when !named.text().isEmpty() -> lookUp(port, connecting, named.text(), evaluator);
            case TupleValue address -> {
                connecting.markOpen();
                connecting.address = writeDotted(address);
                connectLookedUp(port, connecting, evaluator);
            }
            default -> {
                int number = readPortNumber(port, LISTENER_DEFAULT_PORT);
                connecting.address = readListeningAddress(port);
                connecting.listener = runThroughNetwork(() -> network.listen(connecting.address, number, client -> {
                    PortEvents events = new PortEvents(evaluator);
                    connecting.keepUntilTaken(new Accepted(client, events));
                    events.post(port, "accept");
                    return events;
                }));
                connecting.markOpen();
            }
        }
        return port;
    }

    static UrlValue addressToOpen(PortValue port) {
        String host = switch (readSpecField(port, "host")) {
            case AnyStringValue named -> named.text();
            case TupleValue address -> writeDotted(address);
            default -> "";
        };
        int number = readPortNumber(port, host.isEmpty() ? LISTENER_DEFAULT_PORT : CLIENT_DEFAULT_PORT);
        return UrlValue.of("tcp://" + host + ":" + number);
    }

    private static String readListeningAddress(PortValue port) {
        return switch (readSpecField(port, "listen")) {
            case NoneValue none -> NetworkPort.EVERY_ADDRESS;
            case TupleValue address when address.segments().length == IPV4_SEGMENTS -> writeDotted(address);
            case Value other -> throw Raised.of(EvaluationFailure.INVALID_SPEC, other);
        };
    }

    private static void refuseForbiddenCleartext(PortValue port, Value host, NetworkPort network) {
        if (!(port.readFieldValue("parent") instanceof PortValue parent) || !parent.schemeName().equals(HTTP)) {
            return;
        }
        String named = switch (host) {
            case AnyStringValue written -> written.text();
            case TupleValue address -> writeDotted(address);
            default -> "";
        };
        if (!named.isEmpty() && !network.allowsCleartextTo(named)) {
            Value reference = parent.reference();
            throw new Raised(ErrorValue.of(ErrorCategory.ACCESS, "no-connect",
                    "cannot connect: " + (reference instanceof AnyStringValue url ? url.text() : named)
                            + " reason: " + CLEARTEXT_REFUSED,
                    reference, StringValue.of(CLEARTEXT_REFUSED)));
        }
    }

    private void lookUp(PortValue port, Connecting connecting, String written, Evaluator evaluator) {
        NetworkPort network = evaluator.ports().network();
        connecting.markOpen();
        Optional<String> ascii = runThroughNetwork(() -> network.asciiHostName(written));
        PortEvents events = new PortEvents(evaluator);
        if (ascii.isEmpty()) {
            events.post(port, "error");
            return;
        }
        runThroughNetwork(() -> {
            network.lookUp(ascii.get(), new NetworkPort.Lookup() {

                @Override
                public void found(String ipv4Address) {
                    events.post(port, "lookup", () -> connecting.address = ipv4Address);
                }

                @Override
                public void missing(String why) {
                    events.post(port, "error");
                }
            });
            return Boolean.TRUE;
        });
    }

    private PortValue connectLookedUp(PortValue port, Connecting connecting, Evaluator evaluator) {
        if (connecting.address == null || connecting.connection != null || connecting.listener != null) {
            return port;
        }
        PortEvents events = new PortEvents(evaluator);
        events.owner = port;
        int number = readPortNumber(port, CLIENT_DEFAULT_PORT);
        connecting.connection = runThroughNetwork(() -> evaluator.ports().network().connect(
                connecting.address, number, events.reportingConnectionTo(connecting)));
        return port;
    }

    public Value read(PortValue port) {
        Connecting connecting = requireConnected(port);
        connecting.connection.read();
        return port;
    }

    public Value write(PortValue port, Value data) {
        requireConnected(port).send(port, data);
        return port;
    }

    public Value close(PortValue port) {
        findConnectingBehind(port).ifPresent(Connecting::close);
        return port;
    }

    public boolean isConnectedOrListening(PortValue port) {
        return findConnectingBehind(port).map(Connecting::isConnectedOrListening).orElse(false);
    }

    public static boolean isTcp(Value value) {
        return value instanceof PortValue port && port.schemeName().equals("tcp");
    }

    public static Value takeAccepted(PortValue listening, Value position, LeftOpen leftOpen) {
        Connecting connecting = findConnectingBehind(listening)
                .filter(Connecting::isOpen)
                .orElseThrow(() -> Raised.of(EvaluationFailure.NOT_OPEN, listening.reference()));
        if (!(position instanceof IntegerValue(long index)) || index != 1) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, position);
        }
        PortValue client = takeAccepted(listening, connecting);
        leftOpen.rememberPort(client);
        return client;
    }

    private static PortValue takeAccepted(PortValue listening, Connecting connecting) {
        Accepted next = connecting.accepted.poll();
        if (next == null) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, IntegerValue.of(1));
        }
        PortValue client = copyPort(listening);
        client.setField("data", NoneValue.none());
        Connecting clientsState = new Connecting();
        clientsState.markOpen();
        clientsState.connection = next.connection();
        clientsState.connected = true;
        client.setField("state", JavaObjectValue.of(clientsState));
        next.events().owner = client;
        next.events().reportTo(clientsState);
        return client;
    }

    public Value query(PortValue port, Value field) {
        Connecting connecting = findConnectingBehind(port)
                .orElseThrow(() -> Raised.of(EvaluationFailure.NOT_OPEN, StringValue.of(port.schemeName())));
        NetworkPort.Endpoints endpoints = connecting.endpoints();
        if (field instanceof AnyWordValue word) {
            return answerField(endpoints, word.canonical(), field);
        }
        if (field instanceof AnyBlockValue asked) {
            List<Value> answers = new ArrayList<>();
            for (Value each : asked.remaining()) {
                if (!(each instanceof AnyWordValue word)) {
                    throw Raised.of(EvaluationFailure.INVALID_ARG, each);
                }
                if (!(each instanceof GetWordValue)) {
                    answers.add(SetWordValue.of(word.canonical()));
                }
                answers.add(answerField(endpoints, word.canonical(), each));
            }
            return BlockValue.of(answers);
        }
        return describeAll(endpoints);
    }

    private ObjectValue describeAll(NetworkPort.Endpoints endpoints) {
        Context info = Context.root();
        for (String name : FIELDS_IN_ORDER) {
            info.register(name, answerField(endpoints, name, NoneValue.none()));
        }
        return new ObjectValue(info);
    }

    private Value answerField(NetworkPort.Endpoints endpoints, String name, Value asked) {
        return switch (name) {
            case "remote-ip" -> readDotted(endpoints.remoteAddress());
            case "remote-port" -> IntegerValue.of(endpoints.remotePort());
            case "local-ip" -> readDotted(endpoints.localAddress());
            case "local-port" -> IntegerValue.of(endpoints.localPort());
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
        };
    }

    private Connecting requireConnected(PortValue port) {
        Connecting connecting = findConnectingBehind(port)
                .filter(Connecting::isOpen)
                .orElseThrow(() -> Raised.of(EvaluationFailure.NOT_OPEN, StringValue.of(port.schemeName())));
        if (!connecting.connected) {
            throw Raised.of(EvaluationFailure.NOT_CONNECTED, port);
        }
        return connecting;
    }

    private static Optional<Connecting> findConnectingBehind(PortValue port) {
        return port.readFieldValue("state") instanceof JavaObjectValue carried
                && carried.held().orElse(null) instanceof Connecting connecting
                ? Optional.of(connecting)
                : Optional.empty();
    }

    private static PortValue copyPort(PortValue port) {
        return new PortValue(((ObjectValue) new ObjectValue(port.context()).copy(false, Set.of())).context());
    }

    private static Value readSpecField(PortValue port, String name) {
        if (port.readFieldValue("spec") instanceof ObjectValue(Context context) && context.holds(name)) {
            return context.ownSlotFor(name).value();
        }
        return NoneValue.none();
    }

    private static int readPortNumber(PortValue port, int otherwise) {
        return readSpecField(port, "port") instanceof IntegerValue(long magnitude) ? (int) magnitude : otherwise;
    }

    private static String writeDotted(TupleValue address) {
        return String.join(".", Arrays.stream(address.segments()).mapToObj(String::valueOf).collect(Lists.snapshot()));
    }

    private static Value readDotted(String address) {
        try {
            return TupleValue.of(Arrays.stream(address.split("\\.")).mapToInt(Integer::parseInt).toArray());
        } catch (NumberFormatException notIpv4) {
            return TupleValue.of(0, 0, 0, 0);
        }
    }

    private static <T> T runThroughNetwork(java.util.function.Supplier<T> operation) {
        try {
            return operation.get();
        } catch (NetworkPort.Refused refused) {
            throw new Raised(ErrorValue.of(ErrorCategory.ACCESS,
                    refused.errorId(), refused.getMessage(),
                    StringValue.of(refused.subject()),
                    IntegerValue.of(OPEN_FAILED)));
        }
    }

    private static void appendToData(PortValue port, byte[] bytes) {
        if (!(port.readFieldValue("data") instanceof BinaryValue held)) {
            port.setField("data", BinaryValue.ofBytes(bytes));
            return;
        }
        BinaryValue arrived = BinaryValue.ofBytes(bytes);
        for (int at = arrived.index(); at <= arrived.storageLength(); at++) {
            held.storage().append(arrived.storage().at(at));
        }
    }

    void changeDataFor(PortValue port, EventValue event) {
        findConnectingBehind(port).ifPresent(connecting -> connecting.changeDataFor(port, event));
    }

    private record Accepted(NetworkPort.Connection connection, PortEvents events) {
    }

    private record DataChange(String eventType, Consumer<PortValue> change) {

        private boolean isFor(EventValue event) {
            return EventCatalogue.findTypeIndexOf(eventType).equals(Optional.of(event.typeIndex()));
        }
    }

    private static final class Connecting {

        private volatile String address;
        private volatile NetworkPort.Connection connection;
        private volatile NetworkPort.Listener listener;
        private final Queue<Accepted> accepted = new ConcurrentLinkedQueue<>();
        private final Queue<DataChange> changes = new ArrayDeque<>();
        private Value messageBeingSent = NoneValue.none();
        private volatile boolean closed;
        private boolean open;
        private boolean connected;

        private void send(PortValue port, Value message) {
            messageBeingSent = message;
            port.setField("data", message);
            connection.write(message.asOctets());
        }

        private void changeDataFor(PortValue port, EventValue event) {
            DataChange next = changes.peek();
            if (next != null && next.isFor(event)) {
                changes.remove().change().accept(port);
            }
        }

        private void receive(PortValue port, byte[] bytes) {
            if (holdsMessageBeingSent(port)) {
                port.setField("data", NoneValue.none());
            }
            appendToData(port, bytes);
        }

        private void forgetSentMessage(PortValue port) {
            if (holdsMessageBeingSent(port)) {
                port.setField("data", NoneValue.none());
            }
        }

        private boolean holdsMessageBeingSent(PortValue port) {
            return port.readFieldValue("data") == messageBeingSent;
        }

        private void keepUntilTaken(Accepted client) {
            accepted.add(client);
            if (closed) {
                closeUntakenClients();
            }
        }

        private void closeUntakenClients() {
            for (Accepted client = accepted.poll(); client != null; client = accepted.poll()) {
                client.connection().close();
            }
        }

        private void markOpen() {
            open = true;
        }

        private boolean isOpen() {
            return open;
        }

        private boolean isConnectedOrListening() {
            return open && (connected || listener != null);
        }

        private void close() {
            if (!open) {
                return;
            }
            open = false;
            connected = false;
            if (connection != null) {
                connection.close();
            }
            if (listener != null) {
                listener.close();
            }
            closed = true;
            closeUntakenClients();
        }

        private NetworkPort.Endpoints endpoints() {
            if (listener != null) {
                return new NetworkPort.Endpoints(address, listener.localPort(), "0.0.0.0", 0);
            }
            if (connection != null) {
                return connection.endpoints();
            }
            return new NetworkPort.Endpoints("0.0.0.0", 0, address == null ? "0.0.0.0" : address, 0);
        }
    }

    private static final class PortEvents implements NetworkPort.ConnectionEvents {

        private final Postbox postbox;
        private final PausePort pause;
        private volatile PortValue owner;
        private volatile Connecting state;

        private PortEvents(Evaluator evaluator) {
            this.postbox = evaluator.postbox();
            this.pause = evaluator.ports().pause();
        }

        private NetworkPort.ConnectionEvents reportingConnectionTo(Connecting connecting) {
            state = connecting;
            return this;
        }

        private void reportTo(Connecting connecting) {
            state = connecting;
        }

        private void post(PortValue port, String eventType) {
            post(port, eventType, () -> {
            });
        }

        private void post(PortValue port, String eventType, Runnable beforeQueueing) {
            postbox.post(port, eventType, beforeQueueing);
            pause.wake();
        }

        @Override
        public void connected() {
            post(owner, "connect", () -> state.connected = true);
        }

        @Override
        public void arrived(byte[] bytes) {
            Connecting reading = state;
            post(owner, READ, () -> reading.changes.add(new DataChange(READ, port -> reading.receive(port, bytes))));
        }

        @Override
        public void wrote() {
            Connecting writing = state;
            post(owner, WROTE, () -> writing.changes.add(new DataChange(WROTE, writing::forgetSentMessage)));
        }

        @Override
        public void closed() {
            post(owner, "close");
        }

        @Override
        public void failed(String why) {
            post(owner, "error");
        }
    }
}
