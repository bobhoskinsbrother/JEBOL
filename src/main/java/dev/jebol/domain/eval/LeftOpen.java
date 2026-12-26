package dev.jebol.domain.eval;

import dev.jebol.domain.host.TaskPort;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.PortValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class LeftOpen {

    private final WeakList<Context> ports = new WeakList<>();
    private final WeakList<AutoCloseable> behindHandles = new WeakList<>();
    private final List<TaskPort.Started> tasks = new ArrayList<>();

    public void rememberPort(PortValue port) {
        forgetPort(port);
        ports.add(port.context());
    }

    public void forgetPort(PortValue port) {
        ports.remove(port.context());
    }

    public void rememberTask(TaskPort.Started task) {
        tasks.removeIf(TaskPort.Started::hasEnded);
        tasks.add(task);
    }

    public void rememberIfCloseable(Object behindHandle) {
        if (behindHandle instanceof AutoCloseable closeable) {
            behindHandles.add(closeable);
        }
    }

    public Optional<PortValue> takeNewestPort() {
        return ports.takeNewest().map(PortValue::new);
    }

    public void endTasks() {
        tasks.forEach(TaskPort.Started::end);
        tasks.clear();
    }

    public void closeWhatHandlesHold() {
        for (Optional<AutoCloseable> held = behindHandles.takeNewest(); held.isPresent();
                held = behindHandles.takeNewest()) {
            closeOrLeave(held.get());
        }
    }

    private static void closeOrLeave(AutoCloseable held) {
        try {
            held.close();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception wouldNotClose) {
            return;
        }
    }
}
