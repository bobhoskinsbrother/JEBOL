package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.ConfinedEnvironment;
import dev.jebol.adapter.host.ExtensionDescriptors;
import dev.jebol.adapter.host.JavaClipboard;
import dev.jebol.adapter.host.WindowsServiceHost;
import dev.jebol.adapter.host.JavaImage;
import dev.jebol.adapter.host.JavaProcess;
import dev.jebol.adapter.host.StartedPrograms;
import dev.jebol.adapter.host.TerminalLending;
import dev.jebol.adapter.host.JavaCertificateAuthority;
import dev.jebol.adapter.host.JavaHost;
import dev.jebol.adapter.host.JavaSecureTransport;
import dev.jebol.adapter.host.JavaSocket;
import dev.jebol.adapter.host.MachineFiles;
import dev.jebol.adapter.host.ProcessEnvironment;
import dev.jebol.adapter.host.ResolverAddressNames;
import dev.jebol.adapter.host.ThreadTasks;
import dev.jebol.adapter.host.Uts46;
import dev.jebol.adapter.host.WakeablePause;
import dev.jebol.adapter.host.WindowsAppRegistration;
import dev.jebol.application.Bounds;
import dev.jebol.application.Conclusion;
import dev.jebol.application.DriveLetterFiles;
import dev.jebol.application.Extension;
import dev.jebol.application.FilesBesideUrlScript;
import dev.jebol.domain.eval.LocalFileConvention;
import dev.jebol.domain.eval.RebolVersion;
import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.application.Interpreter;
import dev.jebol.application.LayeredFiles;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.host.DeclaredApp;
import dev.jebol.domain.host.Fired;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.domain.host.ConsolePort;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.PausePort;
import dev.jebol.domain.value.ErrorCategory;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The console: read a line, evaluate it, print the result, repeat.
 *
 * <p>An adapter, not part of the language. Two conveniences live here and
 * deliberately nowhere else: a word nobody has defined gets a slot before
 * evaluation, and an error ends the expression rather than the session.
 * Putting either in the evaluator would make a block behave differently
 * depending on whether anyone was watching.
 */
public final class Repl {

    private static final String PROMPT = ">> ";
    private static final String CONTINUATION_AROUND_BRACKET = " ";

    private static final Path WHOLE_MACHINE = Path.of("/");
    private static final char WINDOWS_SEPARATOR = '\\';

    private static final int REPORT_HALTED = -15;

    private static final int REPORT_ERROR = -1;

    private static final int REPORT_PRODUCED_VALUE = 0;

    private static final int REPORT_MISUSED_COMMAND_LINE = 2;


    private static final Set<String> LEVELS_THAT_STOP_SHORT_OF_START = Set.of("base", "sys");

    private static final String REBOL_CLOSE_PRINT_COMMAND =
            "unless system/options/quiet [print {^[[mClosing in 3s!} wait 3]";

    static final String ROOT_SWITCH = "--root";

    static final String DATA_SWITCH = "--data";

    static final String CAFILE_SWITCH = "--cafile";

    private static final String REBOL_HOME = "REBOL_HOME";

    @FunctionalInterface
    interface TypedLines {
        String nextLine();
    }

    private final Interpreter interpreter;
    private final TypedLines input;
    private final PrintStream output;

    public Repl(Interpreter interpreter, BufferedReader input, PrintStream output) {
        this(interpreter, () -> readLineFrom(input), output);
    }

    Repl(Interpreter interpreter, TypedLines input, PrintStream output) {
        this.interpreter = interpreter;
        this.input = input;
        this.output = output;
    }

