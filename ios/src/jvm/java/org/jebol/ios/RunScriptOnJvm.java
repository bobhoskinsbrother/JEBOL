package org.jebol.ios;

import org.jebol.adapter.host.ClasspathFiles;
import org.jebol.adapter.host.PropertiesMachine;
import org.jebol.adapter.host.WakeablePause;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.JvmDigests;

public final class RunScriptOnJvm {

    private RunScriptOnJvm() {
    }

    public static void main(String[] arguments) {
        ScriptRun.run(HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withMachine(new PropertiesMachine())
                .withDigests(new JvmDigests())
                .withPause(new WakeablePause()), arguments);
    }
}
