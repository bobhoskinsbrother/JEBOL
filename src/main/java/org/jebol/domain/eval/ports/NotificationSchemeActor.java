package org.jebol.domain.eval.ports;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.Postbox;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;
import org.jebol.domain.host.PausePort;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.EndValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.JavaObjectValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class NotificationSchemeActor extends DefaultNative implements ServesPortActions {

    private static final String ARGUMENT_NOTHING_CAN_FILL = "internal";
    private static final String SERVICE_WORD = "notifications";
    private static final String OPEN_MARK = "notification-port-open";
    private static final Set<String> SPEC_FIELDS = Set.of("title", "body", "tag");

    private final GrantedServices granted;
    private final List<PortValue> openPorts = new ArrayList<>();
    private final Map<String, PortValue> shownByOpenPort = new HashMap<>();
    private final Deque<String> clicksWaitingForAPort = new ArrayDeque<>();
    private Optional<Postbox> postbox = Optional.empty();
    private Optional<PausePort> pause = Optional.empty();
    private boolean hearing;

    public NotificationSchemeActor(GrantedServices granted) {
        this.granted = granted;
        declare(BlockValue.of(List.of(NoneValue.none(), WordValue.of(ARGUMENT_NOTHING_CAN_FILL))),
                parametersAsWritten());
    }

    @Override
    public String nativeName() {
        return "the notification actor";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of(ARGUMENT_NOTHING_CAN_FILL, Set.of(EndValue.TYPE)));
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
        return Optional.of(switch (action) {
            case "open" -> open(port, evaluator);
            case "write" -> show(port, arguments.get(1), evaluator);
            case "close" -> close(port, evaluator);
            case "open?" -> LogicValue.of(isOpen(port));
            default -> throw Raised.of(EvaluationFailure.NO_PORT_ACTION, SetWordValue.of(action));
        });
    }

    private Value open(PortValue port, Evaluator evaluator) {
        granted.require(HostService.NOTIFICATIONS);
        if (isOpen(port)) {
            throw Raised.of(EvaluationFailure.ALREADY_OPEN, portReference(port));
        }
        port.setField("state", JavaObjectValue.of(OPEN_MARK));
        synchronized (this) {
            openPorts.add(port);
        }
        startHearing(evaluator);
        synchronized (this) {
            while (!clicksWaitingForAPort.isEmpty()) {
                postAnswer(port, "active", clicksWaitingForAPort.poll());
            }
        }
        return port;
    }

    private void startHearing(Evaluator evaluator) {
        if (hearing) {
            return;
        }
        hearing = true;
        postbox = Optional.of(evaluator.postbox());
        pause = Optional.of(evaluator.ports().pause());
        evaluator.ports().notifications().hear(new NotificationAnswers() {

            @Override
            public void clicked(String key) {
                answer(key, "active", true);
            }

            @Override
            public void dismissed(String key) {
                answer(key, "close", false);
            }
        });
    }

    private synchronized void answer(String key, String eventType, boolean keptUntilAPortOpens) {
        PortValue showedIt = shownByOpenPort.remove(key);
        Optional<PortValue> hearer = Optional.ofNullable(showedIt).or(() -> openPorts.stream().findFirst());
        if (hearer.isPresent()) {
            postAnswer(hearer.get(), eventType, key);
        } else if (keptUntilAPortOpens) {
            clicksWaitingForAPort.add(key);
        }
    }

    private void postAnswer(PortValue port, String eventType, String key) {
        Value tag = Notification.tagIn(key).<Value>map(StringValue::of).orElseGet(NoneValue::none);
        postbox.ifPresent(box -> {
            if (tag instanceof NoneValue) {
                box.post(port, eventType);
            } else {
                box.postCarrying(port, eventType, tag);
            }
        });
        pause.ifPresent(PausePort::wake);
    }

    private Value show(PortValue port, Value spec, Evaluator evaluator) {
        granted.require(HostService.NOTIFICATIONS);
        Notification asked = readSpec(spec, evaluator);
        try {
            evaluator.ports().notifications().show(asked);
        } catch (NotificationPort.Unreachable unreachable) {
            throw Raised.saying(EvaluationFailure.NO_SERVICE, SERVICE_WORD + ": " + unreachable.getMessage(),
                    WordValue.of(SERVICE_WORD));
        } catch (NotificationPort.RefusedByUser refused) {
            throw Raised.of(EvaluationFailure.CANNOT_OPEN, portReference(port), StringValue.of(refused.getMessage()));
        }
        if (isOpen(port)) {
            synchronized (this) {
                shownByOpenPort.put(asked.key(), port);
            }
        }
        return port;
    }

    private Notification readSpec(Value spec, Evaluator evaluator) {
        if (!(spec instanceof AnyBlockValue block)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, spec);
        }
        List<Value> reduced = evaluator.reduceLeavingSetWords(block);
        Map<String, String> fields = new HashMap<>();
        for (int at = 0; at < reduced.size(); at += 2) {
            if (!(reduced.get(at) instanceof SetWordValue field) || !SPEC_FIELDS.contains(field.canonical())
                    || at + 1 >= reduced.size() || !(reduced.get(at + 1) instanceof StringValue text)) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, spec);
            }
            fields.put(field.canonical(), text.form());
        }
        String title = fields.getOrDefault("title", "");
        if (title.isEmpty()) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, spec);
        }
        String key = Optional.ofNullable(fields.get("tag"))
                .map(Notification::keyForTag)
                .orElseGet(Notification::keyForUntagged);
        return new Notification(key, title, Optional.ofNullable(fields.get("body")));
    }

    private Value close(PortValue port, Evaluator evaluator) {
        List<String> stillShown = new ArrayList<>();
        synchronized (this) {
            openPorts.remove(port);
            shownByOpenPort.entrySet().removeIf(shown -> {
                if (shown.getValue() == port) {
                    stillShown.add(shown.getKey());
                    return true;
                }
                return false;
            });
        }
        stillShown.forEach(evaluator.ports().notifications()::takeBack);
        port.setField("state", NoneValue.none());
        return port;
    }

    private boolean isOpen(PortValue port) {
        return port.readFieldValue("state") instanceof JavaObjectValue held
                && OPEN_MARK.equals(held.held().orElse(null));
    }

    private Value portReference(PortValue port) {
        return port.readFieldValue("spec") instanceof ObjectValue spec
                ? spec.readFieldValue("ref")
                : NoneValue.none();
    }
}