    public static void main(String[] decodedArguments) {
        String[] arguments = PackagedApp.argumentsFrom(System.getProperties(),
                WindowsCommandLine.recoverArguments(decodedArguments));
        writeUtf8UnlessToAWindowsConsole();
        StreamOutput output = new StreamOutput(System.out, System.err);
        CommandLineConsole console = CommandLineConsole.forThisProcess(
                new FileInputStream(FileDescriptor.in), output, System.out);
        Runtime.getRuntime().addShutdownHook(new Thread(console::close));
        int[] status = {REPORT_PRODUCED_VALUE};
        Runnable running = () -> status[0] = runOrReportMisuse(arguments, console, output);
        Optional<String> windowsService = PackagedApp.windowsServiceName(System.getProperties(),
                System.getProperty("os.name", ""));
        if (windowsService.isPresent()) {
            WindowsServiceHost.run(windowsService.get(), running);
        } else {
            running.run();
        }
        console.close();
        System.exit(status[0]);
    }

    private static int runOrReportMisuse(String[] arguments, CommandLineConsole console, StreamOutput output) {
        try {
            return runCommandLine(arguments, console, output, System.out, System.err,
                    System.getProperty("user.dir", "."), true);
        } catch (IllegalArgumentException refused) {
            System.err.println(refused.getMessage());
            return REPORT_MISUSED_COMMAND_LINE;
        }
    }

    static int runCommandLine(
            String[] arguments, PrintStream out, PrintStream errors, String startedIn) {

        return runCommandLine(arguments, System.in, out, errors, startedIn);
    }

    static int runCommandLine(String[] arguments, InputStream typed,
                              PrintStream out, PrintStream errors, String startedIn) {

        StreamOutput output = new StreamOutput(out, errors);
        return runCommandLine(arguments, CommandLineConsole.throughPipes(typed, output, out),
                output, out, errors, startedIn, false);
    }

    private static int runCommandLine(String[] arguments, CommandLineConsole console, StreamOutput output,
                                      PrintStream out, PrintStream errors, String startedIn, boolean trapsCtrlC) {

        ChosenScreen screen = new ChosenScreen(arguments);
        RebolArguments asked = new RebolArguments(List.of(
                argumentsWithoutJebolOnlySwitches(screen.withoutSwitch())));
        if (asked.has(RebolArguments.Flag.VERS)) {
            output.write(RebolVersion.identification() + "\n");
            return 0;
        }
        screen.chooseHeadlessMode();

        Optional<PackagedApp> packaged = PackagedApp.readFrom(arguments);
        if (packaged.filter(PackagedApp::isUninstalling).isPresent()) {
            return uninstall(packaged.get(), out, errors);
        }
        LaunchedBackground background = LaunchedBackground.forLaunch(packaged,
                Optional.ofNullable(System.getProperty(PackagedApp.LAUNCHER_PROPERTY)),
                PackagedApp.isService(System.getProperties()), System.getProperty("os.name", ""), System.getenv(), System.getProperty("user.home", "."));
        Optional<Fired> fired = PackagedApp.firedFrom(arguments);
        if (fired.isPresent() && (background.rearmIfEarly(fired.get()) || background.handOverToRunningApp(fired.get()))) {
            return 0;
        }
        Optional<String> firingsScript = fired.flatMap(background::hearAsStartingAndFindScript);
        LaunchedServices services = LaunchedServices.forLaunch(packaged, background.port());
        background.listen();
        Runtime.getRuntime().addShutdownHook(new Thread(background::close));
        packaged.filter(app -> app.isToRegister(System.getProperties())).flatMap(PackagedApp::windowsRegistration)
                .ifPresent(WindowsAppRegistration::register);
        Optional<PackagedApp> confined = packaged.filter(app -> !app.hasMachineFiles());
        Path root = confined.map(PackagedApp::store).orElseGet(() -> readRoot(arguments));
        DeclaredApp declared = packaged.isPresent()
                ? PackagedApp.declaredAppFrom(arguments)
                : asked.script().filter(Repl::isAnAppFolder).map(folder -> AppEntry.declaredApp(Path.of(folder)))
                        .orElse(DeclaredApp.NONE);
        asked.script().ifPresent(script -> asked.nameScript(confined.isPresent()
                ? "/" + firingsScript.orElse(script).replaceFirst("^/+", "")
                : packaged.map(app -> app.findCarriedScript(firingsScript.orElse(script)))
                        .orElseGet(() -> findAppsEntry(script))));
        boolean anythingWasAsked = asked.script().isPresent() || !asked.flags().isEmpty();
        String startingFolder = packaged.map(app -> app.chooseStartingFolder(startedIn)).orElse(startedIn);
        CommandLine commandLine = new CommandLine(asked, startingFolder, root);
        Interpreter interpreter = buildInterpreter(arguments, output, console, root,
                commandLine.findUrlScript().map(place -> new UrlScript(place, FilesBesideUrlScript.LocalUse.UNWATCHED)),
                services, ports -> attachChosenScreen(screen, ports, out, anythingWasAsked), List.of(),
                new StartedPrograms());
        interpreter.declareApp(declared);
        console.whenEscaped(interpreter::escape);
        console.askWhetherEscaped(interpreter::isEscaping);
        if (trapsCtrlC) {
            CtrlCTrap.onInterrupt(interpreter::escape);
        }
        return commandLine.runThrough(interpreter, console, out, errors);
    }

