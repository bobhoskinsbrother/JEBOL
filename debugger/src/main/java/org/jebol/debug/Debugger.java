package org.jebol.debug;

import org.jebol.application.Extension;
import org.jebol.application.ExtensionCommand;
import org.jebol.application.Interpreter;
import org.jebol.domain.eval.watch.PausedCall;
import org.jebol.domain.eval.watch.PausedRun;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.UnsetValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

public final class Debugger {

    public interface Listener {

        void stopped(Stop stop);

        void wentOn();

        void waits();

        void printed(String text);

        void moved(StandingBreakpoint breakpoint);
    }

    private static final String WORD_HELP = "Stops the script here when a debugger is attached.";

    private final SourceFiles files;
    private final Supplier<EditorsMessages> messagesOfRun;
    private volatile List<DebugSession> sessions = List.of();
    private volatile Map<String, Map<Integer, List<SetBreakpoint>>> breakpoints = Map.of();
    private volatile Optional<DebuggedRun> underway = Optional.empty();
    private boolean stopsAtStart;

    public Debugger(SourceFiles files) {
        this(files, MessagesFromAnotherThread::new);
    }

    public Debugger(SourceFiles files, EditorsMessages heardOnScriptsThread) {
        this(files, () -> heardOnScriptsThread);
    }

    private Debugger(SourceFiles files, Supplier<EditorsMessages> messagesOfRun) {
        this.files = files;
        this.messagesOfRun = messagesOfRun;
    }

    public DebugSession openSession() {
        return new DebugSession(this);
    }

    synchronized void include(DebugSession session) {
        if (!sessions.contains(session)) {
            List<DebugSession> more = new ArrayList<>(sessions);
            more.add(session);
            sessions = more;
        }
        publishBreakpoints();
    }

    void exclude(DebugSession session) {
        forget(session);
        underway.ifPresent(run -> {
            if (isAttached()) {
                run.forgetStep(session);
            } else {
                run.letGo();
            }
        });
    }

    private synchronized void forget(DebugSession session) {
        sessions = sessions.stream().filter(each -> each != session).collect(Lists.snapshot());
        stopsAtStart = stopsAtStart && isAttached();
        publishBreakpoints();
    }

    private synchronized void publishBreakpoints() {
        Map<String, Map<Integer, List<SetBreakpoint>>> all = new HashMap<>();
        for (DebugSession session : listAttached()) {
            session.placed().forEach((file, inFile) -> inFile.forEach((line, breakpoint) -> all
                    .computeIfAbsent(file, first -> new HashMap<>())
                    .computeIfAbsent(line, first -> new ArrayList<>())
                    .add(new SetBreakpoint(session, breakpoint))));
        }
        breakpoints = all;
    }

    EditorsMessages openMessages() {
        return messagesOfRun.get();
    }

    public void watch(Interpreter interpreter) {
        sessions.forEach(session -> session.stopAwaiting("the script has started again"));
        Map<DebugSession, List<StandingBreakpoint>> moved = placeAgain();
        startWatching(interpreter);
        tellMoved(moved);
    }

    public void placeBreakpointsAgain() {
        tellMoved(placeAgain());
    }

    private static void tellMoved(Map<DebugSession, List<StandingBreakpoint>> moved) {
        moved.forEach((session, breakpoints) -> breakpoints.forEach(session::tellMoved));
    }

    private Map<DebugSession, List<StandingBreakpoint>> placeAgain() {
        Map<DebugSession, List<StandingBreakpoint>> moved = new HashMap<>();
        sessions.forEach(session -> moved.put(session,
                session.placeAgain(file -> files.read(file).map(CodeLines::readFrom))));
        publishBreakpoints();
        return moved;
    }

    private synchronized void startWatching(Interpreter interpreter) {
        DebuggedRun run = new DebuggedRun(this, interpreter);
        if (stopsAtStart) {
            stopsAtStart = false;
            run.stopAt(Stop.Reason.ENTRY);
        }
        sessions.forEach(DebugSession::tellAgainThatRunWaits);
        underway = Optional.of(run);
        interpreter.watchWith(run);
    }

    public Extension breakpointWord() {
        return new Extension("debugging", "1.0.0", List.of(
                new ExtensionCommand("breakpoint", "{" + WORD_HELP + "}", call -> {
                    if (isAttached()) {
                        underway.ifPresent(DebuggedRun::holdHere);
                    }
                    return UnsetValue.unset();
                })));
    }

    public synchronized void stopAtStart() {
        stopsAtStart = true;
    }

    void pause() {
        underway.ifPresent(DebuggedRun::pause);
    }

    boolean goOn(DebugSession asking, Optional<Step> step) {
        return underway.isPresent() && underway.get().goOn(asking, step);
    }

    <T> void ask(Function<PausedRun, T> question, Answer<T> answer) {
        underway.ifPresentOrElse(run -> run.ask(question, answer), () -> answer.refused(
                new IllegalStateException("no script is being run")));
    }

    void tellWhereRunStands(DebugSession joining) {
        underway.ifPresent(run -> run.tellWhetherStopped(joining));
    }

    boolean isAwaitingValue() {
        return sessions.stream().anyMatch(DebugSession::isAwaitingValue);
    }

    void answerAwaited(PausedCall call) {
        sessions.forEach(session -> session.answerAwaited(call));
    }

    public Optional<String> findPath(String address) {
        return underway.flatMap(run -> run.findPath(address));
    }

    Optional<String> findPath(Interpreter running, String address) {
        return files.findPath(running, address);
    }

    Optional<String> identify(Interpreter running, String address) {
        return findPath(running, address).map(files::identify);
    }

    String identify(String path) {
        return files.identify(path);
    }

    List<DebugSession> listAttached() {
        return sessions.stream().filter(DebugSession::isAttached).collect(Lists.snapshot());
    }

    boolean isAttached() {
        return sessions.stream().anyMatch(DebugSession::isAttached);
    }

    boolean hasBreakpoints() {
        return !breakpoints.isEmpty();
    }

    List<SetBreakpoint> listBreakpoints(String file, int line) {
        return breakpoints.getOrDefault(file, Map.of()).getOrDefault(line, List.of());
    }

    boolean stopsAtError(boolean isCaught) {
        return sessions.stream().anyMatch(session -> session.stopsAtError(isCaught));
    }

    void tellWaits() {
        sessions.forEach(DebugSession::tellWaits);
    }

    void waitsNoMore() {
        sessions.forEach(DebugSession::tellAgainThatRunWaits);
    }
}
