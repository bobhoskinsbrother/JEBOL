package dev.jebol.debug;

import dev.jebol.domain.eval.watch.PausedCall;
import dev.jebol.domain.eval.watch.PausedRun;
import dev.jebol.domain.value.Lists;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

public final class DebugSession {

    private final Debugger debugger;
    private final Map<String, List<StandingBreakpoint>> standing = new HashMap<>();
    private int breakpointsNumbered;
    private volatile Map<String, Map<Integer, Breakpoint>> placed = Map.of();
    private volatile Optional<Debugger.Listener> listener = Optional.empty();
    private volatile ErrorStops errorStops = ErrorStops.NONE;
    private volatile Optional<AwaitedValue<?>> awaited = Optional.empty();
    private volatile boolean isToldWaiting;

    DebugSession(Debugger debugger) {
        this.debugger = debugger;
    }

    public void attach(Debugger.Listener told) {
        listener = Optional.of(told);
        debugger.include(this);
        debugger.tellWhereRunStands(this);
    }

    boolean isAttached() {
        return listener.isPresent();
    }

    public List<StandingBreakpoint> setBreakpoints(String path, String source, List<Breakpoint> asked) {
        List<StandingBreakpoint> inFile = replaceBreakpoints(debugger.identify(path), CodeLines.readFrom(source),
                asked);
        debugger.include(this);
        return inFile;
    }

    private synchronized List<StandingBreakpoint> replaceBreakpoints(String file, CodeLines lines,
                                                                     List<Breakpoint> asked) {
        List<StandingBreakpoint> inFile = asked.stream()
                .map(breakpoint -> new StandingBreakpoint(++breakpointsNumbered, breakpoint, Breakpoint.NOWHERE))
                .map(breakpoint -> place(breakpoint, lines))
                .collect(Lists.snapshot());
        standing.put(file, inFile);
        placed = findPlaced();
        return inFile;
    }

    synchronized List<StandingBreakpoint> placeAgain(Function<String, Optional<CodeLines>> readLines) {
        List<StandingBreakpoint> moved = new ArrayList<>();
        for (Map.Entry<String, List<StandingBreakpoint>> inFile : standing.entrySet()) {
            Optional<CodeLines> lines = readLines.apply(inFile.getKey());
            if (lines.isPresent()) {
                List<StandingBreakpoint> now = inFile.getValue().stream()
                        .map(before -> place(before, lines.get())).collect(Lists.snapshot());
                now.stream().filter(Predicate.not(inFile.getValue()::contains)).forEach(moved::add);
                inFile.setValue(now);
            }
        }
        placed = findPlaced();
        return moved;
    }

    private static StandingBreakpoint place(StandingBreakpoint breakpoint, CodeLines lines) {
        return breakpoint.moveTo(lines.findFrom(breakpoint.asked().line()).orElse(Breakpoint.NOWHERE));
    }

    private Map<String, Map<Integer, Breakpoint>> findPlaced() {
        Map<String, Map<Integer, Breakpoint>> all = new HashMap<>();
        standing.forEach((file, inFile) -> {
            Map<Integer, Breakpoint> byLine = new HashMap<>();
            inFile.stream().filter(StandingBreakpoint::isPlaced).map(StandingBreakpoint::placed)
                    .forEach(breakpoint -> byLine.putIfAbsent(breakpoint.line(), breakpoint));
            all.put(file, byLine);
        });
        return all;
    }

    Map<String, Map<Integer, Breakpoint>> placed() {
        return placed;
    }

    public void stopAtErrors(ErrorStops which) {
        errorStops = which;
    }

    boolean stopsAtError(boolean isCaught) {
        return isAttached() && switch (errorStops) {
            case NONE -> false;
            case UNCAUGHT -> !isCaught;
            case EVERY -> true;
        };
    }

    public void letGo() {
        forgetEverything();
        debugger.exclude(this);
    }

    private synchronized void forgetEverything() {
        listener = Optional.empty();
        standing.clear();
        placed = Map.of();
        errorStops = ErrorStops.NONE;
        awaited = Optional.empty();
    }

    public void pause() {
        debugger.pause();
    }

    public boolean goOn(Optional<Step> step) {
        return debugger.goOn(this, step);
    }

    public <T> void ask(Function<PausedRun, T> question, Answer<T> answer) {
        debugger.ask(question, answer);
    }

    public <T> void await(Function<PausedCall, Optional<T>> question, Answer<T> answer) {
        replaceAwaited(Optional.of(new AwaitedValue<>(question, answer)), "another value is awaited in its place");
        debugger.include(this);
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

    public void tellAgainThatRunWaits() {
        isToldWaiting = false;
    }

    void tellWaits() {
        if (!isToldWaiting && isAttached()) {
            isToldWaiting = true;
            listener.ifPresent(Debugger.Listener::waits);
        }
    }

    void tellStopped(Stop stop) {
        listener.ifPresent(told -> told.stopped(stop));
    }

    void tellWentOn() {
        listener.ifPresent(Debugger.Listener::wentOn);
    }

    void tellPrinted(String text) {
        listener.ifPresent(told -> told.printed(text));
    }

    void tellMoved(StandingBreakpoint breakpoint) {
        listener.ifPresent(told -> told.moved(breakpoint));
    }
}
