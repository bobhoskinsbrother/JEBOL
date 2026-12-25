package org.jebol.application;

import org.jebol.domain.eval.*;
import org.jebol.domain.eval.watch.RunWatcher;
import org.jebol.domain.host.*;
import org.jebol.domain.read.TranscodeResult;
import org.jebol.domain.value.*;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * One REBOL interpreter, embedded in a host application.
 *
 * <p>An instance is owned by one thread and holds every value reachable from
 * it. Series share mutable storage by design, so aliasing is observable, and
 * confining that to one thread is what makes it need no synchronisation at
 * all. A host wanting concurrency runs several instances; handing one to two
 * threads is a mistake this class does not defend against and does not make
 * safe.
 *
 * <p>Nothing here throws for anything a script can do. Failing, running too
 * long and nesting too deep all arrive as a {@link ScriptOutcome}, because a
 * host that had to catch a throwable to learn a script misbehaved could not
 * tell that apart from a bug in JEBOL.
 */
public final class Interpreter implements AutoCloseable {

    private static final Duration PATIENCE_WITH_CLOSING_PORT = Duration.ofSeconds(1);
    private static final Duration PATIENCE_WITH_CLOSING_EVERY_PORT = Duration.ofSeconds(10);

    private static final String HOST_CLOSED_INTERPRETER = "the host closed the interpreter";

    private static final int CONSOLE_PRINT_MAX_LENGTH = 500;
    private static final int CONSOLE_PRINT_MAX_ERROR_LENGTH = 640;

    private static final String RESULT_MARKER = "== ";

    private static final String DIRECTORY_SEPARATOR = "/";

    private static final String ROOT_AS_SCRIPT_SEES_IT = DIRECTORY_SEPARATOR;

    private static final String APPLICATION_DATA_IN_HOME = ".jebol/";

    private static final String DATA_DIRECTORY_CHILD_WORKS_OUT = "";

    private static final int UNTRACED = 0;

    private static final int LEVEL_TRACED_FROM_START = 9999;

    private final Context systemContext;
    private final SystemPaths systemPaths;
    private final Evaluator evaluator;
    private final RebolLibraryLoader library;
    private final Bounds bounds;
    private final HeapInUse heapInUse;
    private final HostPorts ports;
    private final AtomicBoolean cancellationRequested = new AtomicBoolean();
    private final AtomicBoolean escapeRequested = new AtomicBoolean();
    private final AtomicReference<Life> life = new AtomicReference<>(Life.IDLE);
    private volatile long deadlineNanos = Long.MAX_VALUE;
    private volatile Optional<RunWatcher> watcher = Optional.empty();
    private final List<ExtensionReport> extensionReports;
    private final GrantedServices grantedServices;

    private enum Life { IDLE, RUNNING, CLOSING, CLOSED }

    private static final Set<String> WORDS_OF_USER_ALONE = Set.of("rebol", "lib-local");

    private Context userContext;
    private String sharedRoot = "";

