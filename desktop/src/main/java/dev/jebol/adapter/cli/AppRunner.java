package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.StartedPrograms;
import dev.jebol.application.Extension;
import dev.jebol.application.FilesBesideUrlScript;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.DeclaredApp;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

public final class AppRunner implements AutoCloseable {

    private final JebolCommandLine given;
    private final FilesBesideUrlScript.LocalUse localUse;
    private final String startedIn;
    private final PrintStream out;
    private final PrintStream errors;
    private final StreamOutput output;
    private final RecallableInput typed;
    private final CommandLineConsole console;
    private final KeptScreen screen;
    private final StartedPrograms programs = new StartedPrograms();
    private List<Extension> added = List.of();
    private Consumer<Interpreter> watching = interpreter -> {
    };

    private record Terminal(RecallableInput typed, StreamOutput output, CommandLineConsole console,
                            PrintStream out, PrintStream errors) {

        private static Terminal ofThisProcess(InputStream typed, PrintStream out, PrintStream errors) {
            StreamOutput output = new StreamOutput(out, errors);
            RecallableInput recallable = new RecallableInput(typed);
            return new Terminal(recallable, output, CommandLineConsole.forThisProcess(recallable, output, out),
                    out, errors);
        }

        private static Terminal withoutInput(PrintStream out, PrintStream errors) {
            StreamOutput output = new StreamOutput(out, errors);
            return new Terminal(new RecallableInput(InputStream.nullInputStream()), output,
                    CommandLineConsole.withoutInput(output, out, errors), out, errors);
        }
    }

    AppRunner(JebolCommandLine given, FilesBesideUrlScript.LocalUse localUse, String startedIn,
              InputStream typed, PrintStream out, PrintStream errors) {
        this(given, localUse, startedIn, Terminal.ofThisProcess(typed, out, errors));
    }

    private AppRunner(JebolCommandLine given, FilesBesideUrlScript.LocalUse localUse, String startedIn,
                      Terminal terminal) {
        this.given = given;
        this.localUse = localUse;
        this.startedIn = startedIn;
        this.out = terminal.out();
        this.errors = terminal.errors();
        this.output = terminal.output();
        this.typed = terminal.typed();
        this.console = terminal.console();
        ChosenScreen chosen = new ChosenScreen(given.arguments());
        chosen.chooseHeadlessMode();
        this.screen = chosen.keepBetweenRuns(out);
        console.askWhetherEscaped(typed::isRecalled);
        Runtime.getRuntime().addShutdownHook(new Thread(programs::endAll));
    }

    public static AppRunner onThisTerminal(JebolCommandLine given, FilesBesideUrlScript.LocalUse localUse,
                                           UnaryOperator<PrintStream> showing) {
        Repl.writeUtf8UnlessToAWindowsConsole();
        AppRunner runner = new AppRunner(given, localUse, System.getProperty("user.dir", "."),
                new FileInputStream(FileDescriptor.in), showing.apply(System.out), showing.apply(System.err));
        Runtime.getRuntime().addShutdownHook(new Thread(runner.console::close));
        return runner;
    }

    public static AppRunner withoutTerminal(JebolCommandLine given, FilesBesideUrlScript.LocalUse localUse,
                                            Path startedIn, PrintStream out, PrintStream errors) {
        return new AppRunner(given, localUse, startedIn.toString(), Terminal.withoutInput(out, errors));
    }

    public void watchRuns(Extension extension, Consumer<Interpreter> watch) {
        added = List.of(extension);
        watching = watch;
    }

    public Optional<String> findPageAwaitingBrowser() {
        return screen.findPageAwaitingBrowser();
    }

    public void whenOperatorStops(Runnable stop) {
        console.whenEscaped(stop);
        screen.whenOperatorClosesLast(stop);
    }

    public AppRun prepare(String url, Optional<Path> appFolder) {
        return new Run(url, appFolder.map(AppEntry::declaredApp).orElse(DeclaredApp.NONE));
    }

    @Override
    public void close() {
        programs.endAll();
        screen.close();
        console.close();
    }

    private final class Run implements AppRun {

        private final String url;
        private final DeclaredApp declared;
        private Optional<Interpreter> running = Optional.empty();
        private boolean askedToEnd;

        private Run(String url, DeclaredApp declared) {
            this.url = url;
            this.declared = declared;
        }

        @Override
        public Ended run(Runnable scriptBegins) {
            programs.endAll();
            typed.resume();
            console.forgetModes();
            RebolArguments asked = given.read();
            asked.nameScript(url);
            Path root = Repl.readRoot(given.arguments());
            Repl.CommandLine commandLine = new Repl.CommandLine(asked, startedIn, root);
            Interpreter interpreter = build(commandLine, root);
            if (!isAskedToEnd()) {
                scriptBegins.run();
            }
            watching.accept(interpreter);
            Ended ended;
            try {
                begin(interpreter);
                ended = commandLine.runOnce(interpreter, console, out, errors);
            } finally {
                interpreter.close();
            }
            boolean stopped = finish();
            Ending ending = stopped ? Ending.STOPPED : ended.ending();
            boolean showedWindow = screen.hasShownWindow();
            screen.endRun(ending == Ending.STOPPED || ending == Ending.FAILED);
            return new Ended(ending, ended.status(), showedWindow);
        }

        private Interpreter build(Repl.CommandLine commandLine, Path root) {
            Interpreter interpreter = Repl.buildInterpreter(given.arguments(), output, console, root,
                    commandLine.findUrlScript().map(place -> new Repl.UrlScript(place, localUse)),
                    LaunchedServices.forLaunch(Optional.empty(), new BareScriptBackground()),
                    ports -> screen.attachTo(ports, this::isAskedToEnd), added, programs);
            interpreter.declareApp(declared);
            return interpreter;
        }

        private synchronized void begin(Interpreter interpreter) {
            running = Optional.of(interpreter);
            if (askedToEnd) {
                end();
            }
        }

        private synchronized boolean isAskedToEnd() {
            return askedToEnd;
        }

        private synchronized boolean finish() {
            running = Optional.empty();
            return askedToEnd;
        }

        @Override
        public synchronized void end() {
            askedToEnd = true;
            running.ifPresent(interpreter -> {
                interpreter.close();
                typed.recall();
                screen.stopAsking();
            });
        }
    }
}
