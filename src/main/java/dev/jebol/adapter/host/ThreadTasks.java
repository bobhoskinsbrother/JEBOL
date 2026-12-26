package dev.jebol.adapter.host;

import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.eval.Crossing;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.TaskPort;

import java.util.function.Supplier;

public final class ThreadTasks implements TaskPort {

    private final Bounds bounds;
    private final Supplier<HostPorts> childPorts;

    public ThreadTasks(Bounds bounds, Supplier<HostPorts> childPorts) {
        this.bounds = bounds;
        this.childPorts = childPorts;
    }

    @Override
    public Started runBody(Crossing body, OutputPort output) {
        Interpreter interpreter = Interpreter.createOn(childPorts.get(), output, bounds.withoutTimeLimit());
        Crossing.CrossedCopy copy = interpreter.receive(body);
        DaemonThreads.start("jebol-task", () -> runThenClose(interpreter, copy));
        return new Started() {
            @Override
            public void end() {
                interpreter.close();
            }

            @Override
            public boolean hasEnded() {
                return interpreter.isClosed();
            }
        };
    }

    private static void runThenClose(Interpreter interpreter, Crossing.CrossedCopy copy) {
        try {
            interpreter.runReceived(copy);
        } finally {
            interpreter.close();
        }
    }
}
