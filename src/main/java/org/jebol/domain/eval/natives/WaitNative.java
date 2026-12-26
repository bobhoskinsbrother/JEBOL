package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Comparison;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.EventPath;
import org.jebol.domain.host.FilePort;
import org.jebol.domain.host.Fired;
import org.jebol.domain.host.Place;
import org.jebol.domain.host.PointerFlag;
import org.jebol.domain.host.ScreenEvent;
import org.jebol.domain.host.ScreenEventDetail;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyFunctionValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.CharacterValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.EventCatalogue;
import org.jebol.domain.value.EventValue;
import org.jebol.domain.value.FileValue;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.LitWordValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PercentValue;
import org.jebol.domain.value.PortValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.TimeValue;
import org.jebol.domain.value.TypesetValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

public class WaitNative extends PortWakingNative {

    private static final long SCREEN_POLL_MILLISECONDS = 10;

    private static final long PAUSE_SLICE_MILLISECONDS = 50;

    private static final long NANOSECONDS_IN_MILLISECOND = 1_000_000L;

    private static final double MILLISECONDS_IN_SECOND = 1000;

    @Override
    public String nativeName() {
        return "wait";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("value",
                TypesetValue.NUMBER.membersAnd(TimeValue.TYPE, PortValue.TYPE, BlockValue.TYPE, NoneValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("all", "only");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value asked = arguments.get(0);
            if (asked instanceof PercentValue) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, asked);
            }
            if (isAnEventPort(asked)) {
                return waitOnScreen((PortValue) asked, List.of(), evaluator);
            }
            List<Value> waitedOn = asked instanceof AnyBlockValue block
                    ? evaluator.evaluateEachOrRaise(block, context)
                    : List.of(asked);
            Optional<PortValue> eventPort = findEventPortAmong(waitedOn);
            if (eventPort.isPresent()) {
                List<Value> otherPorts = waitedOn.stream()
                        .filter(each -> each instanceof PortValue && !isAnEventPort(each)).collect(Lists.snapshot());
                return findHowLongToWaitAmong(waitedOn)
                        .map(milliseconds -> waitOnScreenFor(eventPort.get(), otherPorts, milliseconds, evaluator))
                        .orElseGet(() -> waitOnScreen(eventPort.get(), otherPorts, evaluator));
            }
            Optional<Long> milliseconds = findHowLongToWaitAmong(waitedOn);
            return milliseconds.isPresent() || waitedOn.isEmpty() || namesPort(waitedOn)
                    ? waitForFirstToWakeWithin(waitedOn, milliseconds, evaluator)
                    : waitUntilStopped(evaluator);
        };
    }

    private static boolean namesPort(List<Value> waitedOn) {
        return waitedOn.stream().anyMatch(PortValue.class::isInstance);
    }

    private Value waitUntilStopped(Evaluator evaluator) {
        Optional<PortValue> eventPort = findEventPortAmong(List.of(evaluator.findHostPort("event")));
        long slice;
        do {
            evaluator.deliverWhatWasPosted();
            findWhicheverPortWoke(List.of(), evaluator);
            eventPort.ifPresent(port -> doesQueuedEventWake(port, evaluator));
            slice = doesScreenStillHaveSomethingToSay(evaluator)
                    ? SCREEN_POLL_MILLISECONDS
                    : PAUSE_SLICE_MILLISECONDS;
        } while (sleepWithoutBeingInterrupted(slice, true, evaluator));
        return NoneValue.none();
    }

    private Value waitForFirstToWakeWithin(List<Value> waitedOn, Optional<Long> milliseconds, Evaluator evaluator) {
        boolean untilWoken = milliseconds.isEmpty() && namesPort(waitedOn);
        long left = milliseconds.map(asked -> Math.max(0, asked)).orElse(0L);
        while (true) {
            evaluator.deliverWhatWasPosted();
            if (findWhicheverPortWoke(waitedOn, evaluator) instanceof PortValue woken) {
                return woken;
            }
            long slice = untilWoken ? PAUSE_SLICE_MILLISECONDS : Math.min(PAUSE_SLICE_MILLISECONDS, left);
            long started = System.nanoTime();
            if ((!untilWoken && left <= 0) || !sleepWithoutBeingInterrupted(slice, untilWoken, evaluator)) {
                return NoneValue.none();
            }
            left -= countTimePassedIn(slice, started, evaluator);
        }
    }

    private long countTimePassedIn(long slice, long started, Evaluator evaluator) {
        if (!evaluator.postbox().isHoldingAnything()) {
            return slice;
        }
        return Math.min(slice, (System.nanoTime() - started) / NANOSECONDS_IN_MILLISECOND);
    }

    private Optional<Long> findHowLongToWaitAmong(List<Value> waitedOn) {
        return waitedOn.stream()
                .filter(each -> each instanceof IntegerValue
                        || each instanceof DecimalValue
                        || each instanceof TimeValue)
                .findFirst()
                .map(this::countMillisecondsIn);
    }

    private long countMillisecondsIn(Value duration) {
        return duration instanceof TimeValue(long nanoseconds)
                ? nanoseconds / NANOSECONDS_IN_MILLISECOND
                : (long) (MILLISECONDS_IN_SECOND * Comparison.asDouble(duration));
    }

    private Value findWhicheverPortWoke(List<Value> waitedOn, Evaluator evaluator) {
        if (!(evaluator.findHostPort("system") instanceof PortValue queue)
                || !(queue.readFieldValue("awake") instanceof AnyFunctionValue)) {
            return NoneValue.none();
        }
        AnyBlockValue ports = BlockValue.of(new ArrayList<>(waitedOn));
        while (true) {
            Value said = evaluator.applyFunction(queue.readFieldValue("awake"), List.of(queue, ports));
            if (said instanceof LogicValue(boolean truth) && truth) {
                return takeFirstWokenAndEmptyWakeList(waitedOn, queue);
            }
            if (!(said instanceof LogicValue)) {
                wakeList(queue).ifPresent(this::empty);
                return NoneValue.none();
            }
        }
    }

    private Value takeFirstWokenAndEmptyWakeList(List<Value> waitedOn, PortValue queue) {
        List<Value> woken = wakeList(queue).map(AnyBlockValue::remaining).orElse(List.of());
        Value answer = waitedOn.stream()
                .filter(one -> one instanceof PortValue && woken.contains(one))
                .findFirst()
                .orElse(NoneValue.none());
        wakeList(queue).ifPresent(this::empty);
        return answer;
    }

    private Optional<AnyBlockValue> wakeList(PortValue queue) {
        return queue.readFieldValue("data") instanceof AnyBlockValue list
                ? Optional.of(list)
                : Optional.empty();
    }

    private void empty(AnyBlockValue list) {
        while (list.storage().length() > 0) {
            list.storage().removeAt(1);
        }
    }

    private static List<Value> joinPorts(PortValue port, List<Value> otherPorts) {
        List<Value> all = new ArrayList<>(otherPorts);
        all.add(port);
        return all;
    }

    private Value waitOnScreen(PortValue port, List<Value> otherPorts, Evaluator evaluator) {
        List<Value> waitedOn = joinPorts(port, otherPorts);
        while (isThereSomethingStillToHear(evaluator)) {
            if (doesQueuedEventWake(port, evaluator)) {
                return port;
            }
            if (findPortWoken(waitedOn, evaluator) instanceof PortValue woken) {
                return woken;
            }
            if (!isThereSomethingStillToHear(evaluator)
                    || !sleepWithoutBeingInterrupted(SCREEN_POLL_MILLISECONDS, true, evaluator)) {
                return NoneValue.none();
            }
        }
        return NoneValue.none();
    }

    private boolean doesQueuedEventWake(PortValue port, Evaluator evaluator) {
        Optional<ScreenEvent> next = evaluator.ports().screen().acceptNextEvent();
        while (next.isPresent()) {
            if (wakes(port, makeGuiEventFor(next.get()), evaluator)) {
                return true;
            }
            next = evaluator.ports().screen().acceptNextEvent();
        }
        Optional<Fired> fired = evaluator.ports().background().takeFired();
        while (fired.isPresent()) {
            runFiringsScript(fired.get(), evaluator);
            if (wakes(port, makeFiringEventFor(fired.get()), evaluator)) {
                return true;
            }
            fired = evaluator.ports().background().takeFired();
        }
        return false;
    }

    private void runFiringsScript(Fired fired, Evaluator evaluator) {
        if (fired.startedTheApp()) {
            return;
        }
        try {
            evaluator.ports().background().scriptOf(fired)
                    .ifPresent(script -> evaluator.evaluateSource("do " + FileValue.of(script).mold()));
        } finally {
            evaluator.ports().background().finish(fired);
        }
    }

    private EventValue makeFiringEventFor(Fired fired) {
        String type = fired.kind().name().toLowerCase(Locale.ROOT);
        EventValue made = EventPath.make(BlockValue.of(new ArrayList<>(List.of(
                SetWordValue.of("type"), LitWordValue.of(type)))), UnaryOperator.identity()) instanceof EventValue built
                ? built
                : EventValue.fresh();
        return made.withHeldData(WordValue.of(fired.name()));
    }

    private boolean isAnEventPort(Value asked) {
        return asked instanceof PortValue port && port.schemeName().equals("event");
    }

    private Optional<PortValue> findEventPortAmong(List<Value> waitedOn) {
        return waitedOn.stream()
                .filter(this::isAnEventPort)
                .map(PortValue.class::cast)
                .findFirst();
    }

    private Value findPortWoken(List<Value> waitedOn, Evaluator evaluator) {
        evaluator.deliverWhatWasPosted();
        return findWhicheverPortWoke(waitedOn, evaluator);
    }

    private Value waitOnScreenFor(PortValue port, List<Value> otherPorts, long milliseconds, Evaluator evaluator) {
        List<Value> waitedOn = joinPorts(port, otherPorts);
        long deadline = System.nanoTime() + milliseconds * NANOSECONDS_IN_MILLISECOND;
        while (true) {
            if (doesQueuedEventWake(port, evaluator)) {
                return port;
            }
            if (findPortWoken(waitedOn, evaluator) instanceof PortValue woken) {
                return woken;
            }
            long remainingNanoseconds = deadline - System.nanoTime();
            if (remainingNanoseconds <= 0
                    || !sleepWithoutBeingInterrupted(Math.min(SCREEN_POLL_MILLISECONDS,
                            Math.ceilDiv(remainingNanoseconds, NANOSECONDS_IN_MILLISECOND)), false, evaluator)) {
                return NoneValue.none();
            }
        }
    }

    private boolean isThereSomethingStillToHear(Evaluator evaluator) {
        return doesScreenStillHaveSomethingToSay(evaluator) || evaluator.ports().background().canStillFire();
    }

    private boolean doesScreenStillHaveSomethingToSay(Evaluator evaluator) {
        Value root = evaluator.systemContext().readValueAt("system", "view", "screen-gob");
        return root instanceof GobValue gob && gob.storage().length() > 0;
    }

    private EventValue makeGuiEventFor(ScreenEvent reported) {
        List<Value> spec = new ArrayList<>(List.of(
                SetWordValue.of("type"), LitWordValue.of(reported.type().spelling())));
        spec.addAll(reported.window() == null
                ? List.of(SetWordValue.of("port"), NoneValue.none())
                : List.of(SetWordValue.of("window"), reported.window()));
        spec.addAll(writeDetail(reported.detail()));
        EventValue made = EventPath.make(BlockValue.of(spec), UnaryOperator.identity()) instanceof EventValue built
                ? built
                : EventValue.fresh();
        return raiseFlags(made, reported.detail());
    }

    private EventValue raiseFlags(EventValue made, ScreenEventDetail detail) {
        return switch (detail) {
            case ScreenEventDetail.Arrived(Place place) -> made.withHeldData(place.asBlock());
            case ScreenEventDetail.Pointer(int across, int down, Set<PointerFlag> flags) -> raisePointerFlags(made, flags);
            case ScreenEventDetail.Gestured(int across, int down, double amount, Set<PointerFlag> flags) ->
                    raisePointerFlags(made, flags).withCarried(DecimalValue.of(amount));
            default -> made;
        };
    }

    private static EventValue raisePointerFlags(EventValue made, Set<PointerFlag> flags) {
        EventValue raised = made;
        for (PointerFlag flag : flags) {
            raised = raised.withFlag(switch (flag) {
                case DOUBLE -> EventValue.Flag.DOUBLE;
                case CONTROL -> EventValue.Flag.CONTROL;
                case SHIFT -> EventValue.Flag.SHIFT;
                case TOUCH -> EventValue.Flag.TOUCH;
            });
        }
        return raised;
    }

    private List<Value> writeDetail(ScreenEventDetail detail) {
        return switch (detail) {
            case ScreenEventDetail.At(int across, int down) ->
                    List.of(SetWordValue.of("offset"), PairValue.of(across, down));
            case ScreenEventDetail.Pointer(int across, int down, Set<PointerFlag> flags) ->
                    List.of(SetWordValue.of("offset"), PairValue.of(across, down));
            case ScreenEventDetail.Typed(int codepoint) ->
                    List.of(SetWordValue.of("key"), CharacterValue.of(codepoint));
            case ScreenEventDetail.NamedKey(String name) -> EventCatalogue.findKeyIndexOf(name)
                    .<List<Value>>map(position -> List.of(
                            SetWordValue.of("code"), IntegerValue.of(position + 1)))
                    .orElse(List.of());
            case ScreenEventDetail.Scrolled(int across, int down, int amount) ->
                    List.of(SetWordValue.of("offset"), PairValue.of(0, amount));
            case ScreenEventDetail.Gestured(int across, int down, double amount, Set<PointerFlag> flags) ->
                    List.of(SetWordValue.of("offset"), PairValue.of(across, down));
            case ScreenEventDetail.Arrived arrived -> List.of();
            case ScreenEventDetail.NothingMore nothing -> List.of();
        };
    }

    private boolean sleepWithoutBeingInterrupted(long milliseconds, boolean isEndless, Evaluator evaluator) {
        long remaining = milliseconds;
        while (remaining > 0) {
            evaluator.stopIfRunHasBeenStopped();
            evaluator.holdWaitIfWatched(isEndless);
            if (!letHostPassTime(evaluator, Math.min(PAUSE_SLICE_MILLISECONDS, remaining))) {
                return false;
            }
            remaining -= PAUSE_SLICE_MILLISECONDS;
        }
        evaluator.stopIfRunHasBeenStopped();
        return true;
    }

    private boolean letHostPassTime(Evaluator evaluator, long milliseconds) {
        try {
            return evaluator.ports().pause().pauseFor(milliseconds);
        } catch (FilePort.Denied refused) {
            throw refused.raise();
        }
    }
}
