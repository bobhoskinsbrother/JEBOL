package dev.jebol.dev;

import dev.jebol.adapter.cli.AppEntry;
import dev.jebol.adapter.cli.AppRun;
import dev.jebol.adapter.cli.AppRunner;
import dev.jebol.adapter.cli.JebolCommandLine;
import dev.jebol.application.PackagedApp;
import dev.jebol.application.ScriptPaths;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.dap.EditorsNames;
import dev.jebol.debug.dap.ConnectedEditors;
import dev.jebol.debug.dap.RunElsewhere;
import dev.jebol.debug.dap.RunFollower;
import dev.jebol.debug.dap.RunningCopy;
import dev.jebol.domain.value.Value;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

public final class DevTools {

    private static final int FAILED = 1;
    private static final int MISUSED = 2;
    private static final String DECLARATION_CHANGED = "app.reb has changed: ";

    private DevTools() {
    }

    public static void main(String[] decodedArguments) {
        try {
            List<String> arguments = JebolCommandLine.recoverArguments(decodedArguments);
            if (arguments.equals(List.of(DevCommand.STARTED_BY_EDITOR))) {
                serveEditorThatStartedThis();
                System.exit(0);
            }
            if (arguments.equals(List.of(DevCommand.CONFINED))) {
                ConfinedScript.answer(System.in, new FileOutputStream(FileDescriptor.out));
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
        if (command.debugPort().isEmpty()) {
            DevServer server = startServer(command);
            servePage(command, server, server::startPagesAgain, say);
            return;
        }
        DebuggedElsewhere debugged = DebuggedElsewhere.open(command);
        DevServer server = startServer(command, Optional.of(debugged.pages(command)));
        Runnable startAgain = debugged.countStart(server::startPagesAgain);
        ChangedScripts scripts = servePage(command, server, startAgain, say);
        debugged.openPort(command, new AppElsewhere(debugged.run(), server, scripts, startAgain), say);
        server.beginAnswering();
    }

    private record DebuggedElsewhere(FilesOnThisMachine files, Debugger breakpoints, RunElsewhere run) {

        private static DebuggedElsewhere open(DevCommand command) {
            FilesOnThisMachine files = new FilesOnThisMachine(url -> Optional.empty());
            Debugger breakpoints = new Debugger(files);
            return new DebuggedElsewhere(files, breakpoints, new RunElsewhere(breakpoints, nameFilesFor(command)));
        }

        private EditorsPages pages(DevCommand command) throws IOException {
            return new EditorsPages(run, command.namesOfFolder());
        }

        private Runnable countStart(Runnable startAgain) {
            return () -> {
                run.willStartAgain();
                startAgain.run();
            };
        }

        private DebugPort openPort(DevCommand command, AppElsewhere app, Consumer<String> say) throws IOException {
            ConnectedEditors editors = new ConnectedEditors(breakpoints, files, run, app, say);
            DebugPort open = openDebugPort(command.debugPort().orElseThrow(), editors, say);
            command.announceDebugger(open.number(), app.server().address());
            say.accept("Debugging at " + open.address() + ".");
            return open;
        }
    }

    private record AppRunHere(DevSession session, DevServer server, AppRunner runner, EditorsOutput output, CountDownLatch mayBegin,
                              boolean endsWithItsEditors) implements ConnectedEditors.RunningApp {

        @Override
        public void begin() {
            mayBegin.countDown();
        }

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            output.showTo(follower);
            server.lookForChanges();
            RunningCopy copy = session.describeRun(follower);
            return runner.findPageAwaitingBrowser().map(copy::awaitingBrowserAt).orElse(copy);
        }

        @Override
        public void forgetFollower(RunFollower follower) {
            output.stopShowingTo(follower);
            session.forgetFollower(follower);
        }

        @Override
        public void startAgain() {
            session.startAgain();
        }

        @Override
        public void end() {
            session.stop();
            mayBegin.countDown();
        }
    }

    private record AppElsewhere(RunElsewhere run, DevServer server, ChangedScripts scripts, Runnable restart)
            implements ConnectedEditors.RunningApp {

        @Override
        public RunningCopy checkFiles(RunFollower follower) {
            server.lookForChanges();
            return run.describeRun(follower, scripts.listProblems());
        }

        @Override
        public void startAgain() {
            restart.run();
        }

        @Override
        public void end() {
        }
    }

    private static DebugPort openDebugPort(int port, ConnectedEditors editors, Consumer<String> say)
            throws IOException {
        try {
            return DebugPort.open(port, editors, say);
        } catch (BindException taken) {
            throw new IllegalArgumentException("port " + port + " is taken", taken);
        }
    }

    private static ChangedScripts servePage(DevCommand command, DevServer server, Runnable startAgain,
                                            Consumer<String> say) {
        ChangedScripts scripts = new ChangedScripts(problemsIn(server), say, problem -> {
            say.accept(problem);
            server.showProblem(problem);
        }, startAgain);
        reloadOnChange(command, server, scripts, "make the site again for the page to have what it declares.", say);
        announce(command, server.address(), say);
        return scripts;
    }

    private static void runOnPhone(DevCommand command, Path made, Consumer<String> say) throws IOException {
        DeviceTool adb = InstalledTool.adb(System.getenv(), Path.of(System.getProperty("user.home")));
        AttachedPhone phone = AttachedPhone.choose(adb.run(List.of("devices", "-l")), command.device());
        String identity = readIdentity(command);
        try (DevServer server = startServer(command); AppOnPhone app = new AppOnPhone(adb, phone, identity)) {
            Runtime.getRuntime().addShutdownHook(new Thread(app::close));
            Optional<DebuggedElsewhere> debugged = command.debugPort().map(port -> DebuggedElsewhere.open(command));
            Runnable restart = () -> sayIfRefused(app::startAgain, say);
            Runnable startAgain = debugged.map(followed -> followed.countStart(restart)).orElse(restart);
            ChangedScripts scripts = new ChangedScripts(problemsIn(server), say, problem -> {
                say.accept(problem);
                app.showProblem(problem);
            }, startAgain);
            reloadOnChange(command, server, scripts, "start this again for the phone to have what it declares.", say);
            say.accept("Putting the app on " + app.describe() + ".");
            app.install(made);
            server.allowPhonesPort(app.carryPort(server.port()));
            if (debugged.isPresent()) {
                RunElsewhere run = debugged.get().run();
                app.carryDebugger(new PhonesDebugger(run, command.namesOfFolder(), say));
                debugged.get().openPort(command, new AppElsewhere(run, server, scripts, startAgain), say);
            }
            announce(command, server.address(), say);
            app.open();
            app.runUntilClosed(say);
        }
    }

    private static EditorsNames nameFilesFor(DevCommand command) {
        return new EditorsNames(command.folder().toString(), new FolderOnThisMachine(command.folder())::findNameIn);
    }

    private static void runInSimulator(DevCommand command, Path made, Consumer<String> say) throws IOException {
        String identity = readIdentity(command);
        Optional<DebuggedElsewhere> debugged = command.debugPort().map(port -> DebuggedElsewhere.open(command));
        Optional<EditorsPages> pages =
                debugged.isPresent() ? Optional.of(debugged.get().pages(command)) : Optional.empty();
        try (DevServer server = startServer(command, pages)) {
            DeviceTool simctl = InstalledTool.simctl(server.port());
            OpenSimulator simulator = OpenSimulator.choose(
                    simctl.run(List.of("list", "devices", "booted")), command.device());
            try (AppInSimulator app = new AppInSimulator(
                    simctl, simulator, identity, server::startPagesAgain, server::closeDebuggedPages)) {
                Runtime.getRuntime().addShutdownHook(new Thread(app::close));
                Runnable restart = () -> sayIfRefused(app::startAgain, say);
                Runnable startAgain = debugged.map(followed -> followed.countStart(restart)).orElse(restart);
                ChangedScripts scripts = new ChangedScripts(problemsIn(server), say, problem -> {
                    say.accept(problem);
                    server.showProblem(problem);
                }, startAgain);
                reloadOnChange(command, server, scripts, "start this again for the app to have what it declares.",
                        say);
                say.accept("Putting the app in " + app.describe() + ".");
                app.install(made);
                announce(command, server.address(), say);
                if (debugged.isPresent()) {
                    debugged.get().openPort(command,
                            new AppElsewhere(debugged.get().run(), server, scripts, startAgain), say);
                }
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

    private static void reloadOnChange(DevCommand command, DevServer server, ChangedScripts scripts,
                                       String howToDeclare, Consumer<String> say) {
        scripts.checkEntry(command.findEntry());
        server.watch(PackagedApp.DECLARATION);
        server.reportChangesTo(names -> reload(names, scripts, howToDeclare, say));
    }

    private static void reload(List<String> names, ChangedScripts scripts, String howToDeclare, Consumer<String> say) {
        if (names.contains(PackagedApp.DECLARATION)) {
            say.accept(DECLARATION_CHANGED + howToDeclare);
        }
        List<String> given = names.stream().filter(Predicate.not(PackagedApp.DECLARATION::equals)).toList();
        if (!given.isEmpty()) {
            scripts.filesChanged(given);
        }
    }

    static int runApp(DevCommand command, Consumer<String> say) throws IOException {
        EditorsOutput output = new EditorsOutput();
        try (DevServer server = startServer(command);
             AppRunner runner = openRunner(command, server, output)) {
            announce(command, server.addressOf(command.findEntry()), say);
            DevSession session = openSession(command, server, runner, say, DevSession.WhenAppEnds.AWAIT_CHANGE);
            return command.debugPort().isPresent()
                    ? runDebugged(command, server, runner, session, output, say)
                    : session.run();
        }
    }

    private static AppRunner openRunner(DevCommand command, DevServer server, EditorsOutput output) {
        return command.runsWithEditor()
                ? AppRunner.withoutTerminal(command.forJebol(), server.filesUsedHere(),
                        Path.of("").toAbsolutePath(), output.stream(), output.stream())
                : AppRunner.onThisTerminal(command.forJebol(), server.filesUsedHere(),
                        command.debugPort().isPresent() ? output::besides : UnaryOperator.identity());
    }

    private static int runDebugged(DevCommand command, DevServer server, AppRunner runner, DevSession session,
                                   EditorsOutput output, Consumer<String> say) throws IOException {
        FilesOnThisMachine files = new FilesOnThisMachine(url -> server.findFile(url, command.folder()));
        Debugger debugger = new Debugger(files);
        runner.watchRuns(debugger.breakpointWord(), debugger::watch);
        CountDownLatch mayBegin = new CountDownLatch(command.runsWithEditor() ? 1 : 0);
        ConnectedEditors editors = new ConnectedEditors(debugger, files,
                new AppRunHere(session, server, runner, output, mayBegin, command.runsWithEditor()), say);
        try (DebugPort open = openDebugPort(command.debugPort().orElseThrow(), editors, say)) {
            if (!command.runsWithEditor()) {
                command.announceDebugger(open.number(), server.address());
            }
            say.accept("Debugging at " + open.address() + ".");
            mayBegin.await();
            if (command.runsWithEditor()) {
                command.announceDebugger(open.number(), server.address());
            }
            return session.run();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return 0;
        }
    }

    static DevSession openSession(DevCommand command, DevServer server, AppRunner runner, Consumer<String> say,
                                  DevSession.WhenAppEnds whenAppEnds) {
        DevSession session = new DevSession(() -> prepareRun(command, server, runner), problemsIn(server), say,
                whenAppEnds);
        session.checkEntry(command.findEntry());
        List<Optional<Value>> laidOut = readFieldsLaidOut(command);
        server.reportChangesTo(names -> {
            if (names.contains(AppEntry.DECLARATION) && !readFieldsLaidOut(command).equals(laidOut)) {
                say.accept(DECLARATION_CHANGED
                        + "start this again for the app to have the extensions, product and icon it names.");
            }
            session.filesChanged(names);
        });
        runner.whenOperatorStops(session::stop);
        return session;
    }

    private static List<Optional<Value>> readFieldsLaidOut(DevCommand command) {
        return command.appFolder().map(AppEntry::readFieldsLaidOutBeforeRun).orElse(List.of());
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
        return startServer(command, Optional.empty());
    }

    private static DevServer startServer(DevCommand command, Optional<EditorsPages> editorsPages) throws IOException {
        try {
            if (command.site().isPresent()) {
                return editorsPages.isPresent()
                        ? DevServer.holdPage(command.folder(), command.site().get(), editorsPages.get(), command.port())
                        : DevServer.servePage(command.folder(), command.site().get(), command.port());
            }
            if (command.simulatorApp().isPresent()) {
                return DevServer.serveSimulator(command.folder(), editorsPages, command.port());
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
