package dev.jebol.debug.dap;

import dev.jebol.debug.Answer;
import dev.jebol.debug.Breakpoint;
import dev.jebol.debug.DebugSession;
import dev.jebol.debug.Debugger;
import dev.jebol.debug.ErrorStops;
import dev.jebol.debug.PlainName;
import dev.jebol.debug.SourceFiles;
import dev.jebol.debug.StandingBreakpoint;
import dev.jebol.debug.Step;
import dev.jebol.debug.Stop;
import dev.jebol.domain.eval.watch.PausedCall;
import dev.jebol.domain.eval.watch.PausedRun;
import dev.jebol.domain.eval.watch.WordScope;
import dev.jebol.domain.value.Lists;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

public final class DapSession implements Debugger.Listener, RunFollower {

    public enum Printed {
        BY_SCRIPT("stdout"),
        AS_ERROR("stderr"),
        BY_JEBOL("console");

        private final String category;

        Printed(String category) {
            this.category = category;
        }
    }

    private static final int THE_ONLY_THREAD = 1;
    private static final int ONLY_COLUMN = 1;
    private static final String UNCAUGHT_ERRORS = "uncaught";
    private static final String EVERY_ERROR = "every";
    private static final String NO_CODE_FROM_LINE = "there is no code on this line or below it";
    static final String FOLLOW_RUN = "followRun";
    static final String AWAIT_VALUE = "awaitValue";
    static final String DISCONNECT = "disconnect";
    private static final String HAS_ENDED = "the script has ended";
    static final String RUN_BEGAN = "runBegan";
    static final String RUN_ENDED = "runEnded";
    static final String START = "start";

    private final EditorsLine line;
    private final Debugger debugger;
    private final DebugSession debugging;
    private final SourceFiles files;
    private final DebuggedApp app;
    private final Optional<RunElsewhere> elsewhere;
    private final Optional<Integer> numberInApp;
    private final ShownValues shown = new ShownValues();
    private int sent;
    private int firstLine = 1;
    private String clientName = "";
    private boolean runsUndebugged;
    private boolean hasApp;
    private boolean asksToEnd;
    private volatile boolean followsRuns;
    private volatile boolean hasLeft;

    public DapSession(EditorsLine line, Debugger debugger, SourceFiles files, DebuggedApp app) {
        this(line, debugger, files, app, Optional.empty(), Optional.empty());
    }

    DapSession(EditorsLine line, Debugger debugger, SourceFiles files, DebuggedApp app,
               Optional<RunElsewhere> elsewhere, Optional<Integer> numberInApp) {
        this.line = line;
        this.debugger = debugger;
        this.debugging = debugger.openSession();
        this.files = files;
        this.app = app;
        this.elsewhere = elsewhere;
        this.numberInApp = numberInApp;
    }

    public void take(String message) {
        take(Message.read(message));
    }

    void take(Message message) {
        answer(message);
        if (hasLeft) {
            end();
        }
    }

    public void serve(MessageStream arriving) throws IOException {
        try {
            Optional<Message> request = arriving.read();
            while (request.isPresent()) {
                answer(request.get());
                request = hasLeft ? Optional.empty() : arriving.read();
            }
        } finally {
            end();
        }
    }

    public void end() {
        if (asksToEnd || app.endsWithItsEditor()) {
            app.end();
        }
        elsewhere.ifPresent(run -> run.leave(this, asksToEnd));
        app.forgetFollower(this);
        debugging.letGo();
    }

    public boolean hasLeft() {
        return hasLeft;
    }

    public void print(Printed kind, String text) {
        sendEvent("output", Message.empty().with("category", kind.category).with("output", text));
    }

    public void tellEnded(int status) {
        sendEvent("exited", Message.empty().with("exitCode", status));
        tellOver();
    }

    public void tellOver() {
        debugging.stopAwaiting(HAS_ENDED);
        sendEvent("terminated", Message.empty());
    }

    @Override
    public void stopped(Stop stop) {
        shown.forget();
        sendEvent("stopped", describeThread()
                .with("reason", nameReason(stop.reason()))
                .with("allThreadsStopped", true)
                .with("text", stop.text()));
    }

    @Override
    public void wentOn() {
        sendEvent("continued", describeThread().with("allThreadsContinued", true));
    }

    @Override
    public void waits() {
        if (followsRuns) {
            sendEvent("runWaits", Message.empty());
        }
    }

    @Override
    public void printed(String text) {
        print(Printed.BY_JEBOL, text + "\n");
    }

