package org.jebol.dev;

import org.jebol.adapter.cli.AppEntry;
import org.jebol.adapter.cli.AppRun;
import org.jebol.adapter.cli.AppRunner;
import org.jebol.adapter.cli.JebolCommandLine;
import org.jebol.application.PackagedApp;
import org.jebol.application.ScriptPaths;
import org.jebol.debug.Debugger;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class DevTools {

    private static final int FAILED = 1;
    private static final int MISUSED = 2;

    private DevTools() {
    }

    public static void main(String[] decodedArguments) {
        try {
            List<String> arguments = JebolCommandLine.recoverArguments(decodedArguments);
            if (arguments.equals(List.of(DevCommand.STARTED_BY_EDITOR))) {
                serveEditorThatStartedThis();
                System.exit(0);
            }
            DevCommand command = DevCommand.readFrom(arguments);
            if (command.site().isPresent()) {
                servePage(command, System.out::println);
            } else if (command.androidPackage().isPresent()) {
                runOnPhone(command, command.androidPackage().get(), System.out::println);
            } else if (command.simulatorApp().isPresent()) {
                runInSimulator(command, command.simulatorApp().get(), System.out::println);
            } else if (command.servesAlone()) {
                serveAlone(command);
            } else {
                System.exit(runApp(command, System.out::println));
            }
        } catch (IllegalArgumentException | IOException refused) {
            System.err.println(refused.getMessage());
            System.exit(MISUSED);
        } catch (ToolRefused refused) {
            System.err.println(refused.getMessage());
            System.exit(FAILED);
        }
    }

    private static void serveEditorThatStartedThis() throws IOException {
        LaunchedApp app = new LaunchedApp(
                new FileInputStream(FileDescriptor.in), new FileOutputStream(FileDescriptor.out));
        System.setIn(InputStream.nullInputStream());
        System.setOut(app.out());
        app.serveEditor();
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
        reloadOnChange(server, scripts, "make the site again for the page to have what it declares.", say);
        announce(command, server.address(), say);
    }

    private static void runOnPhone(DevCommand command, Path made, Consumer<String> say) throws IOException {
        DeviceTool adb = InstalledTool.adb(System.getenv(), Path.of(System.getProperty("user.home")));
        AttachedPhone phone = AttachedPhone.choose(adb.run(List.of("devices", "-l")), command.device());
        String identity = readIdentity(command);
        try (DevServer server = startServer(command); AppOnPhone app = new AppOnPhone(adb, phone, identity)) {
            Runtime.getRuntime().addShutdownHook(new Thread(app::close));
            ChangedScripts scripts = new ChangedScripts(problemsIn(server), say, problem -> {
                say.accept(problem);
                app.showProblem(problem);
            }, () -> sayIfRefused(app::startAgain, say));
            reloadOnChange(server, scripts, "start this again for the phone to have what it declares.", say);
            say.accept("Putting the app on " + app.describe() + ".");
            app.install(made);
            server.allowPhonesPort(app.carryPort(server.port()));
            if (command.debugPort().isPresent()) {
                app.carryDebugger(command.debugPort().get(), command.namesOfFolder());
            }
            announce(command, server.address(), say);
            app.open();
            app.runUntilClosed(say);
        }
    }

    private static void runInSimulator(DevCommand command, Path made, Consumer<String> say) throws IOException {
        String identity = readIdentity(command);
        try (DevServer server = startServer(command)) {
            DeviceTool simctl = InstalledTool.simctl(server.port());
            OpenSimulator simulator = OpenSimulator.choose(
                    simctl.run(List.of("list", "devices", "booted")), command.device());
            try (AppInSimulator app = new AppInSimulator(simctl, simulator, identity, server::startPagesAgain)) {
                Runtime.getRuntime().addShutdownHook(new Thread(app::close));
                ChangedScripts scripts = new ChangedScripts(problemsIn(server), say, problem -> {
                    say.accept(problem);
                    server.showProblem(problem);
                }, () -> sayIfRefused(app::startAgain, say));
                reloadOnChange(server, scripts, "start this again for the app to have what it declares.", say);
                say.accept("Putting the app in " + app.describe() + ".");
                app.install(made);
                announce(command, server.address(), say);
                app.runUntilClosed(say);
            }
        }
    }

    private static String readIdentity(DevCommand command) {
        return AppEntry.identity(command.folder()).orElseThrow(() -> new IllegalArgumentException(
                command.folder() + "'s " + PackagedApp.DECLARATION + " gives the app no id"));
    }

    private static void sayIfRefused(Runnable step, Consumer<String> say) {
        try {
            step.run();
        } catch (ToolRefused refused) {
            say.accept(refused.getMessage());
        }
    }

    private static void reloadOnChange(DevServer server, ChangedScripts scripts, String howToDeclare,
                                       Consumer<String> say) {
        server.watch(PackagedApp.DECLARATION);
        server.reportChangesTo(names -> reload(names, scripts, howToDeclare, say));
    }

    private static void reload(List<String> names, ChangedScripts scripts, String howToDeclare, Consumer<String> say) {
        if (names.contains(PackagedApp.DECLARATION)) {
            say.accept("app.reb has changed: " + howToDeclare);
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
            DevSession session = openSession(command, server, runner, say, DevSession.WhenAppEnds.AWAIT_CHANGE);
            return command.debugPort().isPresent()
                    ? runDebugged(command, server, runner, session, say)
                    : session.run();
        }
    }

    private static int runDebugged(DevCommand command, DevServer server, AppRunner runner, DevSession session,
                                   Consumer<String> say) throws IOException {
        FilesOnThisMachine files = new FilesOnThisMachine(url -> server.findFile(url, command.folder()));
        Debugger debugger = new Debugger(files);
        runner.watchRuns(debugger.breakpointWord(), debugger::watch);
        int port = command.debugPort().orElseThrow();
        try (DebugPort open = DebugPort.open(port, debugger, files, session, say)) {
            say.accept("Debugging at " + open.address() + ".");
            return session.run();
        } catch (BindException taken) {
            throw new IllegalArgumentException("port " + port + " is taken", taken);
        }
    }

    static DevSession openSession(DevCommand command, DevServer server, AppRunner runner, Consumer<String> say,
                                  DevSession.WhenAppEnds whenAppEnds) {
        DevSession session = new DevSession(() -> prepareRun(command, server, runner), problemsIn(server), say,
                whenAppEnds);
        server.reportChangesTo(session::filesChanged);
        runner.whenOperatorStops(session::stop);
        return session;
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

    static DevServer startServer(DevCommand command) throws IOException {
        try {
            if (command.site().isPresent()) {
                return DevServer.servePage(command.folder(), command.site().get(), command.port());
            }
            if (command.simulatorApp().isPresent()) {
                return DevServer.serveSimulator(command.folder(), command.port());
            }
            return command.androidPackage().isPresent()
                    ? DevServer.servePhone(command.folder(), command.port())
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
