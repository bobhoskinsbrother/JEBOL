package org.jebol.dev;

import org.jebol.adapter.cli.AppEntry;
import org.jebol.adapter.cli.AppRun;
import org.jebol.adapter.cli.AppRunner;
import org.jebol.adapter.cli.JebolCommandLine;
import org.jebol.application.ScriptPaths;

import java.io.IOException;
import java.net.BindException;
import java.util.Optional;
import java.util.function.Consumer;

public final class DevTools {

    private static final int MISUSED = 2;

    private DevTools() {
    }

    public static void main(String[] decodedArguments) {
        try {
            DevCommand command = DevCommand.readFrom(JebolCommandLine.recoverArguments(decodedArguments));
            if (command.servesAlone()) {
                serveAlone(command);
            } else {
                System.exit(runApp(command, System.out::println));
            }
        } catch (IllegalArgumentException | IOException refused) {
            System.err.println(refused.getMessage());
            System.exit(MISUSED);
        }
    }

    private static void serveAlone(DevCommand command) throws IOException {
        DevServer server = startServer(command);
        server.reportChangesTo(names -> System.out.println(DevSession.describeChange(names)));
        announce(command, server, System.out::println);
    }

    static int runApp(DevCommand command, Consumer<String> say) throws IOException {
        try (DevServer server = startServer(command);
             AppRunner runner = AppRunner.onThisTerminal(command.forJebol(), server.filesUsedHere())) {
            announce(command, server, say);
            ScriptCheck check = new ScriptCheck();
            DevSession session = new DevSession(() -> prepareRun(command, server, runner),
                    name -> ScriptPaths.isScript(name) ? server.readNow(name).flatMap(check::findProblem) : Optional.empty(),
                    say);
            server.reportChangesTo(session::filesChanged);
            runner.whenOperatorStops(session::stop);
            return session.run();
        }
    }

    private static AppRun prepareRun(DevCommand command, DevServer server, AppRunner runner) {
        server.beginRun();
        command.appFolder().ifPresent(folder -> {
            server.watch(AppEntry.DECLARATION);
            server.watch(AppEntry.named(folder));
        });
        return runner.prepare(server.addressOf(command.findEntry()), command.appFolder());
    }

    private static DevServer startServer(DevCommand command) throws IOException {
        try {
            return DevServer.serve(command.folder(), command.port());
        } catch (BindException taken) {
            throw new IllegalArgumentException("port " + command.port() + " is taken", taken);
        }
    }

    private static void announce(DevCommand command, DevServer server, Consumer<String> say) {
        say.accept("Serving " + command.folder() + " to this machine only.");
        say.accept(server.addressOf(command.findEntry()));
    }
}
