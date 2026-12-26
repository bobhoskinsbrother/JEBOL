package dev.jebol.adapter.host;

import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.JvmDigests;
import dev.jebol.domain.host.OutputPort;

public final class JavaHost {

    public HostPorts ports() {
        return HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withDigests(new JvmDigests())
                .withMachine(new JavaMachine())
                .withPause(new WakeablePause());
    }

    public Interpreter create() {
        return Interpreter.createOn(ports(), OutputPort.discard(), Bounds.standard());
    }

    public Interpreter withBounds(Bounds bounds) {
        return Interpreter.createOn(ports(), OutputPort.discard(), bounds);
    }

    public Interpreter createWithOutput(OutputPort output) {
        return Interpreter.createOn(ports(), output, Bounds.standard());
    }

    public Interpreter createWithOutput(OutputPort output, Bounds bounds) {
        return Interpreter.createOn(ports(), output, bounds);
    }
}
