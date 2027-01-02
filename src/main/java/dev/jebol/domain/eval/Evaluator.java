package dev.jebol.domain.eval;

import dev.jebol.domain.host.*;
import dev.jebol.domain.eval.ports.ActionSentToPort;
import dev.jebol.domain.eval.ports.HttpSchemeActor;
import dev.jebol.domain.eval.ports.WebSocketSchemeActor;
import dev.jebol.domain.eval.security.PolicyEnforcement;
import dev.jebol.domain.eval.watch.OpenBlock;
import dev.jebol.domain.eval.watch.RunWatcher;
import dev.jebol.domain.value.Construction;
import dev.jebol.domain.read.TranscodeResult;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.*;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class Evaluator {

    public static final int DEFAULT_MAXIMUM_DEPTH = 10_000;

    public static final int DEFAULT_CHECK_EVERY = 1_000;

    private static final WordValue UNNAMED = WordValue.of("-unnamed-");
    private static final int IDENTITY_BEFORE_FIRST_CIPHER = 2000;

    private final UnfinishedLine output;
    private final Context systemContext;

    private Context runtimeContext;
    private final int maximumDepth;
    private final StackCheck stackCheck;
    private int eventsBeingHandled;
    private static final String ESCAPE_NOTICE = "[ESC]\n";

    private static final long PAUSE_SLICE_MILLISECONDS = 50;

    private final Interruption interruption;
    private final int checkEvery;

    private final HostPorts ports;

    private BundledModules bundledModules = BundledModules.none();
    private final Construction construction;
    private final MakerSource makerSource;
    private final ErrorWording wording;
    private int lastCipherIdentity = IDENTITY_BEFORE_FIRST_CIPHER;
    private int stepsSinceLastCheck;

    private int framesOpen;

    private final Trace trace = new Trace();

    private final PolicyEnforcement policies;

    private final Postbox postbox = new Postbox();

    private final LeftOpen leftOpen = new LeftOpen();

    private int extensionsNumbered;

    private static final String EVENT_CALLBACK_IS = "callback";

    public Trace tracing() {
        return trace;
    }
    private long valuesWalked;

    private long nativesCalled;
    private long functionsCalled;

    public long nativesCalled() {
        return nativesCalled;
    }

    public long functionsCalled() {
        return functionsCalled;
    }

    public record OpenCall(String name, boolean isCalledByWord, DefinedFunctionValue function, Context locals) {

        public List<String> listSlotNames() {
            List<String> names = new ArrayList<>();
            function.parameters().forEach(parameter -> names.add(parameter.name()));
            names.addAll(function.localNames());
            return names;
        }
    }

    private record RunningFunction(PendingCall site, DefinedFunctionValue function, Context locals,
            List<Value> applied) {

        RunningFunction(PendingCall site, DefinedFunctionValue function, Context locals) {
            this(site, function, locals, List.of());
        }

        OpenCall describe() {
            return new OpenCall(site == null ? "" : site.nameInArgumentError(),
                    site != null && site.isCalledByWord(), function, locals);
        }
    }

    private final Deque<RunningFunction> functionsBeingRun = new ArrayDeque<>();
    private int portActionsBeingRun;

    private final SymbolTable symbols = new SymbolTable();

    private final Deque<Deque<Frame>> walksInProgress = new ArrayDeque<>();

    public Optional<String> reasonToStop() {
        return interruption.reasonToStop();
    }

    public int framesOpen() {
        return framesOpen;
    }

    public long valuesWalked() {
        return valuesWalked;
    }

    private final Map<UsageLimit, Long> limitsRecorded =
            new EnumMap<>(UsageLimit.class);

    Optional<Long> limitRecorded(UsageLimit limit) {
        return Optional.ofNullable(limitsRecorded.get(limit));
    }

    public void recordLimitAskedFor(UsageLimit limit, long value) {
        limitsRecorded.putIfAbsent(limit, value);
    }

    public List<OpenCall> callsInProgress() {
        return functionsBeingRun.stream().map(RunningFunction::describe).collect(Lists.snapshot());
    }

    private RunWatch watch;
    private final Deque<Catcher> catchersOpen = new ArrayDeque<>();

    public void watchWith(RunWatcher watcher) {
        this.watch = new RunWatch(this, watcher, interruption);
    }

    public boolean isWatched() {
        return watch != null;
    }

    public void holdIfWatched() {
        if (watch != null) {
            watch.hold(Optional.empty());
        }
    }

    public void tellWatcherOfHalt() {
        if (watch != null) {
            watch.beforeHalt();
        }
    }

    public boolean isHandlingEvent() {
        return eventsBeingHandled > 0;
    }

    public boolean handleEvent(BooleanSupplier handling) {
        eventsBeingHandled++;
        try {
            return handling.getAsBoolean();
        } finally {
            eventsBeingHandled--;
        }
    }

    public void tellWatcherWaitBegins() {
        if (watch != null) {
            watch.waitBegins();
        }
    }

    public void holdWaitIfWatched(boolean isAtRest) {
        if (watch != null) {
            watch.whileWaiting(isAtRest);
        }
    }

    public int countFunctionsOpen() {
        return functionsBeingRun.size();
    }

    public Context innermostFunctionsWords() {
        return functionsBeingRun.isEmpty() ? null : functionsBeingRun.peek().locals();
    }

    public void visitOpenBlocksInnermostFirst(Predicate<OpenBlock> goesOn) {
        Iterator<RunningFunction> functions = functionsBeingRun.iterator();
        RunningFunction next = functions.hasNext() ? functions.next() : null;
        for (Deque<Frame> walk : walksInProgress) {
            for (Frame frame : walk) {
                boolean isBody = next != null && next.locals() == frame.context
                        && (frame.functionBody || frame.appliedTo != null);
                if (!goesOn.test(new OpenBlock(frame.code, frame.findPositionReached(), frame.position,
                        isBody ? Optional.of(next.describe()) : Optional.empty()))) {
                    return;
                }
                if (isBody) {
                    next = functions.hasNext() ? functions.next() : null;
                }
            }
        }
    }

    public Value evaluateCatchingErrors(AnyBlockValue code, Context context) {
        if (watch == null) {
            return evaluateForgivingStrandedOperator(code, context);
        }
        catchersOpen.push(new Catcher(
                code.storage().isWrittenInScript() || isInnermostBlockWrittenInScript(), walksInProgress.size()));
        try {
            return evaluateForgivingStrandedOperator(code, context);
        } finally {
            catchersOpen.pop();
        }
    }

    private boolean isInnermostBlockWrittenInScript() {
        return !walksInProgress.isEmpty() && !walksInProgress.peek().isEmpty()
                && walksInProgress.peek().peek().code.storage().isWrittenInScript();
    }

    private boolean willErrorBeCaught() {
        for (Catcher catcher : catchersOpen) {
            if (catcher.isWrittenInScript() || !runsScriptsCode(catcher)) {
                return true;
            }
        }
        return false;
    }

    private boolean runsScriptsCode(Catcher catcher) {
        return walksInProgress.stream()
                .limit(walksInProgress.size() - catcher.walksOpenBefore())
                .flatMap(Deque::stream)
                .anyMatch(frame -> frame.code.storage().knowsItsSource());
    }

    public List<String> nameEveryCallOpenInnermostFirst() {
        return walksInProgress.isEmpty()
                ? List.of()
                : nameEveryCallOpen(walksInProgress.peek());
    }

    public Optional<Value> findCallRunningBelowInnermost() {
        List<Value> running = listCallsRunningInnermostFirst();
        return running.size() < 2 ? Optional.empty() : Optional.of(running.get(1));
    }

    private List<Value> listCallsRunningInnermostFirst() {
        List<Value> running = new ArrayList<>();
        if (walksInProgress.isEmpty()) {
            return running;
        }
        for (Deque<Frame> walk : listEveryWalkInnermostFirst(walksInProgress.peek())) {
            for (Frame open : walk) {
                if (open.callBeingMade != null && open.callBeingMade.isRunning()) {
                    running.add(withoutAskedRefinements(open.callBeingMade.callee()));
                }
            }
            if (isApplied(walk)) {
                findFunctionRunningIn(walk.peekLast().context).ifPresent(running::add);
            }
        }
        return running;
    }

    private Value withoutAskedRefinements(Value callee) {
        return callee instanceof NativeValue refined ? refined.withoutAskedRefinements() : callee;
    }

    private Optional<Value> findFunctionRunningIn(Context locals) {
        return findRunning(open -> open.locals() == locals).map(RunningFunction::function);
    }

    private Optional<RunningFunction> findRunning(Predicate<RunningFunction> wanted) {
        for (RunningFunction open : functionsBeingRun) {
            if (wanted.test(open)) {
                return Optional.of(open);
            }
        }
        return Optional.empty();
    }

    public Optional<StackedCall> findStackedCall(int offset) {
        int callsPassed = 0;
        for (Deque<Frame> walk : walksInProgress) {
            for (Frame open : walk) {
                if (open.callBeingMade != null && open.callBeingMade.findNameInBacktrace().isPresent()
                        && callsPassed++ == offset) {
                    return Optional.of(describeCall(open, open.callBeingMade));
                }
            }
            if (isApplied(walk) && callsPassed++ == offset) {
                return describeAppliedCall(walk.peekLast());
            }
        }
        return Optional.empty();
    }

    private StackedCall describeCall(Frame open, PendingCall call) {
        AnyBlockValue block = open.code.atIndex(call.startedAt());
        return findRunning(running -> running.site() == call && running.function() instanceof FunctionValue)
                .map(running -> StackedCall.withFrame(running.function(), block, running.locals()))
                .orElseGet(() -> StackedCall.withArguments(withoutAskedRefinements(call.callee()), block,
                        call.refinements(), call.listArgumentsInDeclaredOrder()));
    }

    private Optional<StackedCall> describeAppliedCall(Frame applying) {
        if (applying.appliedNative != null) {
            return Optional.of(applying.appliedNative);
        }
        return findRunning(running -> running.locals() == applying.context)
                .map(running -> StackedCall.withFrame(running.function(), applying.appliedTo, frameAsApplied(running)));
    }

    private Context frameAsApplied(RunningFunction running) {
        if (running.function() instanceof FunctionValue) {
            return running.locals();
        }
        Context asApplied = running.function().makeFreshCallFrame();
        bindArgumentsPositionally(asApplied, running.function(), running.applied());
        return asApplied;
    }

    private static boolean isApplied(Deque<Frame> walk) {
        return !walk.isEmpty() && walk.peekLast().appliedTo != null;
    }

    private static final String APPLIED_FUNCTION = "-apply-";
    private static final CallSite APPLY = () -> APPLIED_FUNCTION;
    private static final CallSite CATCH = () -> "catch";

    private List<String> nameEveryCallOpen(Deque<Frame> innermostWalk) {
        List<String> named = new ArrayList<>();
        for (Deque<Frame> walk : listEveryWalkInnermostFirst(innermostWalk)) {
            for (Frame open : walk) {
                if (open.callBeingMade != null) {
                    open.callBeingMade.findNameInBacktrace().ifPresent(named::add);
                }
            }
            if (isApplied(walk)) {
                named.add(APPLIED_FUNCTION);
            }
        }
        return named;
    }

    public void traceError(ErrorValue error) {
        if (trace.isOn()) {
            trace.showError(error, countCallsOpen());
        }
    }

    public int countCallsOpen() {
        return walksInProgress.isEmpty() ? 0 : nameEveryCallOpen(walksInProgress.peek()).size();
    }

    public int countCallsOpenOutside(int blocksInside) {
        int callsOpen = 0;
        int blocksPassed = 0;
        for (Deque<Frame> walk : walksInProgress) {
            for (Frame open : walk) {
                if (blocksPassed > blocksInside && open.callBeingMade != null
                        && open.callBeingMade.findNameInBacktrace().isPresent()) {
                    callsOpen++;
                }
                blocksPassed++;
            }
            if (isApplied(walk) && blocksPassed > blocksInside) {
                callsOpen++;
            }
        }
        return callsOpen;
    }

    private List<Deque<Frame>> listEveryWalkInnermostFirst(Deque<Frame> innermostWalk) {
        List<Deque<Frame>> walks = new ArrayList<>();
        walks.add(innermostWalk);
        walksInProgress.stream()
                .filter(enclosing -> enclosing != innermostWalk)
                .forEach(walks::add);
        return walks;
    }

    public Evaluator(Context systemContext, OutputPort output) {
        this(systemContext, HostPorts.none(), output);
    }

    public Evaluator(Context systemContext, HostPorts ports, OutputPort output) {
        this(systemContext, ports, Construction.refused(), MakerSource.none(), output,
                DEFAULT_MAXIMUM_DEPTH, Interruption.never(), DEFAULT_CHECK_EVERY);
    }

    public Evaluator(
            Context systemContext,
            HostPorts ports,
            Construction construction,
            MakerSource makerSource,
            OutputPort output,
            int maximumDepth,
            Interruption interruption,
            int checkEvery) {
        this.systemContext = systemContext;
        this.ports = ports;
        this.policies = new PolicyEnforcement(this);
        this.construction = construction;
        this.makerSource = makerSource;
        this.wording = new ErrorWording(systemContext);
        this.output = new UnfinishedLine(output);
        this.maximumDepth = maximumDepth;
        this.stackCheck = new StackCheck(ports.machine());
        this.interruption = interruption;
        this.checkEvery = checkEvery;
    }

    private OutputPort alsoWritingTo;

    public OutputPort findOutput() {
        return alsoWritingTo == null ? output : new EchoedOutput(output, alsoWritingTo);
    }

    public String readUnfinishedLine() {
        return output.read();
    }

    public void alsoWriteTo(OutputPort second) {
        this.alsoWritingTo = second;
    }

    public void stopEchoing() {
        this.alsoWritingTo = null;
    }

    public HostPorts ports() {
        return ports;
    }

    public void installHostsHttpActor() {
        ports.http().ifPresent(port -> {
            for (String scheme : List.of("http", "https")) {
                findSchemeNamed(scheme).orElseThrow(() -> new IllegalStateException(
                                "the " + scheme + " scheme is not registered yet"))
                        .context().ownSlotFor("actor")
                        .setBeneathAnyProtection(new HttpSchemeActor(scheme, port));
            }
        });
    }

    public void installHostsWebSocketActors(WebSocketPort sockets, GrantedServices granted) {
        for (String scheme : List.of("ws", "wss")) {
            findSchemeNamed(scheme).orElseThrow().context().ownSlotFor("actor")
                    .setBeneathAnyProtection(new WebSocketSchemeActor(sockets, granted));
        }
    }

    private Optional<ObjectValue> findSchemeNamed(String name) {
        if (!systemContext.contains("system")) {
            return Optional.empty();
        }
        Value definition = systemContext.findSlotFor("system").value()
                .readFieldValue("schemes").readFieldValue(name);
        return definition instanceof ObjectValue found
                ? Optional.of(found)
                : Optional.empty();
    }

    public BundledModules bundledModules() {
        return bundledModules;
    }

    public void useBundledModules(BundledModules bundled) {
        this.bundledModules = bundled;
    }

    public Construction construction() {
        return construction;
    }

    public Maker makeMakerIn(Context where) {
        return makerSource.makeMakerFor(this, where);
    }

    public int nextCipherIdentity() {
        return ++lastCipherIdentity;
    }

    private final CompressionMethods compressionMethods = new CompressionMethods();

    public CompressionMethods compressionMethods() {
        return compressionMethods;
    }

    public Value askActor(ObjectValue actor, ActionSentToPort sent) {
        String named = sent.action().nativeName();
        Value function = actor.context().holds(named)
                ? actor.context().ownSlotFor(named).value()
                : NoneValue.none();
        if (!(function instanceof DefinedFunctionValue able)) {
            throw Raised.of(EvaluationFailure.NO_PORT_ACTION, SetWordValue.of(named));
        }
        portActionsBeingRun++;
        try {
            return applyFunction(able, sent.layOut(able));
        } finally {
            portActionsBeingRun--;
        }
    }

    boolean isInPortAction() {
        return portActionsBeingRun > 0;
    }

    public Value readSimpleValue(Value given, Context where) {
        if (given instanceof AnyWordValue word && word.looksUpItsDeclaration()) {
            return wordValueIn(word, where);
        }
        if (given instanceof AnyBlockValue path && path.looksUpItsDeclaration()) {
            return pathValueIn(path, where);
        }
        return given;
    }

    public List<Value> reduceLeavingSetWords(AnyBlockValue block) {
        List<Value> results = new ArrayList<>();
        AnyBlockValue at = block;
        while (!at.atTail()) {
            Value here = at.pickFirst();
            if (here instanceof SetWordValue || here instanceof SetPathValue) {
                results.add(here);
                at = at.atIndex(at.index() + 1);
                if (at.atTail()) {
                    break;
                }
            }
            Step step = evaluateNextOrRaise(at, systemContext());
            if (step.metEndMarker()) {
                break;
            }
            results.add(step.value());
            at = at.atIndex(step.nextIndex());
        }
        return results;
    }

    public void setSystemState(String field, Value value) {
        if (systemContext.readValueAt("system", "state") instanceof ObjectValue(Context state)) {
            state.register(field, value);
        }
    }

    public void setSystemOption(String field, Value value) {
        if (systemContext.readValueAt("system", "options") instanceof ObjectValue(Context options)) {
            options.register(field, value);
        }
    }

    public Outcome applyAsHostApplies(String systemFunction) {
        try {
            return new Outcome.Completed(runUnsignalled(() -> applyFunction(
                    systemContext.findSystemFunctionNamed(systemFunction), List.of())));
        } catch (Raised raised) {
            return new Outcome.Raised(raised.error());
        }
    }

    public LeftOpen leftOpen() {
        return leftOpen;
    }

    public boolean closePortOrLeaveIt(PortValue port) {
        try {
            runUnsignalled(() -> applyFunction(
                    systemContext.findSystemFunctionNamed("close"), List.of(port)));
            return true;
        } catch (Raised | QuitRequested | HaltRequested | Stopped wouldNotClose) {
            return false;
        }
    }

    public ErrorValue withCallLocation(ErrorValue error) {
        if (walksInProgress.isEmpty()) {
            return speakHere(error);
        }
        return sayWhereItCameFrom(new Raised(error), walksInProgress.peek()).error();
    }

    public ErrorValue speakHere(ErrorValue error) {
        return error.wording().equals(wording) ? error : error.speakWith(wording);
    }

    public Value applyFunction(Value callee, List<Value> arguments) {
        return applyFunction(callee, arguments, null);
    }

    public Value applyFromBlock(Value callee, List<Value> arguments, AnyBlockValue given) {
        return applyFunction(callee, arguments, given);
    }

    private Value applyFunction(Value callee, List<Value> arguments, AnyBlockValue given) {
        return switch (callee) {
            case DefinedFunctionValue function -> {
                checkArgumentTypes(function.parameters(), arguments, APPLY);
                yield runFunction(function, arguments, given);
            }
            case NativeValue built when given != null -> {
                checkArgumentTypes(built.parameters(), built.askedRefinements(), arguments, APPLY,
                        EVERY_ARGUMENT_IS_CHECKED);
                yield runWithin(given, StackedCall.withArguments(withoutAskedRefinements(built), given,
                        List.copyOf(built.askedRefinements()), arguments), () -> runNative(built, arguments, systemContext));
            }
            case NativeValue built ->
                    runNative(built, fillMissingArguments(built, arguments), systemContext);
            case OperatorValue operator when given != null
                    && operator.underlying() instanceof NativeValue built -> {
                checkArgumentTypes(built.parameters(), built.askedRefinements(), arguments, APPLY,
                        EVERY_ARGUMENT_IS_CHECKED);
                yield runWithin(given, StackedCall.withArguments(operator, given, List.of(), arguments),
                        () -> invokeUnderlying(operator, arguments, systemContext));
            }
            case OperatorValue operator -> invokeUnderlying(operator, arguments, systemContext);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, callee);
        };
    }

    public Value applyUnchecked(Value callee, List<Value> arguments) {
        return callee instanceof DefinedFunctionValue function
                ? runFunction(function, arguments, null)
                : applyFunction(callee, arguments);
    }

    public Value applyToRaised(Value handler, Value failure) {
        CallbackArgument.findParameterRefusing(failure, 0, handler).ifPresent(parameter -> {
            throw new Raised(ErrorValue.of(
                    EvaluationFailure.EXPECT_ARG.category(),
                    EvaluationFailure.EXPECT_ARG.errorId(),
                    EvaluationFailure.EXPECT_ARG.description(),
                    handler.datatype(), parameter, failure.datatype()));
        });
        return applyUnchecked(handler, List.of(failure));
    }

    private List<Value> fillMissingArguments(NativeValue built, List<Value> arguments) {
        long wanted = built.parameters().stream()
                .filter(parameter -> parameter.consumesArgument()
                        && isGranted(parameter, built.askedRefinements()))
                .count();
        if (arguments.size() >= wanted) {
            return arguments;
        }
        List<Value> filled = new ArrayList<>(arguments);
        while (filled.size() < wanted) {
            filled.add(NoneValue.none());
        }
        return filled;
    }

    private Value runFunction(DefinedFunctionValue function, List<Value> arguments, AnyBlockValue given) {
        Context locals = function.makeFreshCallFrame();
        bindArgumentsPositionally(locals, function, arguments);
        AnyBlockValue running = findBodyThisCallRuns(function, locals);
        lendFrameToFunction(function, locals);
        functionsBeingRun.push(new RunningFunction(null, function, locals, arguments));
        try {
            return walk(running, locals, 1, null, given == null ? running : given);
        } catch (ReturnSignal returned) {
            return returned.value();
        } finally {
            handBackFrameTakenOverBy(functionsBeingRun.pop());
        }
    }

    private Value runWithin(AnyBlockValue given, StackedCall applied, Supplier<Value> call) {
        Deque<Frame> frames = new ArrayDeque<>();
        Frame applying = new Frame(given, systemContext, 1);
        applying.appliedTo = given;
        applying.appliedNative = applied;
        frames.push(applying);
        int walksOpenBefore = walksInProgress.size();
        openWalk(frames);
        try {
            return call.get();
        } catch (Raised raised) {
            throw tellWatcher(raised, sayWhereItCameFrom(raised, frames));
        } finally {
            closeWalksDownTo(walksOpenBefore);
        }
    }

    public Value applyToCaught(Value handler, Value caught, Value carriedName) {
        if (!(handler instanceof DefinedFunctionValue function)) {
            return applyFunction(handler, List.of(caught, carriedName));
        }
        List<Value> valueAndName = List.of(caught, carriedName);
        checkArgumentTypes(function.parameters(), valueAndName, CATCH);
        return applyFunction(handler, valueAndName);
    }

    public Context systemContext() {
        return systemContext;
    }

    public PolicyEnforcement policies() {
        return policies;
    }

    public Postbox postbox() {
        return postbox;
    }

    public int numberNextExtension() {
        return ++extensionsNumbered;
    }

    public void deliverWhatWasPosted() {
        postbox.deliverEachEvent(posted -> {
            posted.beforeQueueing().run();
            EventCatalogue.findTypeIndexOf(posted.eventType())
                    .ifPresent(type -> queueOnSystemPort(carrying(
                            new EventValue(type, Set.of(), EventValue.Model.PORT, 0, posted.port()), posted)));
        });
        postbox.deliverEachCallback(callback -> EventCatalogue.findTypeIndexOf(EVENT_CALLBACK_IS)
                .ifPresent(type -> queueOnSystemPort(new EventValue(type, Set.of(),
                        EventValue.Model.CALLBACK, 0, JavaObjectValue.of(callback)))));
    }

    private static EventValue carrying(EventValue event, Postbox.PortEvent posted) {
        return posted.carried().map(event::withCarried).orElse(event);
    }

    public void queueOnSystemPort(EventValue event) {
        if (findHostPort("system") instanceof PortValue queue) {
            queue.findEventQueue().ifPresent(onIt -> onIt.storage().insertAt(onIt.storage().length() + 1, event));
        }
    }

    public SymbolTable symbols() {
        return symbols;
    }

    public TranscodeResult read(String source) {
        return read(source, Optional.empty());
    }

    public TranscodeResult read(String source, Optional<SourceOrigin> origin) {
        TranscodeResult read = Transcoder.transcode(source, construction, origin);
        read.values().ifPresent(values -> symbols.internWhatWasRead(values.remaining()));
        return read;
    }

    public Value evaluateSource(String source) {
        return evaluateSource(source, Optional.empty());
    }

    public Value evaluateSource(String source, Optional<SourceOrigin> origin) {
        TranscodeResult read = read(source, origin);
        if (!read.succeeded()) {
            throw new Raised(read.error().orElseThrow());
        }
        AnyBlockValue code = read.values().orElseThrow();
        code.markLoadedByRunningCode();
        return walk(bindIntoUserContext(code), findUserContext(), 1);
    }

    public AnyBlockValue bindIntoUserContext(AnyBlockValue code) {
        return Binder.bindAndDefine(code, findUserContext(), systemContext);
    }

    public Context findUserContext() {
        if (systemContext.readValueAt("system", "contexts", "user") instanceof ObjectValue(Context user)) {
            return user;
        }
        return runtimeContext == null ? systemContext : runtimeContext;
    }

    public void putRuntimeWordsIn(Context context) {
        this.runtimeContext = context;
    }

    public Outcome evaluate(AnyBlockValue code, Context context) {
        try {
            return new Outcome.Completed(runUnsignalled(() -> walk(code, context, 1)));
        } catch (Raised raised) {
            return new Outcome.Raised(raised.error());
        }
    }

    private static Value runUnsignalled(Supplier<Value> walking) {
        try {
            return walking.get();
        } catch (ThrownSignal thrown) {
            throw new Raised(ErrorValue.of(ErrorCategory.THROW, "throw",
                    "a throw that nothing caught",
                    thrown.value(),
                    thrown.name().<Value>map(WordValue::of).orElseGet(NoneValue::none),
                    NoneValue.none()));
        } catch (LoopSignal stopped) {
            throw new Raised(ErrorValue.of(ErrorCategory.THROW, "break",
                    "a break outside a loop"));
        } catch (ContinueSignal skipped) {
            throw new Raised(ErrorValue.of(ErrorCategory.THROW, "continue",
                    "a continue outside a loop"));
        } catch (ReturnSignal returned) {
            throw new Raised(ErrorValue.of(ErrorCategory.THROW, "return",
                    "a return outside a function",
                    returned.value() instanceof UnsetValue
                            ? NoneValue.none()
                            : returned.value()));
        }
    }

    public Value evaluateOrRaise(AnyBlockValue code, Context context) {
        return walk(code, context, 1, null);
    }

    public ObjectValue makeFreshObjectWithin(Context enclosing) {
        ObjectValue built = new ObjectValue(Context.makeChildOf(enclosing));
        built.context().pointItsOwnSelfAt(built);
        return built;
    }

    public ObjectValue evaluateInto(ObjectValue built, AnyBlockValue body) {
        return evaluateInto(built, body, Binder.ALL_WAY_DOWN);
    }

    public ObjectValue evaluateInto(ObjectValue built, AnyBlockValue body, boolean bindsNested) {
        Context fields = built.context();
        body.setWordsFromHere().forEach(fields::refuseFieldSpeltLikeItsOwnSelf);
        fields.registerMissing(body.setWordsFromHere());
        if (bindsNested) {
            Binder.bindEachInPlace(body, fields, fields.listNamesItBinds());
        } else {
            Binder.bindWordsTargetHolds(body, fields, Binder.TOP_LEVEL_ONLY);
        }
        evaluateOrRaise(body, fields);
        return built;
    }

    public List<Value> evaluateEachOrRaise(AnyBlockValue code, Context context) {
        List<Value> results = new ArrayList<>();
        walk(code, context, 1,
                (produced, startedAt, stoppedBefore) -> results.add(produced));
        return results;
    }

    public AnyBlockValue evaluateEachKeepingLineShape(
            AnyBlockValue code, Context context) {

        BlockStorage built = new BlockStorage();
        walk(code, context, 1, (produced, startedAt, stoppedBefore) -> {
            built.append(produced);
            if (isItemAsWritten(code, startedAt, stoppedBefore)) {
                built.setLineBreakAt(built.length(),
                        code.storage().breaksLineAt(startedAt));
            }
            return true;
        });
        return BlockValue.wrapStorage(built);
    }

    private static boolean isItemAsWritten(
            AnyBlockValue code, int startedAt, int stoppedBefore) {

        return stoppedBefore == startedAt + 1
                && startedAt >= 1
                && startedAt <= code.storageLength()
                && !WORKS_SOMETHING_OUT.contains(
                        code.storage().at(startedAt).datatype());
    }

    private static final Set<Datatype> WORKS_SOMETHING_OUT =
            TypesetValue.ANY_PATH.membersAnd(
                    WordValue.TYPE, SetWordValue.TYPE, GetWordValue.TYPE,
                    LitWordValue.TYPE, ParenValue.TYPE,
                    FunctionValue.TYPE, ClosureValue.TYPE, NativeValue.TYPE,
                    ActionValue.TYPE, OperatorValue.TYPE, CommandValue.TYPE);

    public Value evaluateUntilOrRaise(
            AnyBlockValue code, Context context, Predicate<Value> stopsHere) {
        List<Value> stopped = new ArrayList<>(1);
        Value last = walk(code, context, 1, (produced, startedAt, stoppedBefore) -> {
            if (stopsHere.test(produced)) {
                stopped.add(produced);
                return false;
            }
            return true;
        });
        return stopped.isEmpty() ? last : stopped.get(0);
    }

    public record Step(Value value, int nextIndex, boolean metEndMarker) {

        Step(Value value, int nextIndex) {
            this(value, nextIndex, false);
        }
    }

    public Step evaluateNextOrRaise(AnyBlockValue code, Context context) {
        if (code.atTail()) {
            return new Step(UnsetValue.unset(), code.index());
        }
        if (code.storage().at(code.index()) instanceof EndValue) {
            return new Step(UnsetValue.unset(), code.storageLength() + 1, true);
        }
        Frame frame = new Frame(code, context, 1);
        Deque<Frame> frames = new ArrayDeque<>();
        frames.push(frame);
        frame.sink = (produced, startedAt, stoppedBefore) -> false;
        frame.forgivesStrandedOperator = true;
        int walksOpenBefore = walksInProgress.size();
        openWalk(frames);
        Value produced;
        try {
            produced = walkFrames(frames);
        } finally {
            closeWalksDownTo(walksOpenBefore);
        }
        return new Step(produced, frame.position);
    }

    private Value walk(AnyBlockValue code, Context context, int depth) {
        return walk(code, context, depth, null);
    }

    private void stopIfAsked() {
        stepsSinceLastCheck++;
        valuesWalked++;
        if (stepsSinceLastCheck < checkEvery) {
            return;
        }
        stepsSinceLastCheck = 0;
        haltIfRunIsOver();
        if (interruption.isPastMemoryCeiling()) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
    }

    public void waitUntil(BooleanSupplier finished) {
        while (!finished.getAsBoolean()) {
            stopIfRunHasBeenStopped();
            letTimePass(PAUSE_SLICE_MILLISECONDS);
        }
    }

    private void letTimePass(long milliseconds) {
        try {
            if (!ports().pause().pauseFor(milliseconds)) {
                throw new HaltRequested();
            }
        } catch (FilePort.Denied refused) {
            throw refused.raise();
        }
    }

    public void stopIfRunHasBeenStopped() {
        if (takeEscape()) {
            findOutput().writeError(ESCAPE_NOTICE);
            throw new HaltRequested();
        }
        throwIfStopped();
    }

    public void haltIfRunIsOver() {
        if (interruption.takeEscape()) {
            throw new HaltRequested();
        }
        throwIfStopped();
    }

    private void throwIfStopped() {
        reasonToStop().ifPresent(reason -> {
            throw new Stopped(reason);
        });
    }

    public boolean takeEscape() {
        return interruption.takeEscape();
    }

    private void unwindToFunction(Deque<Frame> frames, ReturnSignal returning) {
        while (!frames.isEmpty() && !frames.peek().functionBody) {
            frames.pop();
        }
        if (frames.isEmpty()) {
            throw returning;
        }
        Frame body = frames.peek();
        body.lastResult = returning.value();
        body.stopped = true;
    }

    @FunctionalInterface
    private interface ResultSink {
        boolean accept(Value produced, int startedAt, int stoppedBefore);
    }

    private Value walk(AnyBlockValue code, Context context, int depth, ResultSink sink) {
        return walk(code, context, depth, sink, ORDINARY_BLOCK);
    }

    private static final AnyBlockValue ORDINARY_BLOCK = null;

    private Value walk(AnyBlockValue code, Context context, int depth, ResultSink sink,
                       AnyBlockValue appliedTo) {
        return walk(code, context, depth, sink, appliedTo,
                sink == null ? REFUSES_STRANDED_OPERATOR : FORGIVES_STRANDED_OPERATOR);
    }

    private static final boolean REFUSES_STRANDED_OPERATOR = false;

    private static final boolean FORGIVES_STRANDED_OPERATOR = true;

    public Value evaluateForgivingStrandedOperator(AnyBlockValue code, Context context) {
        return walk(code, context, 1, null, ORDINARY_BLOCK, FORGIVES_STRANDED_OPERATOR);
    }

    private Value walk(AnyBlockValue code, Context context, int depth, ResultSink sink,
                       AnyBlockValue appliedTo, boolean forgivesStrandedOperator) {
        Deque<Frame> frames = new ArrayDeque<>();
        Frame root = new Frame(code, context, depth);
        root.sink = sink;
        root.appliedTo = appliedTo;
        root.forgivesStrandedOperator = forgivesStrandedOperator;
        frames.push(root);
        int callsOpenBeforeWalk = functionsBeingRun.size();
        int walksOpenBefore = walksInProgress.size();
        openWalk(frames);
        try {
            return walkFrames(frames);
        } finally {
            closeWalksDownTo(walksOpenBefore);
            while (functionsBeingRun.size() > callsOpenBeforeWalk) {
                handBackFrameTakenOverBy(functionsBeingRun.pop());
            }
        }
    }

    private void openWalk(Deque<Frame> frames) {
        stackCheck.refuseIfFull(walksInProgress.size() + 1);
        walksInProgress.push(frames);
    }

    private void closeWalksDownTo(int walksOpen) {
        while (walksInProgress.size() > walksOpen) {
            walksInProgress.pop();
        }
    }

    private static void refuseStrandedOperator(Frame frame) {
        if (frame.ranStrandedOperator && !frame.forgivesStrandedOperator) {
            throw Raised.of(EvaluationFailure.MISSING_ARG);
        }
    }

    private Value walkFrames(Deque<Frame> frames) {
        try {
            return walkFramesUntilDone(frames);
        } catch (OutOfMemoryError exhausted) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
    }

    private Value walkFramesUntilDone(Deque<Frame> frames) {
        while (true) {
            try {
                stopIfAsked();
                Frame frame = frames.peek();
                if (frame.expressionStartedAt < 0) {
                    frame.expressionStartedAt = frame.position;
                }

                if (frame.stopped || frame.atEnd()) {
                    if (!frame.stopped && frame.pending != null) {
                        PendingCall gathering = frame.pending;
                        if (gathering.takesNextValueAsWritten()) {
                            deliver(frame, UnsetValue.unset(), frames);
                            continue;
                        }
                        throw Raised.of(EvaluationFailure.NO_ARG,
                                WordValue.of(gathering.nameInArgumentError()),
                                gathering.describeArgumentStillWanted());
                    }
                    if (!frame.stopped) {
                        refuseStrandedOperator(frame);
                    }
                    Value finished = !frame.stopped && frame.standsOnEndMarker()
                            ? answerAtEndMarker(frame)
                            : frame.lastResult;
                    if (frame.functionBody && !functionsBeingRun.isEmpty()) {
                        handBackFrameTakenOverBy(functionsBeingRun.pop());
                    }
                    frames.pop();
                    framesOpen = frames.size();
                    if (frames.isEmpty()) {
                        return finished;
                    }
                    if (frame.functionBody && trace.isOn()) {
                        trace.showResult(frames.peek().callBeingMade, finished, countCallsOpen());
                    }
                    frames.peek().callBeingMade = null;
                    deliver(frames.peek(), finished, frames);
                    continue;
                }

                PendingCall gathering = frame.pending;
                if (gathering != null && gathering.wantsUnevaluated(frame.current())) {
                    Value unevaluated = frame.current();
                    frame.advance();
                    deliverAsWritten(frame, unevaluated, frames);
                    continue;
                }

                if (takeOneStep(frame, frames) instanceof StepOutcome.Produced(Value value)) {
                    deliver(frame, value, frames);
                }
            } catch (ReturnSignal returning) {
                unwindToFunction(frames, returning);
            } catch (Raised raised) {
                throw tellWatcher(raised, sayWhereItCameFrom(raised, frames));
            }
        }
    }

    private Raised tellWatcher(Raised asItCame, Raised located) {
        if (watch != null) {
            watch.errorRaised(asItCame.error(), located.error(), willErrorBeCaught());
        }
        return located;
    }

    private static Value answerAtEndMarker(Frame frame) {
        if (frame.sink != null) {
            return frame.lastResult;
        }
        if (frame.forgivesStrandedOperator) {
            return NoneValue.none();
        }
        throw Raised.of(EvaluationFailure.MISSING_ARG);
    }

    private Raised sayWhereItCameFrom(Raised escaping, Deque<Frame> frames) {
        Raised raised = speakHere(escaping);
        if (raised.error().whereChain().isPresent()) {
            return raised;
        }
        List<Value> chain = nameEveryCallOpen(frames).stream()
                .<Value>map(WordValue::of).collect(Lists.snapshot());
        ErrorValue said = raised.error();
        trace.showError(said, chain.size());
        if (said.near().isEmpty()) {
            said = findInnermostCall(frames).map(said::placeNear).orElse(said);
        }
        if (!chain.isEmpty()) {
            said = said.traceThrough(BlockValue.of(chain));
        }
        return said == raised.error() ? raised : new Raised(said);
    }

    private Raised speakHere(Raised escaping) {
        ErrorValue spoken = speakHere(escaping.error());
        return spoken == escaping.error() ? escaping : new Raised(spoken);
    }

    private Optional<Value> findInnermostCall(Deque<Frame> frames) {
        for (Deque<Frame> walk : listEveryWalkInnermostFirst(frames)) {
            for (Frame open : walk) {
                PendingCall running = open.callBeingMade;
                if (running != null && running.startedAt() >= 0) {
                    return Optional.of(open.code.atIndex(running.startedAt()).asBlock());
                }
            }
            if (isApplied(walk)) {
                return Optional.of(walk.peekLast().appliedTo.asBlock());
            }
        }
        return Optional.empty();
    }

    private void push(Deque<Frame> frames, AnyBlockValue code, Context context) {
        push(frames, code, context, null);
    }

    private void push(
            Deque<Frame> frames, AnyBlockValue code, Context context, DefinedFunctionValue being) {
        Frame parent = frames.peek();
        if (parent.depth >= maximumDepth) {
            throw Raised.of(EvaluationFailure.STACK_OVERFLOW);
        }
        Frame pushed = new Frame(code, context, parent.depth + 1);
        pushed.functionBody = being != null;
        frames.push(pushed);
        framesOpen = frames.size();
        if (being != null) {
            functionsCalled++;
            lendFrameToFunction(being, context);
            functionsBeingRun.push(new RunningFunction(parent.callBeingMade, being, context));
        }
    }

    private Context findFrameThisCallTakesOverFrom(DefinedFunctionValue function) {
        for (RunningFunction open : functionsBeingRun) {
            if (open.function() == function) {
                return open.locals();
            }
        }
        return function.declaredWords();
    }

    private void lendFrameToFunction(DefinedFunctionValue being, Context locals) {
        if (being instanceof FunctionValue) {
            findFrameThisCallTakesOverFrom(being).giveWayTo(locals);
        }
    }

    private void handBackFrameTakenOverBy(RunningFunction ending) {
        if (ending.function() instanceof ClosureValue) {
            return;
        }
        ending.locals().giveWayTo(null);
        findFrameThisCallTakesOverFrom(ending.function()).giveWayTo(null);
    }

    private static AnyBlockValue findBodyThisCallRuns(
            DefinedFunctionValue function, Context locals) {

        return switch (function) {
            case ClosureValue closure -> Binder.rebindWhatNamedFunction(
                    closure.body(), closure.declaredWords(), locals);
            case FunctionValue plain -> plain.body();
        };
    }

    private StepOutcome takeOneStep(Frame frame, Deque<Frame> frames) {
        Value input = frame.current();
        frame.startedThisValueAt = frame.position;
        frame.callBeingMade = null;
        if (watch != null) {
            watch.beforeValue(frame.code.storage(), frame.position);
        }
        if (trace.isOn()) {
            trace.showValue(frame.position, input, countCallsOpen());
        }
        frame.advance();

        return switch (input) {
            case WordValue word -> evaluateWord(frame, frames, word);
            case GetWordValue word -> StepOutcome.of(evaluateGetWord(word));
            case LitWordValue quoted -> StepOutcome.of(quoted.asWord());
            case SetWordValue assigning -> evaluateSetWord(frame, assigning);
            case LitPathValue quoted -> StepOutcome.of(quoted.asPath());
            case ParenValue paren -> {
                push(frames, paren.asBlock(), frame.context);
                yield StepOutcome.waiting();
            }
            case GetPathValue path -> StepOutcome.of(select(path.asPath(), path, frame.context).value());
            case PathValue path -> evaluatePath(frame, frames, path);
            case SetPathValue path -> evaluateSetPath(frame, path);
            case ErrorValue raised -> throw new Raised(raised);
            case OperatorValue operator -> evaluateOperator(frame, operator, UNNAMED);
            default -> input instanceof AnyFunctionValue
                    ? startCall(frame, frames, input, null)
                    : StepOutcome.of(input);
        };
    }

    private void deliver(Frame frame, Value produced, Deque<Frame> frames) {
        Value carrying = produced;
        while (carrying != null && !startInfixCallIfOperatorFollows(frame, carrying)) {
            carrying = feedWaitingCall(frame, carrying, frames);
        }
    }

    private void deliverAsWritten(Frame frame, Value written, Deque<Frame> frames) {
        Value result = feedWaitingCall(frame, written, frames);
        if (result != null) {
            deliver(frame, result, frames);
        }
    }

    private boolean startInfixCallIfOperatorFollows(Frame frame, Value left) {
        PendingCall waiting = frame.pending;
        if (waiting != null && waiting.isInfix()) {
            return false;
        }
        if (frame.atEnd() || !(frame.current() instanceof WordValue word)) {
            return false;
        }
        OperatorValue operator = findOperatorAt(word);
        if (operator == null) {
            return false;
        }
        int wroteOperatorAt = frame.position;
        if (trace.isOn()) {
            trace.showValue(wroteOperatorAt, word, countCallsOpen());
        }
        frame.advance();
        PendingCall infix = PendingCall.makeInfix(operator, left);
        infix.startAt(wroteOperatorAt, word);
        frame.pushCall(infix);
        return true;
    }

    private Value feedWaitingCall(Frame frame, Value arriving, Deque<Frame> frames) {
        PendingCall waiting = frame.pending;
        if (waiting == null) {
            finishExpression(frame, arriving);
            return null;
        }
        requireParameterAccepts(waiting, arriving);
        waiting.accept(arriving);
        if (!waiting.isSatisfied()) {
            return null;
        }
        frame.pending = waiting.previous();
        frame.callBeingMade = waiting;
        StepOutcome outcome = invoke(frame, waiting, frames);
        if (outcome instanceof StepOutcome.Produced(Value result)) {
            frame.callBeingMade = null;
            return result;
        }
        return null;
    }

    private static void finishExpression(Frame frame, Value result) {
        frame.lastResult = result;
        int startedAt = frame.expressionStartedAt;
        frame.expressionStartedAt = -1;
        if (frame.sink != null && !frame.sink.accept(result, startedAt, frame.position)) {
            frame.stopped = true;
        }
    }

    private void requireParameterAccepts(PendingCall waiting, Value arriving) {
        Parameter parameter = waiting.findParameterBeingFilled();
        if (parameter != null && isGranted(parameter, waiting.refinements())) {
            refuseUnlessAccepted(parameter, arriving, waiting);
        }
    }

    private OperatorValue findOperatorAt(WordValue word) {
        ContextSlot slot = word.findBoundSlotOrNone();
        return slot != null && slot.value() instanceof OperatorValue operator ? operator : null;
    }

    private StepOutcome evaluateWord(
            Frame frame, Deque<Frame> frames, AnyWordValue word) {
        ContextSlot slot = resolve(word);
        Value bound = slot.value();
        if (bound instanceof UnsetValue) {
            throw Raised.wordHasNoValue(word);
        }
        if (bound instanceof OperatorValue operator) {
            return evaluateOperator(frame, operator, word);
        }
        if (!(bound instanceof AnyFunctionValue)) {
            return StepOutcome.of(bound);
        }
        return startCall(frame, frames, bound, word);
    }

    private StepOutcome evaluateOperator(Frame frame, OperatorValue operator, AnyWordValue word) {
        if (frame.startedThisValueAt <= 1) {
            throw Raised.of(EvaluationFailure.NO_OP_ARG, word);
        }
        startInfixCallWithNoneOnLeft(frame, operator, word);
        return StepOutcome.waiting();
    }

    private void startInfixCallWithNoneOnLeft(Frame frame, OperatorValue operator, AnyWordValue word) {
        if (frame.hasOnlyAssignmentsPending()) {
            frame.ranStrandedOperator = true;
        }
        if (frame.pending != null && frame.pending.isPrefixCall()) {
            frame.pending.loseLastFrameWord();
        }
        PendingCall infix = PendingCall.makeInfix(operator, NoneValue.none());
        infix.startAt(frame.startedThisValueAt, word);
        frame.pushCall(infix);
    }

    private Value evaluateGetWord(AnyWordValue word) {
        return resolve(word).value();
    }

    private StepOutcome evaluateSetWord(Frame frame, AnyWordValue word) {
        ContextSlot slot = word.findBoundSlot();
        if (frame.atEnd()) {
            throw Raised.of(EvaluationFailure.NEED_VALUE, word);
        }
        if (slot.isItsContextsOwnSelf()) {
            throw Raised.of(EvaluationFailure.SELF_PROTECTED);
        }
        frame.pushCall(PendingCall.makeAssignment(slot));
        return StepOutcome.waiting();
    }

    private boolean resultOfApplyIsCalled;

    public void callResultAsDoWould(Value given) {
        resultOfApplyIsCalled = asksForReEvaluation(given);
    }

    private boolean willCallResult(NativeValue built, List<Value> arguments) {
        boolean calledByApply = resultOfApplyIsCalled;
        resultOfApplyIsCalled = false;
        return calledByApply
                || built.canReevaluateResult() && !arguments.isEmpty()
                        && asksForReEvaluation(Lists.first(arguments));
    }

    private static boolean asksForReEvaluation(Value argument) {
        return switch (argument) {
            case AnyWordValue word -> word.looksUpItsDeclaration();
            case AnyBlockValue path -> path instanceof PathValue;
            default -> argument instanceof AnyFunctionValue;
        };
    }

    public Value wordValueIn(AnyWordValue word, Context context) {
        return resolve(word.isBound() ? word : word.bindTo(context)).value();
    }

    public Value pathValueIn(AnyBlockValue path, Context context) {
        return select(path.asPath(), path, context).value();
    }

    private ContextSlot resolve(AnyWordValue word) {
        return word.findBoundSlot();
    }

    private StepOutcome startCall(
            Frame frame, Deque<Frame> frames, Value callee, Value calledBy) {
        return startCall(frame, frames, callee, calledBy, List.of(), List.of());
    }

    private StepOutcome startCall(
            Frame frame, Deque<Frame> frames, Value callee, Value calledBy,
            List<String> refinements, List<String> mentioned) {
        return startCall(frame, frames, PendingCall.prefix(callee, refinements, mentioned), calledBy);
    }

    private StepOutcome startCall(Frame frame, Deque<Frame> frames, PendingCall call, Value calledBy) {
        call.startAt(frame.startedThisValueAt, calledBy);
        if (needsNoArguments(call)) {
            frame.callBeingMade = call;
            StepOutcome outcome = invoke(frame, call, frames);
            if (outcome instanceof StepOutcome.Produced) {
                frame.callBeingMade = null;
            }
            return outcome;
        }
        frame.pushCall(call);
        return StepOutcome.waiting();
    }

    private static boolean needsNoArguments(
            PendingCall call) {
        return call.isSatisfied();
    }

    private static boolean isUnsetOrEnd(Value given) {
        return given instanceof UnsetValue || given instanceof EndValue;
    }

    private static StepOutcome assign(PendingCall call) {
        Value given = call.takeOnlyArgument();
        ContextSlot slot = call.slot();
        if (slot != null) {
            if (isUnsetOrEnd(given)) {
                throw Raised.of(EvaluationFailure.NEED_VALUE, SetWordValue.of(slot.spelling()));
            }
            slot.requireAssignable();
            slot.setValue(given);
        } else {
            try {
                call.destination().accept(given);
            } catch (ProtectedFromChange refused) {
                throw Raised.of(EvaluationFailure.PROTECTED);
            } catch (SlotIsProtected refused) {
                throw Raised.of(EvaluationFailure.LOCKED_WORD, WordValue.of(refused.spelling()));
            }
        }
        return StepOutcome.of(given);
    }

    private StepOutcome invoke(Frame frame, PendingCall call, Deque<Frame> frames) {
        if (call.isAssignment()) {
            return assign(call);
        }
        if (call.isRefused()) {
            frame.callBeingMade = null;
        }
        call.raiseRefusal();
        List<Value> ordered = call.listArgumentsInDeclaredOrder();
        if (trace.isOn()) {
            trace.showCall(call, ordered, countCallsOpen() + 1);
        }
        return switch (call.callee()) {
            case NativeValue built -> {
                Value produced = runNative(built, ordered, frame.context,
                        EVERY_ARGUMENT_IS_CHECKED, call);
                if (trace.isOn()) {
                    trace.showResult(call, produced, countCallsOpen());
                }
                yield willCallResult(built, ordered) && produced instanceof AnyFunctionValue
                        ? reEvaluate(frame, frames, produced)
                        : StepOutcome.of(produced);
            }
            case OperatorValue operator -> {
                Value produced = invokeUnderlying(operator, ordered, frame.context, call);
                if (trace.isOn()) {
                    trace.showResult(call, produced, countCallsOpen());
                }
                yield StepOutcome.of(produced);
            }
            case DefinedFunctionValue function -> runFunction(frames, function, call, ordered);
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, call.callee());
        };
    }

    private StepOutcome reEvaluate(Frame frame, Deque<Frame> frames, Value function) {
        if (function instanceof OperatorValue) {
            throw Raised.of(EvaluationFailure.INVALID_TYPE, function.datatype());
        }
        frame.callBeingMade = null;
        return startCall(frame, frames, function, function.datatype());
    }

    private Value invokeUnderlying(
            OperatorValue operator, List<Value> arguments, Context context) {
        return invokeUnderlying(operator, arguments, context, APPLY);
    }

    private Value invokeUnderlying(OperatorValue operator, List<Value> arguments,
            Context context, CallSite site) {
        return switch (operator.underlying()) {
            case NativeValue built -> runNative(built, arguments, context,
                    LEFT_OPERAND_IS_NOT_CHECKED, site);
            case DefinedFunctionValue function -> {
                site.enter();
                yield applyFunction(function, arguments);
            }
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, operator);
        };
    }

    private static final int EVERY_ARGUMENT_IS_CHECKED = 0;

    private static final int LEFT_OPERAND_IS_NOT_CHECKED = 1;

    private Value runNative(
            NativeValue built, List<Value> arguments, Context context) {
        return runNative(built, arguments, context, EVERY_ARGUMENT_IS_CHECKED, APPLY);
    }

    private Value runNative(NativeValue built, List<Value> arguments, Context context,
            int checkedFrom, CallSite site) {
        checkArgumentTypes(built.parameters(), built.askedRefinements(), arguments, site, checkedFrom);
        RefinedCallable behaviour = built.behaviour();
        site.enter();
        nativesCalled++;
        Value produced;
        try {
            Optional<Value> theActorsOwn = ActionSentToPort.answer(
                    built, arguments, built.askedRefinements(), this);
            if (built.refusesProtectedTarget()) {
                Lists.first(arguments).requireChangeable();
            }
            produced = theActorsOwn.isPresent()
                    ? theActorsOwn.orElseThrow()
                    : behaviour.call(arguments, this, context, built.askedRefinements());
        } catch (ProtectedFromChange refused) {
            throw Raised.of(EvaluationFailure.PROTECTED);
        } catch (SlotIsProtected refused) {
            throw Raised.of(EvaluationFailure.LOCKED_WORD, WordValue.of(refused.spelling()));
        } catch (StackOverflowError structureWithNoEnd) {
            throw Raised.of(EvaluationFailure.STACK_OVERFLOW);
        } catch (OutOfMemoryError exhausted) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
        if (produced == null) {
            throw new IllegalStateException(
                    built.nativeName() + " returned null; use UnsetValue.unset()");
        }
        return produced;
    }

    private StepOutcome runFunction(
            Deque<Frame> frames, DefinedFunctionValue function, PendingCall call,
            List<Value> arguments) {
        List<String> refinements = call.refinements();
        checkArgumentTypes(function.parameters(), refinements, arguments, call, EVERY_ARGUMENT_IS_CHECKED);
        call.enter();
        Context locals = function.makeFreshCallFrame();
        fillFrameFromCall(locals, function, refinements, arguments);
        if (function instanceof FunctionValue) {
            call.findParameterOperatorFilled()
                    .ifPresent(filled -> loseLastFrameWordUnlessFilled(locals, function, filled));
        }
        push(frames, findBodyThisCallRuns(function, locals), locals, function);
        return StepOutcome.waiting();
    }

    private static void loseLastFrameWordUnlessFilled(
            Context locals, DefinedFunctionValue function, Parameter filled) {
        if (locals.slotCount() == 0) {
            return;
        }
        ContextSlot last = locals.ownSlotAt(locals.slotCount() - 1);
        int filledAt = function.parameters().indexOf(filled);
        if (filledAt < 0 || function.frameSlotForParameter(locals, filledAt) != last) {
            last.setValue(UnsetValue.unset());
        }
    }

    private void fillFrameFromCall(
            Context locals, DefinedFunctionValue function, List<String> refinements,
            List<Value> arguments) {
        List<Parameter> parameters = function.parameters();
        int at = 0;
        for (int index = 0; index < parameters.size(); index++) {
            Parameter parameter = parameters.get(index);
            if (parameter.kind() == ParameterKind.REFINEMENT) {
                ContextSlot switched = function.frameSlotForParameter(locals, index);
                if (refinements.contains(switched.canonical())) {
                    switched.setValue(LogicValue.yes());
                }
                continue;
            }
            if (!parameter.consumesArgument() || !isGranted(parameter, refinements)) {
                continue;
            }
            if (at < arguments.size()) {
                function.frameSlotForParameter(locals, index).setValue(arguments.get(at));
            }
            at++;
        }
    }

    private boolean isGranted(Parameter parameter, Collection<String> refinements) {
        Optional<String> owner = parameter.owningRefinement();
        return owner.isEmpty() || refinements.contains(owner.orElseThrow());
    }

    private void checkArgumentTypes(
            List<Parameter> parameters, List<Value> arguments, CallSite site) {
        checkArgumentTypes(parameters, List.of(), arguments, site, EVERY_ARGUMENT_IS_CHECKED);
    }

    private void checkArgumentTypes(
            List<Parameter> parameters, Collection<String> refinements,
            List<Value> arguments, CallSite site, int checkedFrom) {
        int at = 0;
        for (int index = 0; index < parameters.size() && at < arguments.size(); index++) {
            Parameter parameter = parameters.get(index);
            if (!parameter.consumesArgument() || !isGranted(parameter, refinements)) {
                continue;
            }
            if (at >= checkedFrom) {
                refuseUnlessAccepted(parameter, arguments.get(at), site);
            }
            at++;
        }
    }

    private void refuseUnlessAccepted(Parameter parameter, Value argument, CallSite site) {
        if (!parameter.accepts(argument.datatype())) {
            String calleeName = site.nameInArgumentError();
            throw new Raised(ErrorValue.of(
                    EvaluationFailure.EXPECT_ARG.category(),
                    EvaluationFailure.EXPECT_ARG.errorId(),
                    calleeName + " does not allow "
                            + argument.datatype().literalSpelling()
                            + " for its " + parameter.name() + " argument",
                    WordValue.of(calleeName),
                    parameter.asWrittenInSpec(),
                    argument.datatype()));
        }
    }

    private StepOutcome evaluatePath(
            Frame frame, Deque<Frame> frames, AnyBlockValue path) {
        Selection selection = select(path, frame.context);
        if (!(selection.value() instanceof AnyFunctionValue)) {
            return StepOutcome.of(selection.value());
        }
        if (selection.value() instanceof OperatorValue) {
            throw Raised.of(EvaluationFailure.INVALID_TYPE, OperatorValue.TYPE);
        }
        int known = countKnownRefinements(selection);
        if (known < selection.mentioned().size()) {
            Optional<Value> refinedNative = findRefinedNative(selection);
            if (refinedNative.isPresent()) {
                return startCall(frame, frames, refinedNative.get(), selection.calledBy(),
                        selection.refinements(), selection.mentioned());
            }
            Selection granted = selection.keepFirst(known);
            PendingCall call = PendingCall.prefix(refine(granted), granted.refinements(), granted.mentioned());
            call.deferRefusal(refuseUnknownRefinement(selection, known));
            return startCall(frame, frames, call, selection.calledBy());
        }
        return startCall(
                frame, frames,
                refine(selection), selection.calledBy(),
                selection.refinements(), selection.mentioned());
    }

    private static int countKnownRefinements(Selection selection) {
        int known = 0;
        while (known < selection.mentioned().size() && isRefinementKnown(selection, known)) {
            known++;
        }
        return known;
    }

    private static boolean canNameRefinement(Value segment) {
        return segment instanceof WordValue || segment instanceof GetWordValue;
    }

    private static boolean isRefinementKnown(Selection selection, int index) {
        if (!canNameRefinement(selection.mentionedAsWritten().get(index))) {
            return false;
        }
        return switch (selection.value()) {
            case DefinedFunctionValue written -> declaresRefinement(written, selection.mentioned().get(index));
            case NativeValue built -> built.declares(selection.mentioned().get(index));
            default -> true;
        };
    }

    private Optional<Value> findRefinedNative(Selection selection) {
        if (!(selection.value() instanceof NativeValue built)) {
            return Optional.empty();
        }
        String refinedName = built.nativeName() + "/" + String.join("/", selection.refinements());
        return systemContext.contains(refinedName)
                ? Optional.of(systemContext.findSlotFor(refinedName).value())
                : Optional.empty();
    }

    private static Value refine(Selection selection) {
        return selection.value() instanceof NativeValue built && !selection.refinements().isEmpty()
                ? built.askFor(Set.copyOf(selection.refinements()))
                : selection.value();
    }

    private Raised refuseUnknownRefinement(Selection selection, int index) {
        if (!canNameRefinement(selection.mentionedAsWritten().get(index))) {
            return Raised.of(EvaluationFailure.BAD_REFINE, selection.mentionedAsWritten().get(index));
        }
        Value calledBy = selection.calledBy() instanceof AnyWordValue word
                ? word.asWord()
                : selection.calledBy();
        return Raised.of(EvaluationFailure.NO_REFINE,
                calledBy, selection.mentionedAsWritten().get(index));
    }

    private static boolean declaresRefinement(DefinedFunctionValue written, String refinement) {
        return written.parameters().stream()
                .anyMatch(parameter -> parameter.kind() == ParameterKind.REFINEMENT
                        && parameter.name().equalsIgnoreCase(refinement));
    }

    private StepOutcome evaluateSetPath(Frame frame, AnyBlockValue path) {
        if (frame.atEnd()) {
            throw Raised.of(EvaluationFailure.NEED_VALUE, path);
        }
        frame.pushCall(PendingCall.makeAssignmentInto(
                written -> assignThroughPath(path, written, frame.context)));
        return StepOutcome.waiting();
    }

    private void assignThroughPath(AnyBlockValue path, Value written, Context context) {
        if (isUnsetOrEnd(written)) {
            throw Raised.of(EvaluationFailure.NEED_VALUE, path);
        }
        writeThroughPath(path, written, context);
    }

    private void writeIntoStructAt(
            AnyBlockValue elements, IntegerValue which, StructValue given) {
        List<Value> each = elements.remaining();
        int chosen = (int) which.magnitude();
        if (chosen > each.size()) {
            throw Raised.of(EvaluationFailure.INVALID_PATH);
        }
        if (chosen < 1 || !(each.get(chosen - 1) instanceof StructValue slot)) {
            throw Raised.cannotSet(which);
        }
        if (slot.size() != given.size()) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, given);
        }
        slot.changeFrom(given.octets());
    }

    public void writeThroughPath(AnyBlockValue path, Value written, Context context) {
        refuseEmptyPath(path);
        List<Value> segments = path.remaining();
        int last = segments.size() - 1;
        if (last == VARIABLE_PATH_STARTS_FROM) {
            throw Raised.of(EvaluationFailure.INVALID_PATH, path);
        }
        Slot place = selectFirst(Lists.first(segments), context);
        for (int index = 1; index < last; index++) {
            if (place.value() instanceof AnyFunctionValue) {
                continue;
            }
            refusePathIntoSomethingWithNoParts(path, place.value(), index - 1);
            if (isWrittenAtEverySegment(place.value())) {
                writeAtEverySegment(path, place, index, written, context);
                return;
            }
            place = findSlotWithSegment(path, place, segments.get(index), context);
        }
        refusePathIntoSomethingWithNoParts(path, place.value(), last - 1);
        writeAtEverySegment(path, place, last, written, context);
    }

    private void writeAtEverySegment(
            AnyBlockValue path, Slot place, int from, Value written, Context context) {

        List<Value> segments = path.remaining();
        boolean goesOn = from < segments.size() - 1;
        if (place instanceof ComputedSlot && isScalarWithParts(place.value())) {
            throw Raised.of(EvaluationFailure.INVALID_PATH, path, segments.get(from - 1));
        }
        if (goesOn && place instanceof SeriesSlot pixel && pixel.series() instanceof ImageValue) {
            throw Raised.of(EvaluationFailure.BAD_PATH_SET, path, segments.get(from));
        }
        Slot holder = goesOn && isScalarWithParts(place.value()) ? new RewrittenSlot(place) : place;
        for (int index = from; index < segments.size(); index++) {
            Value segment = segments.get(index);
            Value selector = makeSelector(holder.value(), segment, context);
            try {
                writeThroughSelector(holder, selector, written);
            } catch (Raised refused) {
                throw refuseAt(refused, path, segment);
            }
            if (index < segments.size() - 1 && isNothingLeftToWrite(holder.value(), selector)) {
                throw Raised.of(EvaluationFailure.INVALID_PATH, path, segment);
            }
        }
    }

    private static boolean isNothingLeftToWrite(Value holder, Value selector) {
        return holder instanceof DateValue
                || holder instanceof RebolSeries && selector.equals(IntegerValue.of(0));
    }

    private static boolean isWrittenAtEverySegment(Value holder) {
        return isScalarWithParts(holder) || holder instanceof AnyStringValue
                || holder instanceof BinaryValue || holder instanceof VectorValue
                || holder instanceof BitsetValue || holder instanceof CharacterValue;
    }

    private static boolean isScalarWithParts(Value held) {
        return held instanceof DateValue || held instanceof TimeValue
                || held instanceof PairValue || held instanceof TupleValue;
    }

    private void writeThroughSelector(Slot place, Value selector, Value written) {
        if (place instanceof SeriesSlot(RebolSeries series, int pixel, Value ignored)
                && series instanceof ImageValue image && selector instanceof IntegerValue channel) {
            ImagePath.writeOneChannel(image, pixel, Int32.read(channel), written);
            return;
        }
        if (place instanceof StructFieldSlot && place.value() instanceof AnyBlockValue elements
                && written instanceof StructValue given && selector instanceof IntegerValue which) {
            writeIntoStructAt(elements, which, given);
            return;
        }
        if (place instanceof StructFieldSlot field && field.holdsCopiedWords()) {
            throw Raised.cannotSet(selector);
        }
        switch (place.value()) {
            case EventValue event when selector instanceof WordValue field ->
                    place.setValue(EventPath.write(event, field.canonical(), written)
                            .orElseThrow(() -> Raised.cannotSet(field)));
            case GobValue gob -> GobPath.writeThroughPath(gob, selector, written);
            case HandleValue handle when selector instanceof AnyWordValue field ->
                    HandlePath.write(handle, field, written);
            case PathTarget steppedInto -> steppedInto.writeThrough(place, selector, written);
            case AnyBlockValue block -> writeIntoBlock(block, selector, written);
            case VectorValue vector -> {
                VectorPath.write(vector, selector, written);
                if (place instanceof StructFieldSlot) {
                    place.setValue(vector);
                }
            }
            case ImageValue picture -> ImagePath.writeThroughPath(picture, selector, written);
            case StructValue struct -> StructPath.write(struct, selector, written);
            case TimeValue time ->
                    place.setValue(new WritingIntoTime().write(time, selector, written));
            case BitsetValue set -> new BitsetActions(set).writeThroughPath(selector, written);
            case ErrorValue raised when selector instanceof AnyWordValue field ->
                    writeIntoError(raised, field, written);
            case AnyStringValue location when location.isALocation() ->
                    throw Raised.cannotSet(selector);
            case RebolSeries text when selector instanceof IntegerValue(long counted) ->
                    new WritingIntoText(text).write((int) counted, written);
            case EmailValue address when selector instanceof WordValue half && isPartOfEmail(half) ->
                    writeEmailPart(address, half, written);
            case RebolSeries ignored when selector instanceof WordValue ->
                    throw Raised.of(EvaluationFailure.BAD_PATH_SET);
            case CharacterValue ignored ->
                    throw Raised.of(EvaluationFailure.BAD_PATH_SET);
            default -> throw Raised.of(EvaluationFailure.INVALID_PATH);
        }
    }

    private static void writeIntoBlock(AnyBlockValue block, Value selector, Value written) {
        if (BlockPath.isNowhereAtAllSoWriteQuietlyDoesNothing(selector)) {
            return;
        }
        int at = BlockPath.findPositionIn(block, selector)
                .orElseThrow(() -> Raised.cannotSelect(selector));
        SeriesSlot.write(block, at, written);
    }

    private static void writeIntoError(ErrorValue raised, AnyWordValue field, Value written) {
        if (!raised.declaresField(field.canonical())) {
            throw Raised.cannotSelect(field);
        }
        raised.write(field.canonical(), written);
    }

    private static boolean isPartOfEmail(AnyWordValue half) {
        return half.canonical().equals("user") || half.canonical().equals("host");
    }

    private Selection select(AnyBlockValue path, Context context) {
        return select(path, path, context);
    }

    private Slot findSlotWithSegment(
            AnyBlockValue asWritten, Slot holder, Value segment, Context context) {

        Value selector = makeSelector(holder.value(), segment, context);
        try {
            return findSlotWith(holder, selector);
        } catch (Raised refused) {
            throw refuseAt(refused, asWritten, segment);
        }
    }

    private Raised refuseAt(Raised refused, AnyBlockValue asWritten, Value segment) {
        String refusal = refused.error().errorId();
        if (refusal.equals(EvaluationFailure.OUT_OF_RANGE.errorId())
                && refused.error().subject().isEmpty()) {
            return Raised.of(EvaluationFailure.OUT_OF_RANGE, segment);
        }
        if (refusal.equals(EvaluationFailure.BAD_FIELD_SET.errorId())
                && refused.error().secondArgument().isPresent()) {
            return Raised.of(EvaluationFailure.BAD_FIELD_SET,
                    segment, refused.error().secondArgument().get());
        }
        for (EvaluationFailure saidOfWholePath : WHOLE_PATH_FAILURES) {
            if (refusal.equals(saidOfWholePath.errorId())) {
                return Raised.of(saidOfWholePath, asWritten, segment);
            }
        }
        return refused;
    }

    private static final List<EvaluationFailure> WHOLE_PATH_FAILURES =
            List.of(EvaluationFailure.INVALID_PATH, EvaluationFailure.BAD_PATH_SET);

    private Selection select(AnyBlockValue path, AnyBlockValue asWritten, Context context) {
        List<Value> segments = path.remaining();
        refuseEmptyPath(asWritten);
        if (segments.isEmpty()) {
            throw Raised.of(EvaluationFailure.INVALID_PATH, asWritten);
        }
        Slot current = selectFirst(segments.get(0), context);
        Value calledBy = segments.get(0);
        List<String> refinements = new ArrayList<>();
        List<String> mentioned = new ArrayList<>();
        List<Value> mentionedAsWritten = new ArrayList<>();

        for (int index = 1; index < segments.size(); index++) {
            Value segment = segments.get(index);
            if (current.value() instanceof AnyFunctionValue) {
                mentionedAsWritten.add(segment);
                mentioned.add(segment instanceof AnyWordValue refinement ? refinement.canonical() : NOT_WORD);
                if (segment instanceof AnyWordValue refinement && isSwitchedOn(refinement, context)) {
                    refinements.add(refinement.canonical());
                }
                continue;
            }
            refusePathIntoSomethingWithNoParts(asWritten, current.value(), index - 1);
            current = findSlotWithSegment(asWritten, current, segment, context);
            calledBy = segment;
        }
        return new Selection(current, calledBy, List.copyOf(refinements),
                List.copyOf(mentioned), List.copyOf(mentionedAsWritten));
    }

    private boolean isSwitchedOn(AnyWordValue refinement, Context context) {
        return !(refinement instanceof GetWordValue)
                || resolve(refinement.isBound() ? refinement : refinement.bindTo(context))
                        .value().isTruthy();
    }

    private Slot findSlotWith(Slot holder, Value selector) {
        Value target = holder.value();
        if (target instanceof PathTarget steppedInto) {
            return steppedInto.placeSteppedIntoBy(selector);
        }
        if (target instanceof AnyBlockValue block) {
            return findSlotIn(block, selector);
        }
        Value found = selectWith(target, selector);
        if (target instanceof GobValue gob && selector instanceof AnyWordValue field) {
            return new GobFieldSlot(gob, field, found);
        }
        if (target instanceof StructValue struct) {
            return new StructFieldSlot(struct, selector, found);
        }
        int at = findPlaceSelected(target, selector);
        return target instanceof RebolSeries series && at != RebolSeries.NO_PLACE
                ? new SeriesSlot(series, at, found)
                : new ComputedSlot(found, selector);
    }

    private static Slot findSlotIn(AnyBlockValue block, Value selector) {
        return BlockPath.findPositionIn(block, selector)
                .<Slot>map(at -> new SeriesSlot(block, at, block.storage().at(at)))
                .orElseGet(() -> new ComputedSlot(NoneValue.none(), selector));
    }

    private static int findPlaceSelected(Value target, Value selector) {
        return switch (target) {
            case ImageValue image when !(selector instanceof WordValue) ->
                    ImagePath.findPlace(image, selector);
            case RebolSeries series when selector instanceof IntegerValue(long counted) ->
                    series.findPlaceCounted((int) counted);
            default -> RebolSeries.NO_PLACE;
        };
    }

    private void refusePathIntoSomethingWithNoParts(
            AnyBlockValue asWritten, Value current, int reachedThroughSegment) {

        if (!HAVE_NO_PARTS_TO_SELECT.contains(current.datatype())) {
            return;
        }
        if (reachedThroughSegment == VARIABLE_PATH_STARTS_FROM) {
            throw Raised.of(EvaluationFailure.BAD_PATH_TYPE,
                    asWritten, current.datatype());
        }
        throw Raised.of(EvaluationFailure.INVALID_PATH,
                asWritten, asWritten.remaining().get(reachedThroughSegment));
    }

    private static void refuseEmptyPath(AnyBlockValue path) {
        if (path.atTail()) {
            throw Raised.of(EvaluationFailure.BAD_PATH_TYPE, path, EndValue.TYPE);
        }
    }

    private static final int VARIABLE_PATH_STARTS_FROM = 0;

    private static final Set<Datatype> HAVE_NO_PARTS_TO_SELECT =
            TypesetValue.ANY_WORD.membersAnd(
                    UnsetValue.TYPE, NoneValue.TYPE, LogicValue.TYPE,
                    IntegerValue.TYPE, DecimalValue.TYPE, PercentValue.TYPE,
                    MoneyValue.TYPE, Datatype.TYPE, TypesetValue.TYPE);

    private Slot selectFirst(Value segment, Context context) {
        if (segment instanceof AnyWordValue word) {
            AnyWordValue bound = word.isBound() ? word : word.bindTo(context);
            ContextSlot slot = resolve(bound);
            if (slot.value() instanceof UnsetValue) {
                throw Raised.wordHasNoValue(word);
            }
            return slot;
        }
        return new ComputedSlot(segment, segment);
    }

    private Value makeSelector(Value target, Value segment, Context context) {
        Value selector = resolveSegment(segment, context);
        return isCountedBy(target, selector) ? IntegerValue.of(Int32.read(selector)) : selector;
    }

    private static boolean isCountedBy(Value target, Value selector) {
        boolean isWhole = selector instanceof IntegerValue;
        return switch (target) {
            case AnyStringValue path when path.isALocation() -> false;
            case GobValue gob -> isWhole && gob.storageLength() > 0;
            case DateValue ignored -> isWhole;
            case RebolSeries ignored -> isWhole || selector instanceof DecimalValue;
            case PairValue ignored -> isWhole || selector instanceof DecimalValue;
            default -> false;
        };
    }

    private Value resolveSegment(Value segment, Context context) {
        if (segment instanceof GetWordValue word) {
            Value named = resolve(word.isBound() ? word : word.bindTo(context)).value();
            if (named instanceof UnsetValue) {
                throw Raised.wordHasNoValue(word);
            }
            return named;
        }
        if (segment instanceof ParenValue paren) {
            return evaluateOrRaise(Binder.bind(paren.asBlock(), context), context);
        }
        return segment;
    }

    private static final String NOT_WORD = "";

    private Value selectWith(Value target, Value selector) {
        if (target instanceof PathTarget steppedInto) {
            return steppedInto.stepIntoBy(selector);
        }
        if (target instanceof TimeValue time) {
            return timePart(time, selector);
        }
        if (target instanceof BitsetValue set && selector instanceof CharacterValue(int codepoint1)) {
            return LogicValue.of(set.holds(codepoint1));
        }
        if (target instanceof ErrorValue raised && selector instanceof AnyWordValue field) {
            return raised.readField(field.canonical()).orElseThrow(() ->
                    Raised.cannotSelect(field));
        }
        if (target instanceof AnyStringValue path && path.isALocation()) {
            return joinOntoPath(path, selector);
        }
        if (target instanceof AnyStringValue text && selector instanceof WordValue field) {
            return switch (field.canonical()) {
                case "length" -> IntegerValue.of(text.lengthFromHere());
                case "size" -> IntegerValue.of(
                        text.text().getBytes(StandardCharsets.UTF_8).length);
                case "width" -> IntegerValue.of(terminalWidth(text.text()));
                case "user" -> findEmailNamedBy(text, field).user();
                case "host" -> findEmailNamedBy(text, field).host();
                default -> throw Raised.cannotSelect(field);
            };
        }
        if (target instanceof BinaryValue octets && selector instanceof WordValue field) {
            return switch (field.canonical()) {
                case "length", "size" -> IntegerValue.of(octets.lengthFromHere());
                case "width" -> IntegerValue.of(
                        new LenientUtf8(octets.octetsFromHere()).terminalWidth());
                default -> throw Raised.cannotSelect(field);
            };
        }
        if (target instanceof AnyBlockValue block) {
            return BlockPath.read(block, selector);
        }
        if (target instanceof ImageValue image) {
            return ImagePath.read(image, selector);
        }
        if (target instanceof GobValue gob) {
            return GobPath.read(gob, selector);
        }
        if (target instanceof HandleValue handle) {
            return HandlePath.read(handle, selector);
        }
        if (target instanceof EventValue event) {
            return EventPath.read(event, selector, this::findHostPort);
        }
        if (target instanceof VectorValue vector) {
            return VectorPath.read(vector, selector);
        }
        if (target instanceof StructValue struct) {
            return StructPath.read(struct, selector);
        }
        if (target instanceof RebolSeries textOrBytes && selector instanceof IntegerValue(long counted)) {
            return textOrBytes.pick((int) counted);
        }
        if (target instanceof BitsetValue members) {
            return pickFromBitsetForPath(members, selector);
        }
        if (target instanceof CharacterValue(int codepoint)
                && selector instanceof WordValue asked) {
            switch (asked.canonical()) {
                case "width" -> {
                    return IntegerValue.of(
                            CharacterColumns.columnWidth(codepoint));
                }
                case "size" -> {
                    return IntegerValue.of(
                            CharacterColumns.utf8Size(codepoint));
                }
                default -> { }
            }
        }
        throw Raised.cannotSelect(selector);
    }

    private Value pickFromBitsetForPath(BitsetValue members, Value selector) {
        return new BitsetActions(members).pickForPath(selector);
    }

    public Value findHostPort(String scheme) {
        if (!systemContext.contains("system")) {
            return NoneValue.none();
        }
        if (!(systemContext.findSlotFor("system").value() instanceof ObjectValue(Context context1))
                || !context1.holds("ports")) {
            return NoneValue.none();
        }
        if (!(context1.ownSlotFor("ports").value() instanceof ObjectValue(Context context))
                || !context.holds(scheme)) {
            return NoneValue.none();
        }
        return context.ownSlotFor(scheme).value();
    }

    private static Value timePart(TimeValue time, Value selector) {
        long seconds = Math.abs(time.nanoseconds()) / NANOSECONDS_IN_SECOND;
        long fraction = Math.abs(time.nanoseconds()) % NANOSECONDS_IN_SECOND;
        int which = switch (selector) {
            case IntegerValue position -> (int) position.magnitude();
            case WordValue field -> switch (field.canonical()) {
                case "hour" -> 1;
                case "minute" -> 2;
                case "second" -> 3;
                default -> throw Raised.cannotSelect(field);
            };
            default -> throw Raised.cannotSelect(selector);
        };
        return switch (which) {
            case 1 -> IntegerValue.of(seconds / 3600);
            case 2 -> IntegerValue.of(seconds / 60 % 60);
            case 3 -> fraction == 0
                    ? IntegerValue.of(seconds % 60)
                    : DecimalValue.of(seconds % 60 + (double) fraction / NANOSECONDS_IN_SECOND);
            default -> NoneValue.none();
        };
    }

    private static final long NANOSECONDS_IN_SECOND = 1_000_000_000L;

    private record Selection(
            Slot slot, Value calledBy, List<String> refinements,
            List<String> mentioned, List<Value> mentionedAsWritten) {

        Selection keepFirst(int known) {
            List<String> kept = mentioned.subList(0, known);
            return new Selection(slot, calledBy,
                    refinements.stream().filter(kept::contains).collect(Lists.snapshot()),
                    kept, mentionedAsWritten.subList(0, known));
        }

        Value value() {
            return slot.value();
        }
    }

    private static final class Frame {

        private final AnyBlockValue code;
        private final Context context;
        private final int depth;
        private PendingCall pending;

        private int position;
        private Value lastResult = UnsetValue.unset();
        private ResultSink sink;
        private boolean stopped;
        private boolean functionBody;
        private AnyBlockValue appliedTo;
        private StackedCall appliedNative;
        private boolean ranStrandedOperator;
        private boolean forgivesStrandedOperator;

        private int expressionStartedAt = -1;

        Frame(AnyBlockValue code, Context context, int depth) {
            this.code = code;
            this.context = context;
            this.depth = depth;
            this.position = code.index();
        }

        void pushCall(PendingCall call) {
            call.stackOn(pending);
            pending = call;
        }

        boolean hasOnlyAssignmentsPending() {
            for (PendingCall call = pending; call != null; call = call.previous()) {
                if (!call.isAssignment()) {
                    return false;
                }
            }
            return true;
        }

        boolean atEnd() {
            return position > code.storageLength() || standsOnEndMarker();
        }

        boolean standsOnEndMarker() {
            return position <= code.storageLength() && current() instanceof EndValue;
        }

        Value current() {
            return code.storage().at(position);
        }

        void advance() {
            position++;
        }

        int findPositionReached() {
            return callBeingMade != null && callBeingMade.startedAt() >= 0
                    ? callBeingMade.startedAt()
                    : startedThisValueAt;
        }

        private int startedThisValueAt;

        private PendingCall callBeingMade;
    }

    private static Value joinOntoPath(AnyStringValue path, Value segment) {
        StringBuilder built = new StringBuilder(path.text());
        if (built.length() == 0 || built.charAt(built.length() - 1) != '/') {
            built.append('/');
        }
        String added = segment instanceof AnyStringValue text ? text.text() : Molder.form(segment);
        built.append(added.startsWith("/") || added.startsWith("\\")
                ? added.substring(1)
                : added);
        return path.wrap(built.toString());
    }

    private static int terminalWidth(String text) {
        return TerminalWidth.of(text.codePoints().toArray());
    }

    private static EmailValue findEmailNamedBy(AnyStringValue text, AnyWordValue half) {
        if (!(text instanceof EmailValue email)) {
            throw Raised.cannotSelect(half);
        }
        return email;
    }

    private static void writeEmailPart(EmailValue address, AnyWordValue half, Value written) {
        String replacement = written instanceof BlockValue items
                ? items.formEachItem()
                : Molder.form(written);
        if (half.canonical().equals("host")) {
            address.rewriteHostAs(replacement);
        } else {
            address.rewriteUserAs(replacement);
        }
    }

    private void bindArgumentsPositionally(
            Context frame, DefinedFunctionValue function, List<Value> arguments) {

        List<Parameter> parameters = function.parameters();
        for (int at = 0; at < parameters.size(); at++) {
            Value supplied = at < arguments.size()
                    ? arguments.get(at)
                    : NoneValue.none();
            if (parameters.get(at).kind() != ParameterKind.REFINEMENT) {
                fillParameterSlot(frame, function, at, supplied);
                continue;
            }
            boolean asked = supplied.isTruthy() || supplied instanceof UnsetValue;
            fillParameterSlot(frame, function, at, asked ? LogicValue.of(true) : NoneValue.none());
            while (!asked && at + 1 < parameters.size()
                    && parameters.get(at + 1).kind() != ParameterKind.REFINEMENT) {
                at++;
            }
        }
    }

    private void fillParameterSlot(
            Context frame, DefinedFunctionValue function, int parameterIndex, Value value) {
        if (function.holdsFrameSlotForParameter(parameterIndex)) {
            function.frameSlotForParameter(frame, parameterIndex).setValue(value);
        }
    }
}