    private Interpreter(HostPorts ports, OutputPort output, Bounds bounds) {
        checkPorts(ports);
        this.ports = ports;
        Set<HostService> duringBoot = EnumSet.of(HostService.CLOCK, HostService.WINDOWS);
        duringBoot.addAll(bounds.grantedServices());
        RebolFiles rebolFiles = new RebolFiles(this.ports.carriedFiles());
        Boot boot = Boot.makeStandard(
                this.ports.machine(), this.ports.digests(), rebolFiles, duringBoot);
        this.bounds = bounds;
        this.heapInUse = bounds.hasMemoryCeiling() ? new HeapInUse(bounds.memoryCeiling()) : null;
        SystemObject system = boot.start();
        this.systemContext = system.lib();
        this.systemPaths = new SystemPaths(systemContext);
        this.userContext = Context.makeChildOf(systemContext);
        this.evaluator = new Evaluator(
                systemContext,
                this.ports,
                boot.construction(),
                boot::makeMakerFor,
                output,
                bounds.maximumNesting(),
                new Interruption() {
                    @Override
                    public Optional<String> reasonToStop() {
                        return Interpreter.this.reasonToStop();
                    }

                    @Override
                    public boolean takeEscape() {
                        return escapeRequested.getAndSet(false);
                    }

                    @Override
                    public boolean isPastMemoryCeiling() {
                        return heapInUse != null && heapInUse.isOver();
                    }

                    @Override
                    public void holdLimitDuring(Runnable pause) {
                        Interpreter.this.holdLimitDuring(pause);
                    }
                },
                bounds.checkEvery());
        boot.connectTracing(evaluator);
        evaluator.putRuntimeWordsIn(userContext);
        this.library = new RebolLibraryLoader(rebolFiles, systemContext, system.internals(), this::run);
        library.supplySymbolsAndModules(evaluator);
        library.declareSystemObject(evaluator);
        publishUserContext();
        library.load(evaluator);
        refreshUserWordsFromLibrary();
        declareLauncherAfterLibraryLoads();
        declareApp(DeclaredApp.NONE);
        library.registerSchemes();
        evaluator.installHostsHttpActor();
        boot.grantOnly(bounds.grantedServices());
        evaluator.policies().letAskAtConsole(bounds.grantedServices().contains(HostService.CONSOLE));
        boot.markOnlyUnavailable(bounds.unavailableServices());
        boot.useHostName(bounds.hostName());
        system.forgetStartupState();
        SealedLibrary library = new SealedLibrary(systemContext);
        library.seal();
        ExtensionInstallation installation = new ExtensionInstallation(evaluator, library, boot.ports());
        List<ExtensionReport> reports = new ArrayList<>(bounds.refusedExtensions());
        bounds.extensions().stream().map(installation::installAndReport).forEach(reports::add);
        this.extensionReports = List.copyOf(reports);
        handFilesystemAndScreenTheirWork();
        this.ports.files().fetchThrough(new UrlFetching(evaluator, systemContext)::fetch);
        evaluator.symbols().startCountingSessionReads();
        this.grantedServices = boot.grantedServices();
        grantedServices.forgetAskedFor();
    }

    public Set<HostService> servicesAskedFor() {
        return grantedServices.askedFor();
    }

    public static Interpreter createOn(HostPorts ports, OutputPort output, Bounds bounds) {
        return new Interpreter(ports, output, bounds);
    }

    public Bounds bounds() {
        return bounds;
    }

    public Context userContext() {
        return userContext;
    }

    public List<ExtensionReport> extensions() {
        return extensionReports;
    }

    public ScriptOutcome run(String source) {
        return concludeWithinBounds(() -> evaluate(source, Optional.empty()));
    }

    /**
     * Runs a script whose text the host has read itself. A debugger knows its
     * values by the file named here, as it does those of a file DO reads.
     */
    public ScriptOutcome runScript(String source, String file) {
        Optional<SourceOrigin> origin = evaluator.isWatched()
                ? Optional.of(new SourceOrigin(file, 1))
                : Optional.empty();
        return concludeWithinBounds(() -> evaluate(source, origin));
    }

    public Crossing.CrossedCopy receive(Crossing crossing) {
        return crossing.copyInto(userContext, systemContext);
    }

    public ScriptOutcome runReceived(Crossing.CrossedCopy copy) {
        return concludeWithinBounds(() -> copy.markLinesOnThisThread() instanceof AnyBlockValue body
                ? evaluator.evaluate(body, userContext)
                : new Outcome.Completed(copy.value()));
    }

    public void setSystemValue(String option, Value value) {
        evaluator.setSystemOption(option, value);
    }

    public ScriptOutcome startTraced() {
        return start(LEVEL_TRACED_FROM_START);
    }

    public ScriptOutcome start() {
        return start(UNTRACED);
    }

    private ScriptOutcome start(int traceLevel) {
        library.handOverToStart();
        evaluator.tracing().setLevel(traceLevel, false, 0);
        ScriptOutcome outcome =
                concludeWithinBounds(() -> evaluator.applyAsHostApplies("start"));
        adoptUserContextStartMade();
        return outcome;
    }

    private void checkPorts(HostPorts ports) {
        if (ports == null) {
            throw new IllegalArgumentException(
                    "an interpreter is built with its ports; a JVM host takes them from JavaHost");
        }
        if (findOperatingSystem(ports).isBlank()) {
            throw new IllegalArgumentException("Unknown operating system");
        }
    }

    private static String findOperatingSystem(HostPorts ports) {
        try {
            return ports.machine().operatingSystem();
        } catch (FilePort.Denied noMachine) {
            throw new IllegalArgumentException(
                    "an interpreter needs a machine, and HostPorts.none() has none;"
                            + " start from new JavaHost().ports() on a JVM", noMachine);
        }
    }