    private static String nameReason(Stop.Reason reason) {
        return switch (reason) {
            case ENTRY -> "entry";
            case BREAKPOINT -> "breakpoint";
            case STEP -> "step";
            case PAUSE -> "pause";
            case ERROR -> "exception";
        };
    }

    private static Message describeThread() {
        return Message.empty().with("threadId", THE_ONLY_THREAD);
    }

    private void sendEvent(String name, Message body) {
        send(describeEvent(name, body));
    }

    static Message describeEvent(String name, Message body) {
        return Message.empty().with("type", "event").with("event", name).with("body", body);
    }

    void send(Message message) {
        synchronized (line) {
            sent++;
            line.send(message.with("seq", sent).with(SessionsInApp.EDITOR, numberInApp).write());
        }
    }

    private void respond(Message request, Message body) {
        send(answerTo(request).with("success", true).with("body", body));
    }

    void refuse(Message request, String why) {
        send(answerTo(request)
                .with("success", false)
                .with("message", why)
                .with("body", Message.empty().with("error", Message.empty()
                        .with("id", 1)
                        .with("format", why))));
    }

    private static Message answerTo(Message request) {
        return Message.empty()
                .with("type", "response")
                .with("request_seq", request.number("seq").orElse(0))
                .with("command", nameCommand(request));
    }

    private static String nameCommand(Message request) {
        return request.text("command").orElse("");
    }

    private void answer(Message request) {
        if (!request.text("type").equals(Optional.of("request"))) {
            return;
        }
        try {
            if (elsewhere.isPresent() && RunElsewhere.isAskedOfRun(nameCommand(request))) {
                elsewhere.get().ask(this, request);
            } else {
                answerHere(request, request.part("arguments"));
                elsewhere.ifPresent(run -> run.wasAnsweredHere(this, request));
            }
        } catch (IllegalArgumentException refused) {
            refuse(request, refused.getMessage());
        }
    }

    private void answerHere(Message request, Message asked) {
        switch (nameCommand(request)) {
            case "initialize" -> initialize(request, asked);
            case "launch" -> launch(request, asked);
            case "attach" -> attach(request);
            case "setBreakpoints" -> respond(request, setBreakpoints(asked));
            case "setExceptionBreakpoints" -> stopAtErrors(request, asked.texts("filters"));
            case "configurationDone" -> begin(request);
            case "threads" -> respond(request, Message.empty().with("threads", List.of(
                    Message.empty().with("id", THE_ONLY_THREAD).with("name", "script"))));
            case "stackTrace" -> answerWhileStopped(request, run -> describeCalls(run, asked));
            case "scopes" -> answerWhileStopped(request, run -> describeScopes(findCall(run, asked)));
            case "variables" -> answerWhileStopped(request, run -> listParts(asked));
            case "setVariable" -> answerWhileStopped(request, run -> setPart(asked));
            case "evaluate" -> evaluate(request, asked);
            case AWAIT_VALUE -> awaitValue(request, asked.text("expression").orElse(""));
            case "continue" -> goOn(request, Optional.empty(), Message.empty().with("allThreadsContinued", true));
            case "next" -> goOn(request, Optional.of(Step.OVER), Message.empty());
            case "stepIn" -> goOn(request, Optional.of(Step.INTO), Message.empty());
            case "stepOut" -> goOn(request, Optional.of(Step.OUT), Message.empty());
            case "pause" -> pause(request);
            case "restart" -> startAgain(request);
            case "checkFiles" -> checkFiles(request);
            case FOLLOW_RUN -> followRuns(request, Message.empty());
            case "noteWork" -> noteWork(request, asked.text("text").orElse(""));
            case DISCONNECT -> leave(request, asked);
            default -> refuse(request, "JEBOL's debugger has no " + nameCommand(request));
        }
    }

    private void initialize(Message request, Message asked) {
        clientName = asked.text("clientName").orElse("");
        firstLine = asked.fields().get("linesStartAt1") == Boolean.FALSE ? 0 : 1;
        Message able = Message.empty();
        for (String ability : List.of("supportsConfigurationDoneRequest", "supportsConditionalBreakpoints",
                "supportsLogPoints", "supportsEvaluateForHovers", "supportsSetVariable", "supportsRestartRequest",
                "supportTerminateDebuggee")) {
            able = able.with(ability, true);
        }
        respond(request, able.with("exceptionBreakpointFilters", List.of(
                describeFilter(UNCAUGHT_ERRORS, "Errors that nothing catches", true),
                describeFilter(EVERY_ERROR, "Every error", false))));
    }

    private static Message describeFilter(String name, String label, boolean isChosen) {
        return Message.empty().with("filter", name).with("label", label).with("default", isChosen);
    }

