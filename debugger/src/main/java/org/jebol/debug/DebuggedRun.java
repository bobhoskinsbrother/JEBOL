package org.jebol.debug;

import org.jebol.application.Interpreter;
import org.jebol.domain.eval.QuitRequested;
import org.jebol.domain.eval.Stopped;
import org.jebol.domain.eval.watch.Evaluation;
import org.jebol.domain.eval.watch.PausedCall;
import org.jebol.domain.eval.watch.PausedRun;
import org.jebol.domain.eval.watch.RunPoint;
import org.jebol.domain.eval.watch.RunWatcher;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.Molder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DebuggedRun implements RunWatcher {

    private static final Pattern EVALUATED_IN_MESSAGE = Pattern.compile("\\{([^{}]*)\\}");

    private record Due(Optional<Stop.Reason> asked, Optional<Breakpoint> breakpoint, boolean endsStep) {
    }

    private interface Request {

        boolean endsHold();

        void carryOut(PausedRun run);

        void refuse();
    }

    private final Debugger debugger;
    private final Interpreter interpreter;
    private final Arrivals arrivals = new Arrivals();
    private final BlockingQueue<Request> requests = new LinkedBlockingQueue<>();
    private final Map<String, Optional<String>> filesByAddress = new ConcurrentHashMap<>();

    private volatile Thread scriptsThread;
    private volatile Optional<Stop.Reason> stopAsked = Optional.empty();
    private volatile Optional<Step> step = Optional.empty();
    private int openWhenStepWasAsked;
    private Optional<Due> due = Optional.empty();
    private boolean isHeld;
    private boolean isAnswering;
    private boolean isAnswerHalted;
    private boolean isOver;

    DebuggedRun(Debugger debugger, Interpreter interpreter) {
        this.debugger = debugger;
        this.interpreter = interpreter;
    }

    @Override
    public boolean stopsBefore(RunPoint point) {
        if (scriptsThread == null) {
            scriptsThread = Thread.currentThread();
        }
        if (step.isEmpty() && !debugger.hasBreakpoints() && stopAsked.isEmpty()) {
            arrivals.forget();
            return false;
        }
        boolean arrives = arrivals.note(point);
        Optional<Breakpoint> met = arrives
                ? identify(point.file()).flatMap(file -> debugger.findBreakpoint(file, point.line()))
                : Optional.empty();
        boolean endsStep = endsStep(arrives);
        if (stopAsked.isEmpty() && met.isEmpty() && !endsStep) {
            return false;
        }
        due = Optional.of(new Due(stopAsked, met, endsStep));
        return true;
    }

    private Optional<String> identify(String address) {
        return filesByAddress.computeIfAbsent(address, asked -> debugger.identify(interpreter, asked));
    }

    private boolean endsStep(boolean arrives) {
        return step.isPresent() && switch (step.get()) {
            case INTO -> arrives;
            case OVER -> arrivals.countFilesAndCalls() < openWhenStepWasAsked
                    || arrives && arrivals.countFilesAndCalls() == openWhenStepWasAsked;
            case OUT -> arrivals.countFilesAndCalls() < openWhenStepWasAsked;
        };
    }

    @Override
    public boolean stopsAtError(ErrorValue raised, boolean isCaught) {
        return switch (debugger.errorStops()) {
            case NONE -> false;
            case UNCAUGHT -> !isCaught;
            case EVERY -> true;
        };
    }

    void holdHere() {
        if (Thread.currentThread() == scriptsThread) {
            interpreter.holdHere();
        }
    }

    Optional<String> findPath(String address) {
        return debugger.findPath(interpreter, address);
    }

    @Override
    public void hold(PausedRun run) {
        Optional<Stop> stop = decideStop(run);
        due = Optional.empty();
        if (stop.isEmpty() || !beginHold()) {
            return;
        }
        boolean goesOnAsAsked = false;
        try {
            step = Optional.empty();
            stopAsked = Optional.empty();
            arrivals.takeCalls(run.calls());
            debugger.tellStopped(stop.get());
            goesOnAsAsked = carryOutRequests(run);
        } finally {
            endHolding().forEach(Request::refuse);
            if (!goesOnAsAsked) {
                debugger.tellWentOn();
            }
        }
    }

    private Optional<Stop> decideStop(PausedRun run) {
        if (run.error().isPresent()) {
            return Optional.of(new Stop(Stop.Reason.ERROR, run.error().map(ErrorValue::describe)));
        }
        if (due.isEmpty()) {
            return Optional.of(Stop.at(Stop.Reason.BREAKPOINT));
        }
        if (due.get().asked().isPresent()) {
            return due.get().asked().map(Stop::at);
        }
        if (due.get().breakpoint().filter(met -> stopsAt(met, run.calls().get(0))).isPresent()) {
            return Optional.of(Stop.at(Stop.Reason.BREAKPOINT));
        }
        return due.get().endsStep() ? Optional.of(Stop.at(Stop.Reason.STEP)) : Optional.empty();
    }

    private boolean stopsAt(Breakpoint met, PausedCall call) {
        if (met.condition().isPresent()) {
            String condition = met.condition().get();
            switch (call.evaluate(condition)) {
                case Evaluation.Gave gave -> {
                    if (!gave.value().isTruthy()) {
                        return false;
                    }
                }
                case Evaluation.Refused refused -> {
                    debugger.tellPrinted("The condition \"" + condition + "\" of the breakpoint on line " + met.line()
                            + " failed: " + refused.error().describe());
                    return true;
                }
                case Evaluation.Halted halted -> {
                    return true;
                }
            }
        }
        met.message().ifPresent(message -> debugger.tellPrinted(fillIn(message, call)));
        return met.message().isEmpty();
    }

    private static String fillIn(String message, PausedCall call) {
        Matcher found = EVALUATED_IN_MESSAGE.matcher(message);
        StringBuilder filled = new StringBuilder();
        int written = 0;
        while (found.find()) {
            filled.append(message, written, found.start()).append(form(call.evaluate(found.group(1))));
            written = found.end();
        }
        return filled.append(message, written, message.length()).toString();
    }

    private static String form(Evaluation evaluation) {
        return switch (evaluation) {
            case Evaluation.Gave gave -> Molder.form(gave.value());
            case Evaluation.Refused refused -> refused.error().describe();
            case Evaluation.Halted halted -> "";
        };
    }

    private synchronized boolean beginHold() {
        isHeld = !isOver && debugger.isAttached();
        return isHeld;
    }

    private synchronized List<Request> endHolding() {
        isHeld = false;
        return takeRequests();
    }

    private List<Request> takeRequests() {
        List<Request> waiting = new ArrayList<>();
        requests.drainTo(waiting);
        return waiting;
    }

    private boolean carryOutRequests(PausedRun run) {
        try {
            Request next;
            do {
                next = requests.take();
                next.carryOut(run);
            } while (!next.endsHold());
            return next instanceof GoingOn goingOn && goingOn.isAsked;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    synchronized <T> CompletableFuture<T> ask(Function<PausedRun, T> question) {
        Question<T> asked = new Question<>(question);
        if (isHeld) {
            requests.add(asked);
        } else {
            asked.refuse();
        }
        return asked.answer;
    }

    boolean goOn(Optional<Step> asked) {
        return endHoldWith(new GoingOn(asked, true));
    }

    private boolean endHoldWith(GoingOn goingOn) {
        List<Request> dropped;
        synchronized (this) {
            if (!isHeld) {
                return false;
            }
            isHeld = false;
            dropped = takeRequests();
            requests.add(goingOn);
            haltAnswer();
        }
        dropped.forEach(Request::refuse);
        return true;
    }

    synchronized void pause() {
        if (isHeld) {
            haltAnswer();
        } else {
            stopAt(Stop.Reason.PAUSE);
        }
    }

    void stopAt(Stop.Reason reason) {
        stopAsked = Optional.of(reason);
    }

    private void haltAnswer() {
        if (isAnswering) {
            isAnswerHalted = true;
            interpreter.escape();
        }
    }

    private synchronized void beginAnswer() {
        isAnswering = true;
        isAnswerHalted = false;
    }

    private synchronized void endAnswer() {
        isAnswering = false;
        if (isAnswerHalted) {
            interpreter.forgetEscape();
        }
    }

    void letGo() {
        stopAsked = Optional.empty();
        if (!goOn(Optional.empty())) {
            step = Optional.empty();
        }
    }

    @Override
    public void endHold() {
        synchronized (this) {
            isOver = true;
        }
        endHoldWith(new GoingOn(Optional.empty(), false));
    }

    private final class GoingOn implements Request {

        private final Optional<Step> asked;
        private final boolean isAsked;

        private GoingOn(Optional<Step> asked, boolean isAsked) {
            this.asked = asked;
            this.isAsked = isAsked;
        }

        @Override
        public boolean endsHold() {
            return true;
        }

        @Override
        public void carryOut(PausedRun run) {
            step = asked;
            openWhenStepWasAsked = arrivals.countFilesAndCalls();
        }

        @Override
        public void refuse() {
        }
    }

    private final class Question<T> implements Request {

        private final Function<PausedRun, T> question;
        private final CompletableFuture<T> answer = new CompletableFuture<>();

        private Question(Function<PausedRun, T> question) {
            this.question = question;
        }

        @Override
        public boolean endsHold() {
            return false;
        }

        @Override
        public void carryOut(PausedRun run) {
            beginAnswer();
            try {
                T given = question.apply(run);
                endAnswer();
                answer.complete(given);
            } catch (QuitRequested | Stopped | Error ending) {
                fail(ending);
                throw ending;
            } catch (RuntimeException failed) {
                fail(failed);
            }
        }

        private void fail(Throwable why) {
            endAnswer();
            answer.completeExceptionally(why);
        }

        @Override
        public void refuse() {
            answer.completeExceptionally(new IllegalStateException("the script is not stopped"));
        }
    }
}
