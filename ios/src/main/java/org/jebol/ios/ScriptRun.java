package org.jebol.ios;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.HostService;

import java.nio.file.Path;
import java.time.Duration;

public final class ScriptRun {

    private static final Duration LONGEST_RUN = Duration.ofSeconds(600);

    private ScriptRun() {
    }

    public static void run(HostPorts host, String[] arguments) {
        String source = arguments.length > 0 ? arguments[0] : "1 + 2";
        HostPorts ports = host;
        Bounds bounds = Bounds.standard().withTimeLimit(LONGEST_RUN);
        if (arguments.length > 1) {
            ports = ports.withFiles(FileSystemPort.rootFileSystem(Path.of(arguments[1])))
                    .withEnvironment(new FixedEnvironment());
            for (HostService service : HostService.values()) {
                bounds = bounds.grant(service);
            }
        }
        Interpreter interpreter = Interpreter.createOn(ports, System.out::print, bounds);
        try {
            System.out.println(interpreter.display(interpreter.run(source)));
        } catch (Throwable escaped) {
            for (Throwable cause = escaped; cause != null; cause = cause.getCause()) {
                System.out.println("escaped: " + cause.getClass().getName() + ": " + cause.getMessage());
            }
        }
    }
}