    private void launch(Message request, Message asked) {
        requireNoApp();
        app.launch(new Launch(
                asked.text("program").orElseThrow(() -> new IllegalArgumentException(
                        "nothing to run: \"program\" names the script or the app's folder")),
                asked.text("cwd"), asked.texts("args"), asked.texts("switches")));
        runsUndebugged = asked.isSet("noDebug");
        if (asked.isSet("stopOnEntry") && !runsUndebugged) {
            debugger.stopAtStart();
        }
        respondWithApp(request);
    }

    private void attach(Message request) {
        requireNoApp();
        app.attach();
        respondWithApp(request);
    }

    private void requireNoApp() {
        if (hasApp) {
            throw new IllegalArgumentException("this session has its app already");
        }
    }

    private void respondWithApp(Message request) {
        hasApp = true;
        respond(request, Message.empty());
        sendEvent("initialized", Message.empty());
    }

    private void begin(Message request) {
        if (!hasApp) {
            throw new IllegalArgumentException("nothing to debug: use launch or attach first");
        }
        synchronized (line) {
            if (!runsUndebugged) {
                debugging.attach(this);
            }
            respond(request, Message.empty());
        }
        app.begin();
    }

    private Message setBreakpoints(Message asked) {
        String path = asked.part("source").text("path").orElseThrow(() ->
                new IllegalArgumentException("a breakpoint is set in a file, and this names none"));
        List<Breakpoint> breakpoints = asked.parts("breakpoints").stream().map(this::readBreakpoint)
                .collect(Lists.snapshot());
        Optional<String> source = files.read(path);
        String whyNot = source.isPresent() ? NO_CODE_FROM_LINE : "there is no " + path;
        return Message.empty().with("breakpoints", debugging.setBreakpoints(path, source.orElse(""), breakpoints)
                .stream().map(standing -> describeBreakpoint(standing, whyNot)).collect(Lists.snapshot()));
    }

    private Message describeBreakpoint(StandingBreakpoint standing, String whyNot) {
        Message described = Message.empty().with("id", standing.id());
        return standing.line() == Breakpoint.NOWHERE
                ? described.with("verified", false).with("message", whyNot)
                : described.with("verified", true).with("line", asEditorCounts(standing.line()));
    }

    @Override
    public void moved(StandingBreakpoint breakpoint) {
        sendEvent("breakpoint", Message.empty().with("reason", "changed")
                .with("breakpoint", describeBreakpoint(breakpoint, NO_CODE_FROM_LINE)));
    }

    private Breakpoint readBreakpoint(Message asked) {
        Breakpoint plain = Breakpoint.at(asked.number("line").orElse(firstLine) - firstLine + 1);
        Breakpoint conditional = asked.text("condition").filter(Predicate.not(String::isBlank))
                .map(plain::onlyIf).orElse(plain);
        return asked.text("logMessage").filter(Predicate.not(String::isBlank))
                .map(conditional::printing).orElse(conditional);
    }

    private int asEditorCounts(int line) {
        return line - 1 + firstLine;
    }

    private void stopAtErrors(Message request, List<String> filters) {
        if (filters.contains(EVERY_ERROR)) {
            debugging.stopAtErrors(ErrorStops.EVERY);
        } else {
            debugging.stopAtErrors(filters.contains(UNCAUGHT_ERRORS) ? ErrorStops.UNCAUGHT : ErrorStops.NONE);
        }
        respond(request, Message.empty());
    }

    private Message describeCalls(PausedRun run, Message asked) {
        List<PausedCall> calls = run.calls();
        int from = Math.clamp(asked.number("startFrame").orElse(0), 0, calls.size());
        int levels = asked.number("levels").orElse(0);
        int to = levels > 0 ? Math.min(calls.size(), from + levels) : calls.size();
        List<Message> described = new ArrayList<>();
        for (int at = from; at < to; at++) {
            described.add(describeCall(calls.get(at)).with("id", at + 1));
        }
        return Message.empty().with("stackFrames", described).with("totalFrames", calls.size());
    }

    private Message describeCall(PausedCall call) {
        String name = call.file().substring(call.file().lastIndexOf('/') + 1);
        return Message.empty()
                .with("name", call.name())
                .with("line", asEditorCounts(call.line()))
                .with("column", ONLY_COLUMN)
                .with("source", Message.empty()
                        .with("name", name)
                        .with("path", debugger.findPath(call.file())));
    }