    private static int uninstall(PackagedApp app, PrintStream out, PrintStream errors) {
        Optional<WindowsAppRegistration> registration = app.windowsRegistration();
        if (registration.isEmpty() || !WindowsAppRegistration.isRegistrySystem()) {
            out.println(app.identity() + " registered nothing with this system, so there is nothing to remove.");
            return 0;
        }
        if (!registration.get().uninstall()) {
            errors.println(app.identity() + "'s registration with Windows could not be removed.");
            return 1;
        }
        out.println(app.identity() + "'s registration with Windows is removed; deleting its folder removes the rest.");
        return 0;
    }

    private static String findAppsEntry(String whereItPoints) {
        return isAnAppFolder(whereItPoints) ? AppEntry.find(Path.of(whereItPoints)).toString() : whereItPoints;
    }

    private static boolean isAnAppFolder(String whereItPoints) {
        return !whereItPoints.isEmpty() && !ScriptUrl.isOne(whereItPoints)
                && Files.isDirectory(Path.of(whereItPoints));
    }

    static String[] argumentsWithoutJebolOnlySwitches(String[] arguments) {
        List<String> reply = new ArrayList<>();
        for (int at = 0; at < arguments.length; at++) {
            if (arguments[at].equals(PackagedApp.UNINSTALL_SWITCH)) {
                continue;
            }
            if (arguments[at].equals(PackagedApp.FIRED_SWITCH)) {
                at += 2;
                continue;
            }
            if (arguments[at].equals(ROOT_SWITCH) || arguments[at].equals(DATA_SWITCH)
                    || arguments[at].equals(CAFILE_SWITCH) || PackagedApp.isOwnSwitch(arguments[at])) {
                at++;
                continue;
            }
            reply.add(arguments[at]);
        }
        return reply.toArray(String[]::new);
    }

    static Path readRoot(String[] arguments) {
        String trailingArgument = readTrailingArgument(ROOT_SWITCH, arguments);
        return trailingArgument.isEmpty() ? WHOLE_MACHINE : Path.of(trailingArgument);
    }

    private static String readTrailingArgument(String switchName, String[] arguments) {
        for (int at = 0; at + 1 < arguments.length; at++) {
            if (arguments[at].equals(switchName)) {
                return arguments[at + 1];
            }
        }
        return "";
    }

    record UrlScript(FilesBesideUrlScript.Place place, FilesBesideUrlScript.LocalUse localUse) {

        private FilesBesideUrlScript filesOver(FilePort onThisMachine) {
            return new FilesBesideUrlScript(onThisMachine, place, localUse);
        }
    }

