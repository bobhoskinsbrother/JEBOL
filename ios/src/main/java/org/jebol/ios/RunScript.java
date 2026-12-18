package org.jebol.ios;

import org.jebol.adapter.host.ClasspathFiles;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.WholeConnectionTls;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

public final class RunScript {

    private static final int AUTHORITIES_ARGUMENT = 2;

    private RunScript() {
    }

    public static void main(String[] arguments) {
        DescriptorOutput.replaceConsoleStreams();
        SystemZone.becomeDefault();
        Properties properties = new Properties();
        properties.putAll(System.getProperties());
        properties.setProperty("os.name", SystemName.read());
        NativeDigests digests = new NativeDigests();
        WholeConnectionTls secure = new WholeConnectionTls();
        NativeSockets sockets = new NativeSockets(secure, digests);
        HostPorts host = HostPorts.none()
                .withCarriedFiles(new ClasspathFiles())
                .withMachine(new NativeMachine(properties))
                .withDigests(digests)
                .withCharacterSets(new NativeCharacterSets())
                .withImages(new NativeImages())
                .withNetwork(sockets)
                .withPause(new SlicedPause(sockets));
        if (arguments.length == 1 && arguments[0].equals("--bridge")) {
            BridgeRun.run(host);
        } else {
            ScriptRun.run(SecureHost.addTls(host, secure, readAuthoritiesArgument(arguments)), arguments);
        }
    }

    private static List<byte[]> readAuthoritiesArgument(String[] arguments) {
        if (arguments.length < AUTHORITIES_ARGUMENT + 1) {
            return List.of();
        }
        try {
            return SecureHost.readAuthorities(Path.of(arguments[AUTHORITIES_ARGUMENT]));
        } catch (IOException unreadable) {
            System.out.println("cannot read the authorities in " + arguments[AUTHORITIES_ARGUMENT] + ": "
                    + unreadable.getMessage());
            return List.of();
        }
    }
}
