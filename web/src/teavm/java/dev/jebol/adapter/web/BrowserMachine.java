package dev.jebol.adapter.web;

import dev.jebol.adapter.host.PropertiesMachine;
import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.value.Value;
import org.teavm.jso.JSBody;

final class BrowserMachine implements MachinePort {

    private final MachinePort machine = new PropertiesMachine();

    @Override
    public boolean isStackNearlyFull() {
        return !hasStackToSpare();
    }

    @JSBody(script = "return jebolHasStackToSpare();")
    private static native boolean hasStackToSpare();

    @Override
    public String operatingSystem() {
        return machine.operatingSystem();
    }

    @Override
    public char fileSeparator() {
        return machine.fileSeparator();
    }

    @Override
    public String homeDirectory() {
        return machine.homeDirectory();
    }

    @Override
    public String currentDirectory() {
        return machine.currentDirectory();
    }

    @Override
    public long processNumber() {
        return machine.processNumber();
    }

    @Override
    public Value launcherFor(String root, String dataDirectory) {
        return machine.launcherFor(root, dataDirectory);
    }
}
