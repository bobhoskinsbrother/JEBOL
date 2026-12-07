package org.jebol.domain.eval;

import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

public final class Postbox {

    public interface CallbackAnswer {

        void answer(Value value);

        void fail(RuntimeException failure);
    }

    public record PortEvent(PortValue port, String eventType, Runnable beforeQueueing, Optional<Value> carried) {
    }

    private static final Runnable NOTHING_BEFORE_QUEUEING = () -> {
    };

    public record Callback(ObjectValue target, String word, List<Value> arguments, CallbackAnswer answer) {
    }

    private final Queue<PortEvent> events = new ConcurrentLinkedQueue<>();

    private final Queue<Callback> callbacks = new ConcurrentLinkedQueue<>();

    public void post(PortValue port, String eventType) {
        events.add(new PortEvent(port, eventType, NOTHING_BEFORE_QUEUEING, Optional.empty()));
    }

    public void post(PortValue port, String eventType, Runnable beforeQueueing) {
        events.add(new PortEvent(port, eventType, beforeQueueing, Optional.empty()));
    }

    public void postCarrying(PortValue port, String eventType, Value carried) {
        events.add(new PortEvent(port, eventType, NOTHING_BEFORE_QUEUEING, Optional.of(carried)));
    }

    public void callBack(ObjectValue target, String word, List<Value> arguments, CallbackAnswer answer) {
        callbacks.add(new Callback(target, word, List.copyOf(arguments), answer));
    }

    public boolean isHoldingAnything() {
        return !events.isEmpty() || !callbacks.isEmpty();
    }

    void deliverEachEvent(Consumer<PortEvent> delivering) {
        PortEvent next;
        while ((next = events.poll()) != null) {
            delivering.accept(next);
        }
    }

    void deliverEachCallback(Consumer<Callback> delivering) {
        Callback next;
        while ((next = callbacks.poll()) != null) {
            delivering.accept(next);
        }
    }
}
