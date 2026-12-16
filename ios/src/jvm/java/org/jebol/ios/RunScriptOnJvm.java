package org.jebol.ios;

import org.jebol.adapter.host.ClasspathFiles;
import org.jebol.adapter.host.PropertiesMachine;
import org.jebol.adapter.host.WakeablePause;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.JvmDigests;

import java.util.Properties;

public final class RunScriptOnJvm {

    private static final String SYSTEM_THE_NATIVE_SIDE_REPORTS = "JEBOL_NATIVE_SYSTEM_NAME";

    private RunScriptOnJvm() {
    }

    public static void main(String[] arguments) {
        ScriptRun.run(HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withMachine(new PropertiesMachine(propertiesAsTheNativeSideReports()))
                .withDigests(new JvmDigests())
                .withPause(new WakeablePause()), arguments);
    }

    private static Properties propertiesAsTheNativeSideReports() {
        Properties properties = new Properties();
        properties.putAll(System.getProperties());
        String nativeSystem = System.getenv(SYSTEM_THE_NATIVE_SIDE_REPORTS);
        if (nativeSystem != null) {
            properties.setProperty("os.name", nativeSystem);
        }
        return properties;
    }
}