    static Interpreter buildInterpreter(String[] arguments, StreamOutput output, ConsolePort console, Path root,
                                        Optional<UrlScript> urlScript, LaunchedServices services,
                                        UnaryOperator<HostPorts> attachScreen, List<Extension> added,
                                        StartedPrograms programs) {
        Bounds granted = grantEveryHostService().withoutTimeLimit();
        for (Extension extension : added) {
            granted = granted.add(extension);
        }
        Bounds bounds = granted;
        ProcessEnvironment environment = new ProcessEnvironment();
        Interpreter interpreter = Interpreter.createOn(
                services.attachTo(attachScreen.apply(
                        portsWithoutScreen(bounds, arguments, root, urlScript, environment, console, programs))),
                output, bounds);
        applyDataSwitch(interpreter, environment, arguments);
        return interpreter;
    }

    static HostPorts portsFor(
            Bounds bounds, String[] arguments, PrintStream out,
            boolean anythingWasAsked, Path root, ProcessEnvironment environment, ConsolePort console) {

        return attachChosenScreen(new ChosenScreen(arguments),
                portsWithoutScreen(bounds, arguments, root, Optional.empty(), environment, console,
                        new StartedPrograms()),
                out, anythingWasAsked);
    }

    private static HostPorts attachChosenScreen(ChosenScreen chosen, HostPorts ports, PrintStream out,
                                                boolean anythingWasAsked) {
        return chosen.isAskedFor() ? chosen.attachTo(ports, out, anythingWasAsked) : ports;
    }

    private static HostPorts portsWithoutScreen(
            Bounds bounds, String[] arguments, Path root, Optional<UrlScript> urlScript,
            ProcessEnvironment environment, ConsolePort console, StartedPrograms programs) {

        String cafile = readTrailingArgument(CAFILE_SWITCH, arguments);
        TerminalLending lending = console instanceof TerminalLending lends ? lends : TerminalLending.none();
        FileSystemPort store = FileSystemPort.rootFileSystem(root);
        AppFiles onThisMachine = PackagedApp.readFrom(arguments)
                .filter(packaged -> !packaged.hasMachineFiles())
                .<AppFiles>map(packaged -> new PackagedFiles(packaged, store))
                .orElseGet(() -> isWindowsWholeMachine(root)
                        ? new WindowsDrives(MachineFiles.mountEveryDrive())
                        : new PlainFiles(store));
        AppFiles files = urlScript
                .<AppFiles>map(script -> new UrlScriptFiles(onThisMachine, script.filesOver(onThisMachine.files())))
                .orElse(onThisMachine);
        return hostServicesFor(bounds, files, environment,
                isWholeMachine(root), new WakeablePause(), cafile, new JavaProcess(lending, programs))
                .withConsole(console);
    }

    private sealed interface AppFiles permits PlainFiles, PackagedFiles, WindowsDrives, UrlScriptFiles {

        FilePort files();

        AppFiles copyInWorkingDirectory();
    }

    private record UrlScriptFiles(AppFiles onThisMachine, FilesBesideUrlScript files) implements AppFiles {

        @Override
        public AppFiles copyInWorkingDirectory() {
            AppFiles copied = onThisMachine.copyInWorkingDirectory();
            return new UrlScriptFiles(copied, files.copyOver(copied.files()));
        }
    }

    private record WindowsDrives(DriveLetterFiles files) implements AppFiles {

        @Override
        public AppFiles copyInWorkingDirectory() {
            return new WindowsDrives(files.copyInWorkingDirectory());
        }
    }

    private record PlainFiles(FileSystemPort files) implements AppFiles {

        @Override
        public AppFiles copyInWorkingDirectory() {
            return new PlainFiles(files.copyInWorkingDirectory());
        }
    }

    private record PackagedFiles(PackagedApp packaged, FileSystemPort store, LayeredFiles files) implements AppFiles {

        PackagedFiles(PackagedApp packaged, FileSystemPort store) {
            this(packaged, store, packaged.filesOver(store));
        }

        @Override
        public AppFiles copyInWorkingDirectory() {
            return new PackagedFiles(packaged, store.copyInWorkingDirectory());
        }
    }