    private void declareLauncherAfterLibraryLoads() {
        if (!bounds.grantedServices().contains(HostService.PROCESSES)) {
            return;
        }
        registerLauncherAsBoot(ports.machine().launcherFor("/", ""));
    }

    private void publishUserContext() {
        if (systemContext.contains("system")
                && systemContext.findSlotFor("system").value()
                        instanceof ObjectValue system
                && system.context().holds("contexts")
                && system.context().ownSlotFor("contexts").value() instanceof ObjectValue(Context context)) {
            ObjectValue user = new ObjectValue(userContext);
            userContext.pointItsOwnSelfAt(user);
            context.register("user", user);
            registerContextWithRebolAndLibLocal(system, user);
        }
    }

    private void refreshUserWordsFromLibrary() {
        userContext.listFieldsExceptSelf().keySet().stream()
                .filter(name -> !WORDS_OF_USER_ALONE.contains(name))
                .filter(systemContext::hasItsOwnSlotFor)
                .forEach(name -> userContext.findSlotFor(name)
                        .setValue(systemContext.findSlotFor(name).value()));
    }

    private void registerContextWithRebolAndLibLocal(ObjectValue system, ObjectValue user) {
        userContext.register("REBOL", system);
        userContext.register("lib-local", user);
    }

    public Map<String, String> borrowedLoadFailures() {
        return library.borrowedLoadFailures();
    }

    private void adoptUserContextStartMade() {
        if (systemPaths.follow("system", "contexts", "user") instanceof ObjectValue(Context made)
                && made != userContext) {
            userContext = made;
        }
    }

    private void giveItUserSlotHoldingWhatLibHolds(AnyWordValue word, Context context) {
        context.register(word.spelling(), libValueFromContext(word, context));
    }

    private Value libValueFromContext(AnyWordValue word, Context context) {
        if (context.contains(word.canonical())) {
            return context.findSlotFor(word.canonical()).value();
        }
        return systemContext.contains(word.canonical())
                ? systemContext.findSlotFor(word.canonical()).value()
                : UnsetValue.unset();
    }

    private ScriptOutcome concludeWithinBounds(Supplier<Outcome> evaluating) {
        return runUnlessClosed(() -> concludeRun(evaluating), this::concludeAsClosed);
    }

    private <T> T runUnlessClosed(Supplier<T> running, Supplier<T> whenClosed) {
        if (life.compareAndSet(Life.IDLE, Life.RUNNING)) {
            try {
                return withSystemPorts(running);
            } finally {
                endRun();
            }
        }
        return life.get() == Life.RUNNING ? withSystemPorts(running) : whenClosed.get();
    }

    private <T> T withSystemPorts(Supplier<T> running) {
        return Molder.findSystemPortsThrough(evaluator::findHostPort, running);
    }

    private void endRun() {
        if (!life.compareAndSet(Life.RUNNING, Life.IDLE)) {
            life.set(Life.CLOSED);
            letGo();
        }
    }

    private ScriptOutcome concludeAsClosed() {
        Stopped closed = new Stopped(HOST_CLOSED_INTERPRETER);
        return new ScriptOutcome(concludeFrom(closed), reportStoppedRun(closed), Duration.ZERO);
    }

    @Override
    public void close() {
        for (Life now = life.get(); now == Life.IDLE || now == Life.RUNNING; now = life.get()) {
            if (now == Life.IDLE && life.compareAndSet(Life.IDLE, Life.CLOSED)) {
                letGo();
            } else if (now == Life.RUNNING && life.compareAndSet(Life.RUNNING, Life.CLOSING)) {
                ports.pause().wake();
                watcher.ifPresent(RunWatcher::endHold);
            }
        }
    }

    public boolean isClosed() {
        return life.get() == Life.CLOSED;
    }

    private void letGo() {
        LeftOpen leftOpen = evaluator.leftOpen();
        leftOpen.endTasks();
        long patienceEnds = System.nanoTime() + PATIENCE_WITH_CLOSING_EVERY_PORT.toNanos();
        for (Optional<PortValue> port = leftOpen.takeNewestPort(); port.isPresent();
                port = leftOpen.takeNewestPort()) {
            closePort(port.get(), patienceEnds);
        }
        leftOpen.closeWhatHandlesHold();
    }

