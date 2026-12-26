package org.jebol.debug;

import org.jebol.application.Interpreter;
import org.jebol.domain.eval.QuitRequested;
import org.jebol.domain.eval.Stopped;
import org.jebol.domain.eval.watch.Evaluation;
import org.jebol.domain.eval.watch.PausedCall;
import org.jebol.domain.eval.watch.PausedRun;
import org.jebol.domain.eval.watch.PlaceOfBlock;
import org.jebol.domain.eval.watch.RunPoint;
import org.jebol.domain.eval.watch.RunWatcher;
import org.jebol.domain.value.ErrorValue;
import org.jebol.domain.value.Molder;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DebuggedRun implements RunWatcher {

    private static final Pattern EVALUATED_IN_MESSAGE = Pattern.compile("\\{([^{}]*)\\}");

    private record Due(Optional<Stop.Reason> asked, List<SetBreakpoint> met, boolean endsStep) {
    }

    private interface Request {

        boolean endsHold();

        void carryOut(PausedRun run, Stop stop);

        void refuse();
    }

    private final Debugger debugger;
    private final Interpreter interpreter;
    private final Arrivals arrivals = new Arrivals();
    private final EditorsMessages messages;
    private final WaitingRequests<Request> requests;
    private final Map<String, Optional<String>> filesByAddress = new ConcurrentHashMap<>();

    private volatile Thread scriptsThread;
    private volatile Optional<Stop.Reason> stopAsked = Optional.empty();
    private volatile Optional<Step> step = Optional.empty();
    private volatile Optional<DebugSession> stepping = Optional.empty();
    private final Set<DebugSession> toldStopped = new HashSet<>();
    private int openWhenStepWasAsked;
    private Optional<Due> due = Optional.empty();
    private boolean isDueToAnswerAwaited;
    private boolean isHeld;
    private boolean isAnswering;
    private boolean isAnswerHalted;
    private boolean isOver;

    DebuggedRun(Debugger debugger, Interpreter interpreter) {
        this.debugger = debugger;
        this.interpreter = interpreter;
        this.messages = debugger.openMessages();
        this.requests = new WaitingRequests<>(messages);
    }

    @Override
    public void listen() {
        messages.takeArrived();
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
        List<SetBreakpoint> met = arrives
                ? identify(point.file()).map(file -> debugger.listBreakpoints(file, point.line())).orElse(List.of())
                : List.of();
        boolean endsStep = endsStep(arrives);
        if (stopAsked.isEmpty() && met.isEmpty() && !endsStep) {
            return false;
        }
        due = Optional.of(new Due(stopAsked, met, endsStep));
        return true;
    }

    @Override
    public boolean stopsWhileWaiting(boolean isEndless) {
        if (scriptsThread == null) {
            scriptsThread = Thread.currentThread();
        }
        if (stopAsked.isPresent()) {
            due = Optional.of(new Due(stopAsked, List.of(), false));
            return true;
        }
        if (isEndless) {
            debugger.tellWaits();
        }
        isDueToAnswerAwaited = debugger.isAwaitingValue();
        return isDueToAnswerAwaited;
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
        return debugger.stopsAtError(isCaught);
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
        if (isDueToAnswerAwaited) {
            isDueToAnswerAwaited = false;
            run.calls().stream().findFirst().ifPresent(this::answerAwaited);
            return;
        }
        Optional<Stop> stop = decideStop(run);
        due = Optional.empty();
        if (stop.isEmpty() || !beginHold()) {
            return;
        }
        debugger.waitsNoMore();
        Optional<DebugSession> letGoBy = Optional.empty();
        try {
            forgetStep();
            stopAsked = Optional.empty();
            arrivals.takeCalls(run.calls());
            debugger.listAttached().forEach(session -> tellStopped(session, stop.get()));
            letGoBy = carryOutRequests(run, stop.get());
        } finally {
            endHolding().forEach(Request::refuse);
            tellWentOn(letGoBy);
        }
    }

    private void tellStopped(DebugSession session, Stop stop) {
        if (toldStopped.add(session)) {
            session.tellStopped(stop);
        }
    }

    private void tellWentOn(Optional<DebugSession> letGoBy) {
        toldStopped.stream().filter(session -> !letGoBy.equals(Optional.of(session)))
                .forEach(DebugSession::tellWentOn);
        toldStopped.clear();
    }

    private void forgetStep() {
        step = Optional.empty();
        stepping = Optional.empty();
    }

    void forgetStep(DebugSession leaving) {
        if (stepping.equals(Optional.of(leaving))) {
            forgetStep();
        }
    }

    private void answerAwaited(PausedCall call) {
        beginAnswer();
        try {
            debugger.answerAwaited(call);
        } finally {
            endAnswer();
        }
    }

    private Optional<Stop> decideStop(PausedRun run) {

        if (run.error().isPresent()) {
            return Optional.of(new Stop(Stop.Reason.ERROR, run.error().map(this::describe)));
        }
        if (due.isEmpty()) {
            return Optional.of(Stop.at(Stop.Reason.BREAKPOINT));
        }
        if (due.get().asked().isPresent()) {
            return due.get().asked().filter(reason -> !run.calls().isEmpty()).map(Stop::at);
        }
        boolean stops = false;
        for (SetBreakpoint met : due.get().met()) {
            stops |= stopsAt(met.breakpoint(), met.by(), run.calls().get(0));
        }
        if (stops) {
            return Optional.of(Stop.at(Stop.Reason.BREAKPOINT));
        }
        return due.get().endsStep() ? Optional.of(Stop.at(Stop.Reason.STEP)) : Optional.empty();
    }

    private String describe(ErrorValue error) {
        return error.describe() + PlaceOfBlock.findIn(error).map(place -> " (" + nameFile(place.file())
                + " line " + place.line() + ")").orElse("");
    }

    private static String nameFile(String address) {
        return address.substring(address.lastIndexOf('/') + 1);
    }

    private static boolean stopsAt(Breakpoint met, DebugSession setBy, PausedCall call) {
        if (met.condition().isPresent()) {
            String condition = met.condition().get();
            switch (call.evaluate(condition)) {
                case Evaluation.Gave gave -> {
                    if (!gave.value().isTruthy()) {
                        return false;
                    }
                }
                case Evaluation.Refused refused -> {
                    setBy.tellPrinted("The condition \"" + condition + "\" of the breakpoint on line " + met.line()
                            + " failed: " + refused.error().describe());
                    return true;
                }
                case Evaluation.Halted halted -> {
                    return true;
                }
            }
        }
        met.message().ifPresent(message -> setBy.tellPrinted(fillIn(message, call)));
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
        return requests.takeAll();
    }

    private Optional<DebugSession> carryOutRequests(PausedRun run, Stop stop) {
        try {
            Request next;
            do {
                next = requests.take();
                next.carryOut(run, stop);
            } while (!next.endsHold());
            return next instanceof GoingOn goingOn ? goingOn.asking : Optional.empty();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    void tellWhetherStopped(DebugSession joining) {
        addWhileHeld(new Joining(joining));
    }

    <T> void ask(Function<PausedRun, T> question, Answer<T> answer) {
        Question<T> asked = new Question<>(question, answer);
        if (!addWhileHeld(asked)) {
            asked.refuse();
        }
    }

    private synchronized boolean addWhileHeld(Request request) {
        if (isHeld) {
            requests.add(request);
        }
        return isHeld;
    }

    boolean goOn(DebugSession asking, Optional<Step> asked) {
        return endHoldWith(new GoingOn(asked, Optional.of(asking)));
    }

    private boolean endHoldWith(GoingOn goingOn) {
        List<Request> dropped;
        synchronized (this) {
            if (!isHeld) {
                return false;
            }
            isHeld = false;
            dropped = requests.takeAll();
            requests.add(goingOn);
            haltAnswer();
        }
        dropped.forEach(Request::refuse);
        return true;
    }

    synchronized void pause() {
        if (!isHeld) {
            stopAt(Stop.Reason.PAUSE);
        }
        haltAnswer();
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
        if (!endHoldWith(goOnUnasked())) {
            forgetStep();
        }
    }

    private GoingOn goOnUnasked() {
        return new GoingOn(Optional.empty(), Optional.empty());
    }

    @Override
    public void endHold() {
        synchronized (this) {
            isOver = true;
        }
        endHoldWith(goOnUnasked());
    }

    private final class Joining implements Request {

        private final DebugSession session;

        private Joining(DebugSession session) {
            this.session = session;
        }

        @Override
        public boolean endsHold() {
            return false;
        }

        @Override
        public void carryOut(PausedRun run, Stop stop) {
            tellStopped(session, stop);
        }

        @Override
        public void refuse() {
        }
    }

    private final class GoingOn implements Request {

        private final Optional<Step> asked;
        private final Optional<DebugSession> asking;

        private GoingOn(Optional<Step> asked, Optional<DebugSession> asking) {
            this.asked = asked;
            this.asking = asking;
        }

        @Override
        public boolean endsHold() {
            return true;
        }

        @Override
        public void carryOut(PausedRun run, Stop stop) {
            step = asked;
            stepping = asking;
            openWhenStepWasAsked = arrivals.countFilesAndCalls();
        }

        @Override
        public void refuse() {
        }
    }

    private final class Question<T> implements Request {

        private final Function<PausedRun, T> question;
        private final Answer<T> answer;

        private Question(Function<PausedRun, T> question, Answer<T> answer) {
            this.question = question;
            this.answer = answer;
        }

        @Override
        public boolean endsHold() {
            return false;
        }

        @Override
        public void carryOut(PausedRun run, Stop stop) {
            beginAnswer();
            try {
                T given = question.apply(run);
                endAnswer();
                answer.gave(given);
            } catch (QuitRequested | Stopped | Error ending) {
                fail(ending);
                throw ending;
            } catch (RuntimeException failed) {
                fail(failed);
            }
        }

        private void fail(Throwable why) {
            endAnswer();
            answer.refused(why);
        }

        @Override
        public void refuse() {
            answer.refused(new IllegalStateException("the script is not stopped"));
        }
    }
}
