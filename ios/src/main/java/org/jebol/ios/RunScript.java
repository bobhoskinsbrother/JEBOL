package org.jebol.ios;

import org.jebol.adapter.host.ClasspathFiles;
import org.jebol.adapter.host.PropertiesMachine;
import org.jebol.domain.host.HostPorts;

import java.util.Properties;

public final class RunScript {

    private RunScript() {
    }

    public static void main(String[] arguments) {
        DescriptorOutput.replaceConsoleStreams();
        SystemZone.becomeDefault();
        Properties properties = new Properties();
        properties.putAll(System.getProperties());
        properties.setProperty("os.name", SystemName.read());
        HostPorts host = HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withMachine(new PropertiesMachine(properties))
                .withDigests(new NativeDigests())
                .withCharacterSets(new NativeCharacterSets())
                .withPause(new SlicedPause());
        if (arguments.length == 1 && arguments[0].equals("--bridge")) {
            BridgeRun.run(host);
        } else {
            ScriptRun.run(host, arguments);
        }
    }
}