    private static HostPorts hostServicesFor(Bounds bounds, AppFiles appFiles, ProcessEnvironment environment,
                                             boolean wholeMachine, PausePort pause, String cafile,
                                             JavaProcess processes) {
        FilePort files = appFiles.files();
        return attachJavaImagesCodec(new JavaHost().ports()
                .withTasks(new ThreadTasks(bounds, () -> hostServicesFor(bounds, appFiles.copyInWorkingDirectory(),
                        environment.copy(), wholeMachine, pause, cafile, processes)))
                .withFiles(files)
                .withEnvironment(wholeMachine ? environment : ConfinedEnvironment.confine(environment, files))
                .withProcesses(processes)
                .withClipboard(new JavaClipboard())
                .withNetwork(new JavaSocket(Uts46::toAsciiHostName).withAddressNames(ResolverAddressNames.builtIn()))
                .withSecureTransport(new JavaSecureTransport())
                .withPause(pause)
                .withCertificateAuthority(cafile.isEmpty()
                        ? new JavaCertificateAuthority()
                        : JavaCertificateAuthority.trustingMachineAnd(Path.of(cafile))));
    }

    static void writeUtf8UnlessToAWindowsConsole() {
        Console console = System.console();
        boolean toAWindowsConsole = File.separatorChar == WINDOWS_SEPARATOR && console != null && console.isTerminal();
        if (!toAWindowsConsole) {
            System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8));
        }
    }

    private static boolean isWholeMachine(Path root) {
        return root.toAbsolutePath().normalize().getParent() == null;
    }

    private static boolean isWindowsWholeMachine(Path root) {
        return isWholeMachine(root) && File.separatorChar == WINDOWS_SEPARATOR;
    }

    private static void applyDataSwitch(
            Interpreter interpreter, ProcessEnvironment environment, String[] arguments) {

        String written = PackagedApp.readFrom(arguments).filter(PackagedApp::hasMachineFiles)
                .map(app -> nameFolder(app.store()))
                .orElseGet(() -> readTrailingArgument(DATA_SWITCH, arguments));
        if (written.isEmpty()) {
            interpreter.omitDataDirectoryFromLauncher();
            return;
        }
        environment.assign(REBOL_HOME, written);
        interpreter.setSystemValue("data", FileValue.of(written));
        interpreter.followApplicationDataDirectory();
    }

    private static String nameFolder(Path folder) {
        String named = LocalFileConvention.forSeparator(File.separatorChar).readLocalPath(folder.toString()).orElse("");
        return named.isEmpty() || named.endsWith("/") ? named : named + "/";
    }

    private static HostPorts attachJavaImagesCodec(HostPorts ports) {
        return ports.withImages(new JavaImage());
    }

    private static Bounds grantEveryHostService() {
        Bounds everything = new ExtensionDescriptors(Repl.class.getClassLoader()).addJvmSetupsTo(Bounds.standard());
        for (HostService service : HostService.values()) {
            everything = everything.grant(service);
        }
        return everything;
    }

    record CommandLine(RebolArguments arguments, String startedIn, Path root) {

        Optional<FilesBesideUrlScript.Place> findUrlScript() {
            return arguments.script().filter(ScriptUrl::isOne)
                    .map(url -> new FilesBesideUrlScript.Place(url, asScriptSeesIt(Path.of(startedIn))));
        }

        AppRun.Ended runOnce(Interpreter interpreter, CommandLineConsole console, PrintStream out, PrintStream errors) {
            tellItWhatWasAsked(interpreter);
            ScriptOutcome outcome = startAsAsked(interpreter);
            if (outcome.conclusion() == Conclusion.QUIT_EARLY) {
                return new AppRun.Ended(AppRun.Ending.QUIT, readWhatQuitCarries(outcome), false);
            }
            if (outcome.conclusion() == Conclusion.CANCELLED) {
                return new AppRun.Ended(AppRun.Ending.STOPPED, REPORT_PRODUCED_VALUE, false);
            }
            int reported = readStartReport(interpreter, outcome, errors);
            if (arguments.has(RebolArguments.Flag.HALT)) {
                return new AppRun.Ended(AppRun.Ending.QUIT,
                        new Repl(interpreter, console::nextPromptLine, out).runUntilExit(), false);
            }
            return new AppRun.Ended(reported < 0 ? AppRun.Ending.FAILED : AppRun.Ending.FINISHED, -reported, false);
        }

        private int runThrough(Interpreter interpreter, CommandLineConsole console, PrintStream out, PrintStream errors) {
            tellItWhatWasAsked(interpreter);
            int reported = REPORT_PRODUCED_VALUE;
            if (!bootStopsShortOfStart()) {
                ScriptOutcome outcome = startAsAsked(interpreter);
                if (outcome.conclusion() == Conclusion.QUIT_EARLY) {
                    return readWhatQuitCarries(outcome);
                }
                reported = readStartReport(interpreter, outcome, errors);
            }
            if (arguments.has(RebolArguments.Flag.CGI) || !followsWithConsole(reported)) {
                return 0;
            }
            if (reported < 0 && !arguments.has(RebolArguments.Flag.HALT)) {
                interpreter.run(REBOL_CLOSE_PRINT_COMMAND);
                return -reported;
            }
            return new Repl(interpreter, console::nextPromptLine, out).runUntilExit();
        }

        private ScriptOutcome startAsAsked(Interpreter interpreter) {
            return arguments.has(RebolArguments.Flag.TRACE) ? interpreter.startTraced() : interpreter.start();
        }

        private boolean bootStopsShortOfStart() {
            return arguments.valueOf(RebolArguments.Flag.BOOT)
                    .map(level -> LEVELS_THAT_STOP_SHORT_OF_START.contains(level.toLowerCase(Locale.ROOT)))
                    .orElse(false);
        }

        private boolean followsWithConsole(int reported) {
            return arguments.script().isEmpty() || reported < 0 || arguments.has(RebolArguments.Flag.HALT);
        }

        private int readStartReport(Interpreter interpreter, ScriptOutcome outcome, PrintStream errors) {

            if (outcome.conclusion() == Conclusion.HALTED) {
                return REPORT_HALTED;
            }
            if (escapesEveryCatch(outcome) || outcome.succeeded()) {
                return REPORT_PRODUCED_VALUE;
            }
            errors.print(interpreter.responseBasedOnOutcome(outcome));
            return REPORT_ERROR;
        }

        private void tellItWhatWasAsked(Interpreter interpreter) {
            tellItWhereItStarted(interpreter);
            interpreter.setSystemValue("flags", listFlagsGiven());
            if (arguments.has(RebolArguments.Flag.QUIET)) {
                interpreter.setSystemValue("quiet", LogicValue.yes());
            }
            if (arguments.has(RebolArguments.Flag.NO_COLOR)) {
                interpreter.setSystemValue("no-color", LogicValue.yes());
            }
            arguments.script().ifPresent(script ->
                    interpreter.setSystemValue("script", ScriptUrl.isOne(script)
                            ? UrlValue.of(script)
                            : FileValue.of(script)));
            arguments.valueOf(RebolArguments.Flag.BOOT).ifPresent(level ->
                    interpreter.setSystemValue("boot-level", WordValue.of(level)));
            interpreter.setSystemValue("args", listArgumentsForScript());
            tellAsText(interpreter, "do-arg", RebolArguments.Flag.DO);
            tellAsText(interpreter, "debug", RebolArguments.Flag.DEBUG);
            tellAsText(interpreter, "version", RebolArguments.Flag.VERSION);
            tellAsText(interpreter, "import", RebolArguments.Flag.IMPORT);
            arguments.valueOf(RebolArguments.Flag.SECURE).ifPresent(policy ->
                    interpreter.setSystemValue("secure", WordValue.of(policy)));
        }

        private void tellAsText(Interpreter interpreter, String option, RebolArguments.Flag flag) {
            arguments.valueOf(flag).ifPresent(text ->
                    interpreter.setSystemValue(option, StringValue.of(text)));
        }

        private void tellItWhereItStarted(Interpreter interpreter) {
            interpreter.setSystemValue("path", FileValue.of(
                    dirize(asScriptSeesIt(Path.of(startedIn)))));
            interpreter.run("change-dir system/options/path");
        }

        private AnyBlockValue listArgumentsForScript() {
            List<Value> given = new ArrayList<>();
            arguments.listArgumentsForScript().forEach(each -> given.add(StringValue.of(each)));
            return BlockValue.of(given);
        }

        private AnyBlockValue listFlagsGiven() {
            List<Value> given = new ArrayList<>();
            arguments.flags().forEach(flag -> given.add(WordValue.of(flag.spelling())));
            given.add(LogicValue.yes());
            return BlockValue.of(given);
        }

        private String asScriptSeesIt(Path host) {
            Path absolute = realPath(host);
            if (isWindowsWholeMachine(root)) {
                return LocalFileConvention.WINDOWS.readLocalPath(absolute.toString()).orElse(nameRoot());
            }
            Path realRoot = realPath(root);
            if (!absolute.startsWith(realRoot)) {
                return nameRoot();
            }
            String inside = realRoot.relativize(absolute).toString().replace('\\', '/');
            return inside.isEmpty() ? nameRoot() : "/" + inside;
        }

        private Path realPath(Path host) {
            try {
                return host.toRealPath();
            } catch (IOException notThere) {
                return host.toAbsolutePath().normalize();
            }
        }

        private static String nameRoot() {
            return "/";
        }

        private static String dirize(String path) {
            return path.endsWith("/") ? path : path + "/";
        }
    }

    private static boolean escapesEveryCatch(ScriptOutcome outcome) {
        return outcome.conclusion() == Conclusion.RAISED
                && outcome.value() instanceof ErrorValue error
                && error.category() == ErrorCategory.THROW;
    }

    private static int readWhatQuitCarries(ScriptOutcome outcome) {
        return outcome.value() instanceof IntegerValue(long magnitude) ? (int) magnitude : 0;
    }

    /** Runs until the input ends or the user asks to stop. */
    public void run() {
        runUntilExit();
    }

    private int runUntilExit() {
        StringBuilder pending = new StringBuilder();
        ConsoleContinuation continuation = new ConsoleContinuation();

        while (true) {
            output.print(continuation.isWaitingForMore()
                    ? CONTINUATION_AROUND_BRACKET + continuation.findWhatIsStillOpen()
                            + CONTINUATION_AROUND_BRACKET
                    : PROMPT);
            output.flush();

            String line = readLine();
            if (line == null) {
                if (!continuation.isWaitingForMore()) {
                    return 0;
                }
                continuation.takeInput();
                pending.setLength(0);
                continue;
            }
            String terminated = line + "\n";
            continuation.read(terminated);
            pending.append(terminated);
            if (continuation.isWaitingForMore()) {
                continue;
            }
            String source = pending.toString();
            pending.setLength(0);
            continuation.takeInput();
            ScriptOutcome outcome = evaluate(source);
            if (outcome.conclusion() == Conclusion.QUIT_EARLY) {
                return readWhatQuitCarries(outcome);
            }
            if (outcome.conclusion() == Conclusion.CANCELLED) {
                return REPORT_PRODUCED_VALUE;
            }
            output.print(interpreter.responseBasedOnOutcome(outcome));
        }
    }

    private ScriptOutcome evaluate(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.run(source);
    }

    private String readLine() {
        return input.nextLine();
    }

    private static String readLineFrom(BufferedReader input) {
        try {
            return input.readLine();
        } catch (IOException problem) {
            throw new UncheckedIOException("cannot read from the console", problem);
        }
    }
}