    private void closePort(PortValue port, long patienceEnds) {
        long startedAt = System.nanoTime();
        if (startedAt >= patienceEnds && port.actorWrittenInRebol().isPresent()) {
            return;
        }
        cancellationRequested.set(false);
        escapeRequested.set(false);
        deadlineNanos = Math.min(startedAt + PATIENCE_WITH_CLOSING_PORT.toNanos(),
                Math.max(patienceEnds, startedAt + 1));
        try {
            evaluator.closePortOrLeaveIt(port);
        } finally {
            deadlineNanos = Long.MAX_VALUE;
        }
    }

    private ScriptOutcome concludeRun(Supplier<Outcome> evaluating) {
        cancellationRequested.set(false);
        escapeRequested.set(false);
        evaluator.ports().screen().acceptPendingReports();
        long startedAt = System.nanoTime();
        deadlineNanos = bounds.computeDeadline(startedAt);
        try {
            return conclude(evaluating.get(), startedAt);
        } catch (QuitRequested quit) {
            return new ScriptOutcome(
                    Conclusion.QUIT_EARLY,
                    quit.answer(),
                    Duration.ofNanos(System.nanoTime() - startedAt));
        } catch (HaltRequested halted) {
            return new ScriptOutcome(
                    Conclusion.HALTED,
                    UnsetValue.unset(),
                    Duration.ofNanos(System.nanoTime() - startedAt));
        } catch (Stopped stopped) {
            return new ScriptOutcome(
                    concludeFrom(stopped),
                    reportStoppedRun(stopped),
                    Duration.ofNanos(System.nanoTime() - startedAt));
        } finally {
            deadlineNanos = Long.MAX_VALUE;
            evaluator.ports().screen().offerShown();
        }
    }

    public void cancel() {
        cancellationRequested.set(true);
        watcher.ifPresent(RunWatcher::endHold);
    }

    public void escape() {
        escapeRequested.set(true);
    }

    public void forgetEscape() {
        escapeRequested.set(false);
    }

    public boolean isEscaping() {
        return escapeRequested.get();
    }

    public record Step(ScriptOutcome outcome, String rest) {
    }

    public Step runNext(String source) {
        return runUnlessClosed(() -> takeStep(source), () -> new Step(concludeAsClosed(), ""));
    }

    private Step takeStep(String source) {
        cancellationRequested.set(false);
        escapeRequested.set(false);
        evaluator.ports().screen().acceptPendingReports();
        long startedAt = System.nanoTime();
        deadlineNanos = bounds.computeDeadline(startedAt);
        try {
            TranscodeResult read = evaluator.read(source);
            if (!read.succeeded()) {
                return new Step(
                        conclude(new Outcome.Raised(read.error().orElseThrow()), startedAt),
                        "");
            }
            AnyBlockValue values = read.values().orElseThrow();
            if (values.atTail()) {
                return new Step(conclude(
                        new Outcome.Completed(UnsetValue.unset()), startedAt), "");
            }
            defineWordsIn(values);
            AnyBlockValue bound = Binder.bind(values, userContext);
            try {
                Evaluator.Step taken = evaluator.evaluateNextOrRaise(bound, userContext);
                return new Step(
                        conclude(new Outcome.Completed(taken.value()), startedAt),
                        Molder.moldOnly(bound.atIndex(taken.nextIndex())));
            } catch (Raised raised) {
                return new Step(
                        conclude(new Outcome.Raised(raised.error()), startedAt),
                        Molder.moldOnly(bound.atIndex(2)));
            }
        } catch (QuitRequested quit) {
            return new Step(new ScriptOutcome(
                    Conclusion.QUIT_EARLY,
                    quit.answer(),
                    Duration.ofNanos(System.nanoTime() - startedAt)), "");
        } catch (HaltRequested halted) {
            return new Step(new ScriptOutcome(
                    Conclusion.HALTED,
                    UnsetValue.unset(),
                    Duration.ofNanos(System.nanoTime() - startedAt)), "");
        } catch (Stopped stopped) {
            return new Step(new ScriptOutcome(
                    concludeFrom(stopped),
                    reportStoppedRun(stopped),
                    Duration.ofNanos(System.nanoTime() - startedAt)), "");
        } finally {
            deadlineNanos = Long.MAX_VALUE;
            evaluator.ports().screen().offerShown();
        }
    }

