package org.jebol.ios;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.ScriptOutcome;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.HostService;

import java.nio.file.Path;
import java.time.Duration;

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

    private static void runNext(HostPorts host, Path root, int length) {
        FileSystemPort files = FileSystemPort.rootFileSystem(root);
        String conclusion = "FAILED";
        try {
            String source = NativeBridge.source(length);
            NativePause pause = new NativePause();
            Bounds bounds = Bounds.standard().withTimeLimit(Duration.ofMinutes(10))
                    .grant(HostService.FILES).grant(HostService.WORKING_DIRECTORY).grant(HostService.CLOCK);
            Interpreter interpreter = Interpreter.createOn(host.withFiles(files).withPause(pause),
                    NativeBridge::print, bounds);
            pause.whenEscaping(interpreter::escape);
            ScriptOutcome outcome = interpreter.run(source);
            conclusion = outcome.conclusion().name();
            NativeBridge.result(interpreter.display(outcome));
        } catch (Throwable failure) {
            conclusion = NativeBridge.shouldStop() ? "CANCELLED" : "FAILED";
            NativeBridge.error(failure.getClass().getName() + ": " + failure.getMessage());
        } finally {
            files.letGoOfEveryHeldFile();
            NativeBridge.finish(conclusion);
        }
    }
}
