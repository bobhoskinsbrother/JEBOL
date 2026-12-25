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
import java.util.function.Predicate;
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
    private volatile Optional<Listener> listener = Optional.empty();
    private volatile Map<String, Map<Integer, Breakpoint>> breakpoints = Map.of();
    private volatile ErrorStops errorStops = ErrorStops.NONE;
    private volatile Optional<DebuggedRun> underway = Optional.empty();
    private volatile Optional<AwaitedValue<?>> awaited = Optional.empty();
    private final Map<String, List<StandingBreakpoint>> standing = new HashMap<>();
    private int breakpointsNumbered;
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

    EditorsMessages openMessages() {
        return messagesOfRun.get();
    }

    public void watch(Interpreter interpreter) {
        stopAwaiting("the script has started again");
        List<StandingBreakpoint> moved = placeAgain();
        startWatching(interpreter);
        tellMoved(moved);
    }

    public void placeBreakpointsAgain() {
        tellMoved(placeAgain());
    }

    private void tellMoved(List<StandingBreakpoint> moved) {
        listener.ifPresent(told -> moved.forEach(told::moved));
    }

    private synchronized List<StandingBreakpoint> placeAgain() {
        List<StandingBreakpoint> moved = new ArrayList<>();
        for (Map.Entry<String, List<StandingBreakpoint>> inFile : standing.entrySet()) {
            Optional<CodeLines> lines = files.read(inFile.getKey()).map(CodeLines::readFrom);
            if (lines.isPresent()) {
                List<StandingBreakpoint> now = inFile.getValue().stream()
                        .map(before -> place(before, lines.get())).collect(Lists.snapshot());
                now.stream().filter(Predicate.not(inFile.getValue()::contains)).forEach(moved::add);
                inFile.setValue(now);
            }
        }
        publishBreakpoints();
        return moved;
    }

    private static StandingBreakpoint place(StandingBreakpoint breakpoint, CodeLines lines) {
        return breakpoint.moveTo(lines.findFrom(breakpoint.asked().line()).orElse(Breakpoint.NOWHERE));
    }

    private void publishBreakpoints() {
        Map<String, Map<Integer, Breakpoint>> all = new HashMap<>();
        standing.forEach((file, inFile) -> {
            Map<Integer, Breakpoint> placed = new HashMap<>();
            inFile.stream().filter(StandingBreakpoint::isPlaced).map(StandingBreakpoint::placed)
                    .forEach(breakpoint -> placed.putIfAbsent(breakpoint.line(), breakpoint));
            if (!placed.isEmpty()) {
                all.put(file, placed);
            }
        });
        breakpoints = all;
    }

    private synchronized void startWatching(Interpreter interpreter) {
        DebuggedRun run = new DebuggedRun(this, interpreter);
        if (stopsAtStart) {
            stopsAtStart = false;
            run.stopAt(Stop.Reason.ENTRY);
        }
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

    public synchronized List<StandingBreakpoint> setBreakpoints(String path, String source, List<Breakpoint> asked) {
        CodeLines lines = CodeLines.readFrom(source);
        List<StandingBreakpoint> inFile = asked.stream()
                .map(breakpoint -> new StandingBreakpoint(++breakpointsNumbered, breakpoint, Breakpoint.NOWHERE))
                .map(breakpoint -> place(breakpoint, lines))
                .collect(Lists.snapshot());
        standing.put(files.identify(path), inFile);
        publishBreakpoints();
        return inFile;
    }

    public void stopAtErrors(ErrorStops which) {
        errorStops = which;
    }

    public synchronized void stopAtStart() {
        stopsAtStart = true;
    }

    public void attach(Listener told) {
        listener = Optional.of(told);
    }

    public synchronized void letGo() {
        listener = Optional.empty();
        standing.clear();
        breakpoints = Map.of();
        errorStops = ErrorStops.NONE;
        stopsAtStart = false;
        awaited = Optional.empty();
        underway.ifPresent(DebuggedRun::letGo);
    }

    public void pause() {
        underway.ifPresent(DebuggedRun::pause);
    }

    public boolean goOn(Optional<Step> step) {
        return underway.isPresent() && underway.get().goOn(step);
    }

    public <T> void ask(Function<PausedRun, T> question, Answer<T> answer) {
        underway.ifPresentOrElse(run -> run.ask(question, answer), () -> answer.refused(
                new IllegalStateException("no script is being run")));
    }

    public <T> void await(Function<PausedCall, Optional<T>> question, Answer<T> answer) {
        replaceAwaited(Optional.of(new AwaitedValue<>(question, answer)), "another value is awaited in its place");
    }

    public void stopAwaiting(String why) {
        replaceAwaited(Optional.empty(), why);
    }

    private void replaceAwaited(Optional<AwaitedValue<?>> next, String why) {
        Optional<AwaitedValue<?>> before;
        synchronized (this) {
            before = awaited;
            awaited = next;
        }
        before.ifPresent(each -> each.refuse(why));
    }

    boolean isAwaitingValue() {
        return awaited.isPresent();
    }

    void answerAwaited(PausedCall call) {
        Optional<AwaitedValue<?>> asked = awaited;
        if (asked.isPresent() && asked.get().isAnsweredIn(call)) {
            forgetAwaited(asked);
        }
    }

    private synchronized void forgetAwaited(Optional<AwaitedValue<?>> answered) {
        if (awaited.equals(answered)) {
            awaited = Optional.empty();
        }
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

    boolean isAttached() {
        return listener.isPresent();
    }

    boolean hasBreakpoints() {
        return isAttached() && !breakpoints.isEmpty();
    }

    Optional<Breakpoint> findBreakpoint(String file, int line) {
        return Optional.ofNullable(breakpoints.getOrDefault(file, Map.of()).get(line));
    }

    ErrorStops errorStops() {
        return isAttached() ? errorStops : ErrorStops.NONE;
    }

    void tellStopped(Stop stop) {
        listener.ifPresent(told -> told.stopped(stop));
    }

    void tellWentOn() {
        listener.ifPresent(Listener::wentOn);
    }

    void tellWaits() {
        listener.ifPresent(Listener::waits);
    }

    void tellPrinted(String text) {
        listener.ifPresent(told -> told.printed(text));
    }
}