    private Outcome evaluate(String source, Optional<SourceOrigin> origin) {
        TranscodeResult read = evaluator.read(source, origin);
        if (!read.succeeded()) {
            return new Outcome.Raised(read.error().orElseThrow());
        }
        defineWordsIn(read.values().orElseThrow());
        AnyBlockValue bound = Binder.bind(read.values().orElseThrow(), userContext);
        return evaluator.evaluate(bound, userContext);
    }

    private ScriptOutcome conclude(Outcome outcome, long startedAt) {
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
        return switch (outcome) {
            case Outcome.Completed completed ->
                    new ScriptOutcome(Conclusion.PRODUCED_VALUE, completed.result(), elapsed);
            case Outcome.Raised raised ->
                    new ScriptOutcome(Conclusion.RAISED,
                            evaluator.speakHere(raised.failure()), elapsed);
        };
    }

    public void watchWith(RunWatcher watching) {
        this.watcher = Optional.of(watching);
        evaluator.watchWith(watching);
    }

    public void holdHere() {
        evaluator.holdIfWatched();
    }

    public String hostPath(String scriptsPath) {
        return evaluator.ports().files().hostPath(scriptsPath);
    }

    private void holdLimitDuring(Runnable pause) {
        if (deadlineNanos == Long.MAX_VALUE) {
            pause.run();
            return;
        }
        long left = deadlineNanos - System.nanoTime();
        deadlineNanos = Long.MAX_VALUE;
        try {
            pause.run();
        } finally {
            deadlineNanos = System.nanoTime() + left;
        }
    }

    private Optional<String> reasonToStop() {
        if (System.nanoTime() >= deadlineNanos) {
            return Optional.of("the script ran longer than "
                    + bounds.timeLimit().toMillis() + "ms");
        }
        if (cancellationRequested.get()) {
            return Optional.of("the host asked the script to stop");
        }
        if (life.get() == Life.CLOSING) {
            return Optional.of(HOST_CLOSED_INTERPRETER);
        }
        return Optional.empty();
    }

    private Conclusion concludeFrom(Stopped stopped) {
        return stopped.reason().startsWith("the host") ? Conclusion.CANCELLED : Conclusion.TIMED_OUT;
    }

    private ErrorValue reportStoppedRun(Stopped stopped) {
        return evaluator.speakHere(ErrorValue.of(ErrorCategory.ACCESS, identify(stopped),
                stopped.reason(), StringValue.of(stopped.reason())));
    }

    private String identify(Stopped stopped) {
        return concludeFrom(stopped) == Conclusion.CANCELLED ? "cancelled" : "timeout";
    }

    public void defineNewWordsIn(String source) {
        TranscodeResult read = evaluator.read(source);
        read.values().ifPresent(this::defineWordsIn);
    }

    private void defineWordsIn(AnyBlockValue block) {
        defineWordsIn(block, userContext);
    }

    private void defineWordsIn(AnyBlockValue block, Context into) {
        for (Value item : block.remaining()) {
            switch (item) {
                case AnyWordValue word -> {
                    if (!into.answersAlreadyTo(word.canonical())) {
                        giveItUserSlotHoldingWhatLibHolds(word, into);
                    }
                }
                case AnyBlockValue nested -> defineWordsIn(nested, into);
                default -> {
                }
            }
        }
    }

    public void define(String name, Object supplied) {
        userContext.register(name, HostValues.fromHost(supplied));
    }

    public void defineNull(String name, Class<?> type) {
        userContext.register(name, JavaObjectValue.holdHostNull(type.getName()));
    }

    private void handFilesystemAndScreenTheirWork() {
        if (hostGaveFileSystem()) {
            setDirectoriesFromFilePort(ports.files());
            setSharedRootForChildInterpreters(ports.files());
            followApplicationDataDirectory();
        }
        handOverRootGobTo(ports.screen());
        dispatchDrawDialectTo(ports.screen());
        declareTouchTarget(ports.screen());
    }

    private void declareTouchTarget(ScreenPort port) {
        if (systemPaths.follow("system", "view") instanceof ObjectValue(Context view)) {
            view.register("touch-target", WordValue.of(port.touchTarget().word()));
        }
    }

