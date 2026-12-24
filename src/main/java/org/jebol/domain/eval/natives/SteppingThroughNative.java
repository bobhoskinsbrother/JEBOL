package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.ContextSlot;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Int32;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

public abstract class SteppingThroughNative extends LoopingNative {

    protected Value walkBySteps(Evaluator evaluator, AnyWordValue word, Value stepAsked, AnyBlockValue body) {
        ContextSlot slot = word.findBoundSlot();
        if (slot.value() instanceof NoneValue nothing) {
            return nothing;
        }
        RebolSeries start = findSteppedSeries(slot.value())
                .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_ARG, slot.value()));
        int step = Int32.read(stepAsked);
        return runLoop(() -> {
            Value last = walkFrom(evaluator, slot, start, step, body);
            slot.setBeneathAnyProtection(start);
            return last;
        });
    }

    private Value walkFrom(Evaluator evaluator, ContextSlot slot, RebolSeries start,
                           int step, AnyBlockValue body) {
        Value last = NoneValue.none();
        RebolSeries here = start;
        long at = countBackFromTail(start.index(), start, step);
        while (at >= 1 && at <= here.storageLength()) {
            slot.setBeneathAnyProtection(here.atIndex((int) at));
            last = runOneRoundCatchingContinue(evaluator, body, evaluator.systemContext());
            if (!(slot.value() instanceof RebolSeries moved) || !moved.datatype().equals(start.datatype())) {
                throw Raised.of(EvaluationFailure.INVALID_ARG, slot.value());
            }
            here = moved;
            at = countBackFromTail((long) moved.index() + step, moved, step);
        }
        return last;
    }

    private long countBackFromTail(long at, RebolSeries series, int step) {
        return step < 0 && at > series.storageLength() ? (long) series.storageLength() + 1 + step : at;
    }
}
