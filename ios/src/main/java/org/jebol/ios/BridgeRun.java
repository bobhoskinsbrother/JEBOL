package org.jebol.ios;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.OneSurfaceScreen;
import org.jebol.application.ScriptOutcome;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.WholeConnectionTls;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

final class BridgeRun {

    private BridgeRun() {
    }

    static void run(HostPorts host) {
        Path root = Path.of(NativeBridge.root());
        NativeBridge.ready();
        for (int length; (length = NativeBridge.nextLength()) != -1;) {
            if (length == -2) {
                NativeInterruptions.collectIfRequested();
            } else {
                runNext(host, root, length);
            }
        }
    }

    static Bounds bounds() {
        return Bounds.standard().withTimeLimit(Duration.ofMinutes(10))
                .grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY).grant(HostService.CLOCK)
                .grant(HostService.WINDOWS).grant(HostService.NAVIGATION).grant(HostService.NETWORK)
                .grant(HostService.CERTIFICATES);
    }

    private static void runNext(HostPorts host, Path root, int length) {
        FileSystemPort files = FileSystemPort.rootFileSystem(root);
        WholeConnectionTls secure = new WholeConnectionTls();
        NativeSockets sockets = new NativeSockets(secure, host.digests());
        String conclusion = "FAILED";
        try {
            String source = NativeBridge.source(length);
            NativePause pause = new NativePause(sockets);
            OneSurfaceScreen screen = BridgeViewer.showOn(host.carriedFiles());
            HostPorts ports = host.withFiles(files).withNetwork(sockets).withPause(pause).withScreen(screen);
            Interpreter interpreter = Interpreter.createOn(SecureHost.addTls(ports, secure, List.of()),
                    NativeBridge::print, bounds());
            pause.whenEscaping(interpreter::escape);
            ScriptOutcome outcome = interpreter.run(source);
            conclusion = outcome.conclusion().name();
            NativeBridge.result(interpreter.display(outcome));
        } catch (Throwable failure) {
            conclusion = NativeBridge.shouldStop() ? "CANCELLED" : "FAILED";
            NativeBridge.error(failure.getClass().getName() + ": " + failure.getMessage());
        } finally {
            files.letGoOfEveryHeldFile();
            sockets.closeEverything();
            NativeBridge.finish(conclusion);
        }
    }
}