    private void setDirectoriesFromFilePort(FilePort files) {
        String home = asDirectory(files.findScriptPath(ports.machine().homeDirectory()).orElse(ROOT_AS_SCRIPT_SEES_IT));
        setSystemValue("home", FileValue.of(home));
        setSystemValue("data", FileValue.of(home + APPLICATION_DATA_IN_HOME));
        setSystemValue("path", FileValue.of(asDirectory(
                files.findScriptPath(ports.machine().currentDirectory()).orElse(ROOT_AS_SCRIPT_SEES_IT))));
    }

    private static String asDirectory(String path) {
        return path.endsWith(DIRECTORY_SEPARATOR) ? path : path + DIRECTORY_SEPARATOR;
    }

    private boolean hostGaveFileSystem() {
        try {
            ports.files().workingDirectory();
            return true;
        } catch (RuntimeException noFileSystem) {
            return false;
        }
    }

    private void dispatchDrawDialectTo(ScreenPort port) {
        Value declared = systemPaths.follow("system", "dialects", "draw");
        if (!(declared instanceof UnsetValue)) {
            port.useDrawDialect(declared);
        }
    }

    private void handOverRootGobTo(ScreenPort port) {
        if (systemPaths.follow("system", "view", "screen-gob") instanceof GobValue root) {
            port.takeAsRoot(root);
        }
    }

    public void followApplicationDataDirectory() {
        library.placeModulesDirectory();
        constrainInterpreter(findDataDirectory());
    }

    public void omitDataDirectoryFromLauncher() {
        constrainInterpreter(DATA_DIRECTORY_CHILD_WORKS_OUT);
    }

    private void setSharedRootForChildInterpreters(FilePort port) {
        if (!bounds.grantedServices().contains(HostService.PROCESSES)) {
            return;
        }
        try {
            sharedRoot = port.hostPath("/");
        } catch (RuntimeException noRoot) {
            sharedRoot = "";
        }
    }

    private void constrainInterpreter(String dataDirectory) {
        if (sharedRoot.isEmpty()) {
            return;
        }
        Value launcher = ports.machine().launcherFor(sharedRoot, dataDirectory);
        if (launcher instanceof FileValue file) {
            evaluator.ports().files().acceptFileFromOutsideRoot(file.text());
        }
        registerLauncherAsBoot(launcher);
    }

    public void declareApp(DeclaredApp app) {
        if (systemPaths.follow("system", "options") instanceof ObjectValue(Context options)) {
            options.register("app-colour", app.colourRgb().isPresent()
                    ? TupleValue.of(app.colourRgb().getAsInt() >> 16 & 0xFF,
                            app.colourRgb().getAsInt() >> 8 & 0xFF, app.colourRgb().getAsInt() & 0xFF)
                    : NoneValue.none());
            options.register("app-look", WordValue.of(app.look().word()));
        }
    }

    private void registerLauncherAsBoot(Value launcher) {
        if (systemPaths.follow("system", "options") instanceof ObjectValue(Context options)) {
            options.register("boot", launcher);
        }
    }

    private String findDataDirectory() {
        return systemPaths.follow("system", "options", "data") instanceof AnyStringValue written
                ? written.text()
                : "";
    }

    public String responseBasedOnOutcome(ScriptOutcome outcome) {
        Value result = outcome.value();
        evaluator.setSystemState("last-result", result);
        if (outcome.conclusion() == Conclusion.HALTED || result instanceof UnsetValue) {
            return "";
        }
        if (result instanceof ErrorValue error) {
            return truncateAt(CONSOLE_PRINT_MAX_ERROR_LENGTH, error.formAsRebolDoes()) + "\n";
        }
        if (!showsResults(result.datatype())) {
            return "";
        }
        return RESULT_MARKER + truncateAt(CONSOLE_PRINT_MAX_LENGTH, show(result)) + "\n\n";
    }

    private boolean showsResults(Datatype type) {
        return systemPaths.follow("system", "options", "result-types") instanceof TypesetValue shown
                && shown.holds(type);
    }

    private String truncateAt(int longest, String written) {
        if (written.codePointCount(0, written.length()) <= longest) {
            return written;
        }
        return written.substring(0, written.offsetByCodePoints(0, longest)) + "...";
    }

    public TranscodeResult read(String source) {
        return evaluator.read(source);
    }

    public String display(ScriptOutcome outcome) {
        if (outcome.succeeded() && outcome.value() instanceof UnsetValue) {
            return "";
        }
        return outcome.display();
    }

    public String show(Value value) {
        return withSystemPorts(() -> Molder.mold(value));
    }
}
