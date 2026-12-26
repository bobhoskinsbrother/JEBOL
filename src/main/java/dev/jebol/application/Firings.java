package dev.jebol.application;

import dev.jebol.domain.host.BackgroundPort;
import dev.jebol.domain.host.Fired;

import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public final class Firings {

    private final Queue<Fired> heard = new ConcurrentLinkedQueue<>();
    private final AtomicInteger runningApps = new AtomicInteger();

    public Optional<ScriptOutcome> dispatch(Fired fired, BackgroundPort background, Supplier<Interpreter> headless) {
        if (hasRunningApp()) {
            enqueue(fired);
            return Optional.empty();
        }
        return background.scriptOf(fired).map(script -> runHeadless(new Fired(fired.kind(), fired.name(), true),
                script, headless));
    }

    private ScriptOutcome runHeadless(Fired started, String script, Supplier<Interpreter> headless) {
        enqueue(started);
        try (Interpreter interpreter = headless.get()) {
            return interpreter.run("do %/" + script.replaceFirst("^/+", ""));
        } finally {
            heard.removeIf(each -> each == started);
        }
    }

    public void enqueue(Fired fired) {
        heard.add(fired);
    }

    public Optional<Fired> takeFired() {
        return Optional.ofNullable(heard.poll());
    }

    public boolean hasRunningApp() {
        return runningApps.get() > 0;
    }

    public void registerRunningApp() {
        runningApps.incrementAndGet();
    }

    public void unregisterRunningApp() {
        runningApps.decrementAndGet();
    }
}
