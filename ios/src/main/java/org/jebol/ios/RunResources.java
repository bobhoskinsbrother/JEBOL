package org.jebol.ios;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.domain.host.BackgroundPort;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.WholeConnectionTls;

import java.nio.file.Path;
import java.util.List;

final class RunResources implements AutoCloseable {

    private final FileSystemPort files;
    private final WholeConnectionTls secure = new WholeConnectionTls();
    private final NativeSockets sockets;
    private final NativePause pause;

    RunResources(HostPorts host, Path root, BridgeFirings firings) {
        files = FileSystemPort.rootFileSystem(root);
        sockets = new NativeSockets(secure, host.digests());
        pause = new NativePause(sockets, firings::hear);
    }

    NativePause pause() {
        return pause;
    }

    HostPorts attachTo(HostPorts host, BackgroundPort background) {
        HostPorts ports = host.withFiles(files).withNetwork(sockets).withPause(pause).withBackground(background);
        return SecureHost.addTls(ports, secure, List.of());
    }

    @Override
    public void close() {
        files.letGoOfEveryHeldFile();
        sockets.closeEverything();
    }
}