    private static PausedCall findCall(PausedRun run, Message asked) {
        List<PausedCall> calls = run.calls();
        int frame = asked.number("frameId").orElse(calls.size());
        if (frame < 1 || frame > calls.size()) {
            throw new IllegalArgumentException("there is no such call");
        }
        return calls.get(frame - 1);
    }

    private Message describeScopes(PausedCall call) {
        List<Message> scopes = new ArrayList<>();
        for (WordScope scope : WordScope.values()) {
            if (!call.words(scope).isEmpty()) {
                scopes.add(Message.empty()
                        .with("name", nameScope(scope))
                        .with("variablesReference", shown.openScope(call, scope))
                        .with("expensive", false));
            }
        }
        return Message.empty().with("scopes", scopes);
    }

    private static String nameScope(WordScope scope) {
        return switch (scope) {
            case CALL -> "Local";
            case OBJECT -> "Object";
            case SCRIPT -> "Script";
        };
    }

    private Message listParts(Message asked) {
        return Message.empty().with("variables", shown.list(asked.number("variablesReference").orElse(0),
                asked.number("start").orElse(0), asked.number("count").orElse(0)));
    }

    private Message setPart(Message asked) {
        return shown.set(asked.number("variablesReference").orElse(0), asked.text("name").orElse(""),
                asked.text("value").orElse(""));
    }

    private void evaluate(Message request, Message asked) {
        String source = asked.text("expression").orElse("");
        switch (asked.text("context").orElse("")) {
            case "hover" -> {
                String reading = PlainName.findCodeThatReads(source).orElseThrow(() ->
                        new IllegalArgumentException("only a word or a path is read by pointing at it"));
                answerWhileStopped(request, run -> shown.pointAt(findCall(run, asked), reading));
            }
            case "watch" ->
                    answerWhileStopped(request, run -> shown.evaluateInShort(findCall(run, asked), source));
            default -> answerWhileStopped(request, run -> shown.evaluateInConsole(findCall(run, asked), source));
        }
    }

    private void awaitValue(Message request, String source) {
        debugging.await(call -> shown.findTrueValue(call, source), answerWhenKnown(request));
    }

    private void answerWhileStopped(Message request, Function<PausedRun, Message> question) {
        debugging.ask(question, answerWhenKnown(request));
    }

    private Answer<Message> answerWhenKnown(Message request) {
        return new Answer<>() {
            @Override
            public void gave(Message body) {
                respond(request, body);
            }

            @Override
            public void refused(Throwable why) {
                refuse(request, why instanceof IllegalArgumentException || why instanceof IllegalStateException
                        ? why.getMessage()
                        : HAS_ENDED);
            }
        };
    }

    private void goOn(Message request, Optional<Step> step, Message body) {
        synchronized (line) {
            if (debugging.goOn(step)) {
                respond(request, body);
            } else {
                refuse(request, "the script is not stopped");
            }
        }
    }

    private void pause(Message request) {
        debugging.pause();
        respond(request, Message.empty());
    }

    private void startAgain(Message request) {
        respond(request, Message.empty());
        app.startAgain();
    }

    private void checkFiles(Message request) {
        RunningCopy copy = app.checkFiles(this);
        followRuns(request, describe(copy));
    }

    private void noteWork(Message request, String text) {
        respond(request, Message.empty());
        app.tellOthers(clientName, text);
    }

    void tellOfWork(String by, String text) {
        if (followsRuns) {
            sendEvent("workNoted", Message.empty().with("by", by).with("text", text));
        }
    }

    private void followRuns(Message request, Message answer) {
        boolean first = !followsRuns;
        synchronized (line) {
            followsRuns = true;
            respond(request, answer);
        }
        if (first) {
            debugging.tellAgainThatRunWaits();
        }
    }

    private static Message describe(RunningCopy copy) {
        return Message.empty().with("run", copy.run()).with("hasBegun", copy.hasBegun())
                .with("ending", copy.ending())
                .with("problems", copy.problems()).with("isOpen", copy.isOpen()).with("opensAt", copy.opensAt());
    }

    void tellRunPrinted(String text) {
        if (followsRuns) {
            appPrinted(text);
        }
    }

    @Override
    public void began(int run) {
        sendEvent(RUN_BEGAN, Message.empty().with("run", run));
    }

    @Override
    public void ended(int run, String how) {
        sendEvent(RUN_ENDED, Message.empty().with("run", run).with("ending", how));
    }

    @Override
    public void appPrinted(String text) {
        print(Printed.BY_SCRIPT, text);
    }

    private void leave(Message request, Message asked) {
        asksToEnd = asked.isSet("terminateDebuggee");
        hasLeft = true;
        respond(request, Message.empty());
    }
}
