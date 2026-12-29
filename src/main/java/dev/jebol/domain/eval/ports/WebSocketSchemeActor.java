package dev.jebol.domain.eval.ports;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.security.PolicyAccess;
import dev.jebol.domain.eval.security.PolicyClass;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.WebSocketPort;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.EndValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.JavaObjectValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class WebSocketSchemeActor extends DefaultNative implements ServesPortActions {

    private final WebSocketPort host;
    private final GrantedServices granted;

    public WebSocketSchemeActor(WebSocketPort host, GrantedServices granted) {
        this.host = host;
        this.granted = granted;
        declare(BlockValue.of(List.of(NoneValue.none(), WordValue.of("internal"))), parametersAsWritten());
    }

    @Override
    public String nativeName() {
        return "the WebSocket actor";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("internal", Set.of(EndValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            throw Raised.of(EvaluationFailure.CANNOT_USE, WordValue.of(nativeName()));
        };
    }

    @Override
    public Optional<Value> answers(String action, List<Value> arguments, Set<String> refinements, Evaluator evaluator) {
        if (!(arguments.getFirst() instanceof PortValue port)) {
            return Optional.empty();
        }
        return switch (action) {
            case "open" -> Optional.of(open(port, evaluator));
            case "open?" -> Optional.of(LogicValue.of(socket(port).filter(SocketEvents::isOpen).isPresent()));
            case "read" -> Optional.of(port);
            case "write" -> Optional.of(write(port, arguments.get(1)));
            case "close" -> Optional.of(close(port));
            default -> Optional.empty();
        };
    }

    private Value open(PortValue port, Evaluator evaluator) {
        granted.require(HostService.WEB);
        if (socket(port).isPresent()) {
            throw Raised.of(EvaluationFailure.ALREADY_OPEN, port.reference());
        }
        if (!(port.reference() instanceof UrlValue address)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, port.reference());
        }
        evaluator.policies().require(PolicyClass.NET, PolicyAccess.EXECUTE,
                Optional.of(WebAddress.asTcpAddress(address.text())));
        BlockValue messages = BlockValue.of(List.of());
        SocketEvents events = new SocketEvents(port, messages, evaluator);
        port.setField("state", JavaObjectValue.of(events));
        port.setField("data", messages);
        try {
            events.connection = host.connect(address.text(), events);
        } catch (IllegalArgumentException refused) {
            port.setField("state", NoneValue.none());
            throw Raised.saying(EvaluationFailure.CANNOT_OPEN, refused.getMessage(), address);
        }
        return port;
    }

    private static Optional<SocketEvents> socket(PortValue port) {
        return port.readFieldValue("state") instanceof JavaObjectValue held
                ? held.held().filter(SocketEvents.class::isInstance).map(SocketEvents.class::cast)
                : Optional.empty();
    }

    private static PortValue write(PortValue port, Value value) {
        SocketEvents connection = socket(port).filter(SocketEvents::isOpen)
                .orElseThrow(() -> Raised.of(EvaluationFailure.NOT_OPEN, port.reference()));
        switch (value) {
            case StringValue text -> connection.connection.send(text.text());
            case BinaryValue binary -> connection.connection.send(binary.asOctets());
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, value);
        }
        connection.report("wrote", () -> {});
        return port;
    }

    private static PortValue close(PortValue port) {
        socket(port).ifPresent(connection -> {
            port.setField("state", NoneValue.none());
            connection.connection.close();
        });
        return port;
    }

    private static final class SocketEvents implements WebSocketPort.Events {
        private final PortValue port;
        private final BlockValue messages;
        private final Evaluator evaluator;
        private WebSocketPort.Connection connection;

        private SocketEvents(PortValue port, BlockValue messages, Evaluator evaluator) {
            this.port = port;
            this.messages = messages;
            this.evaluator = evaluator;
        }

        private boolean isOpen() {
            return connection != null && connection.isOpen();
        }

        private void report(String kind, Runnable beforeWaking) {
            evaluator.postbox().post(port, kind, beforeWaking);
            evaluator.ports().pause().wake();
        }

        @Override
        public void connected() {
            report("connect", () -> {});
        }

        private void arrived(Value message) {
            report("read", () -> messages.storage().insertAt(messages.storage().length() + 1, message));
        }

        @Override
        public void textArrived(String text) {
            arrived(StringValue.of(text));
        }

        @Override
        public void binaryArrived(byte[] binary) {
            arrived(BinaryValue.ofBytes(binary));
        }

        @Override
        public void closed() {
            report("close", () -> {
                if (socket(port).orElse(null) == this) {
                    port.setField("state", NoneValue.none());
                }
            });
        }

        @Override
        public void refused(String reason) {
            evaluator.postbox().postCarrying(port, "error", StringValue.of(reason));
            evaluator.ports().pause().wake();
        }
    }
}
