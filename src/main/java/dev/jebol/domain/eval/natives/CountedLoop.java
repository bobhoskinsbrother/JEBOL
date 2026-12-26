package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Binder;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ContextSlot;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.Value;

final class CountedLoop {

    private final Evaluator evaluator;
    private final Context locals;
    private final ContextSlot counter;
    private final AnyBlockValue body;
    private Value last = NoneValue.none();

    CountedLoop(Evaluator evaluator, Context within, AnyWordValue counter, AnyBlockValue body) {
        this.evaluator = evaluator;
        this.locals = Context.loopFrameOf(within);
        this.counter = locals.register(counter.spelling());
        this.body = Binder.bindCopyOfWhatTargetHoldsItself(body, locals);
    }

    Value countWhole(long from, long to, long by) {
        return LoopingNative.runLoop(() -> {
            long at = from;
            while (by > 0 ? at <= to : at >= to) {
                if (!(runRoundWith(IntegerValue.of(at)) instanceof IntegerValue(long reached))) {
                    throw refuseCounterType();
                }
                at = stepOrOverflow(reached, by);
            }
            return last;
        });
    }

    Value countDecimal(double from, double to, double by) {
        return LoopingNative.runLoop(() -> {
            double at = from;
            while (by > 0 ? at <= to : at >= to) {
                if (!(runRoundWith(DecimalValue.of(at)) instanceof DecimalValue reached)) {
                    throw refuseCounterType();
                }
                at = reached.quantity() + by;
            }
            return last;
        });
    }

    Value countPair(PairValue from, PairValue to, PairValue by) {
        return LoopingNative.runLoop(() -> {
            double down = from.y();
            while (by.y() > 0 ? down <= to.y() : down >= to.y()) {
                double across = from.x();
                while (by.x() > 0 ? across <= to.x() : across >= to.x()) {
                    if (!(runRoundWith(PairValue.of(across, down)) instanceof PairValue(double x, double y))) {
                        throw refuseCounterType();
                    }
                    across = x + by.x();
                    down = y;
                }
                down += by.y();
            }
            return last;
        });
    }

    Value countPlaces(RebolSeries start, int lastPlace, int by) {
        int end = Math.max(1, Math.min(lastPlace, start.storageLength() + 1));
        return LoopingNative.runLoop(() -> {
            RebolSeries here = start;
            long at = start.index();
            while (by > 0 ? at <= end : at >= end) {
                Value reached = runRoundWith(here.atIndex((int) at));
                if (!(reached instanceof RebolSeries moved) || !moved.datatype().equals(start.datatype())) {
                    throw Raised.of(EvaluationFailure.INVALID_TYPE, reached);
                }
                here = moved;
                at = (long) moved.index() + by;
            }
            return last;
        });
    }

    private Value runRoundWith(Value at) {
        counter.setBeneathAnyProtection(at);
        last = LoopingNative.runOneRoundCatchingContinue(evaluator, body, locals);
        return counter.value();
    }

    private Raised refuseCounterType() {
        return Raised.of(EvaluationFailure.INVALID_TYPE, counter.value().datatype());
    }

    private static long stepOrOverflow(long at, long by) {
        try {
            return Math.addExact(at, by);
        } catch (ArithmeticException overflowed) {
            throw Raised.of(EvaluationFailure.OVERFLOW);
        }
    }
}
