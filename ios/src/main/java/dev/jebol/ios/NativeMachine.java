package dev.jebol.ios;

import dev.jebol.adapter.host.PropertiesMachine;
import dev.jebol.domain.host.MachinePort;
import dev.jebol.domain.value.Value;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.util.Properties;

final class NativeMachine implements MachinePort {

    private final PropertiesMachine properties;

    NativeMachine(Properties reported) {
        this.properties = new PropertiesMachine(reported);
    }

    @Override
    public String operatingSystem() {
        return properties.operatingSystem();
    }

    @Override
    public char fileSeparator() {
        return properties.fileSeparator();
    }

    @Override
    public String homeDirectory() {
        return properties.homeDirectory();
    }

    @Override
    public String currentDirectory() {
        return properties.currentDirectory();
    }

    @Override
    public long processNumber() {
        return jebol_process_number();
    }

    @Override
    public Value launcherFor(String root, String dataDirectory) {
        return properties.launcherFor(root, dataDirectory);
    }

    @Import(name = "jebol_process_number")
    @Include("jebol_native.h")
    private static native long jebol_process_number();
}
