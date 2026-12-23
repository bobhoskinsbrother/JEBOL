package org.jebol.dev;

import org.jebol.adapter.cli.AppEntry;
import org.jebol.adapter.cli.AppRun;
import org.jebol.adapter.cli.AppRunner;
import org.jebol.adapter.cli.JebolCommandLine;
import org.jebol.application.PackagedApp;
import org.jebol.application.ScriptPaths;

import java.io.IOException;
import java.net.BindException;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class DevTools {

    private static final int MISUSED = 2;

    private DevTools() {
    }

    public static void main(String[] decodedArguments) {
        try {
            DevCommand command = DevCommand.readFrom(JebolCommandLine.recoverArguments(decodedArguments));
            if (command.site().isPresent()) {
                servePage(command, System.out::println);
            } else if (command.servesAlone()) {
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
        server.reportChangesTo(names -> System.out.println(ChangedScripts.describe(names)));
        announce(command, server.addressOf(command.findEntry()), System.out::println);
    }

    private static void servePage(DevCommand command, Consumer<String> say) throws IOException {
        DevServer server = startServer(command);
        ChangedScripts scripts = new ChangedScripts(problemsIn(server), say, problem -> {
            say.accept(problem);
            server.showProblem(problem);
        }, server::startPagesAgain);
        server.watch(PackagedApp.DECLARATION);
        server.reportChangesTo(names -> reloadPage(names, scripts, say));
        announce(command, server.address(), say);
    }

    private static void reloadPage(List<String> names, ChangedScripts scripts, Consumer<String> say) {
        if (names.contains(PackagedApp.DECLARATION)) {
            say.accept("app.reb has changed: make the site again for the page to have what it declares.");
        }
        List<String> given = names.stream().filter(Predicate.not(PackagedApp.DECLARATION::equals)).toList();
        if (!given.isEmpty()) {
            scripts.filesChanged(given);
        }
    }

    static int runApp(DevCommand command, Consumer<String> say) throws IOException {
        try (DevServer server = startServer(command);
             AppRunner runner = AppRunner.onThisTerminal(command.forJebol(), server.filesUsedHere())) {
            announce(command, server.addressOf(command.findEntry()), say);
            DevSession session = new DevSession(() -> prepareRun(command, server, runner), problemsIn(server), say);
            server.reportChangesTo(session::filesChanged);
            runner.whenOperatorStops(session::stop);
            return session.run();
        }
    }

    private static Function<String, Optional<String>> problemsIn(DevServer server) {
        ScriptCheck check = new ScriptCheck();
        return name -> ScriptPaths.isScript(name)
                ? server.readNow(name).flatMap(check::findProblem)
                : Optional.empty();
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
            return command.site().isPresent()
                    ? DevServer.servePage(command.folder(), command.site().get(), command.port())
                    : DevServer.serve(command.folder(), command.port());
        } catch (BindException taken) {
            throw new IllegalArgumentException("port " + command.port() + " is taken", taken);
        }
    }

    private static void announce(DevCommand command, String address, Consumer<String> say) {
        say.accept("Serving " + command.folder() + " to this machine only.");
        say.accept(address);
    }
}
