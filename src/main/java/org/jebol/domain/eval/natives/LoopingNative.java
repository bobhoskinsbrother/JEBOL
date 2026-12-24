package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.ContinueSignal;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.LoopSignal;
import org.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public abstract class LoopingNative extends DefaultNative {

    protected static final Set<Datatype> BLOCK = Set.of(BlockValue.TYPE);

    protected static Value runLoop(Supplier<Value> rounds) {
        try {
            return rounds.get();
        } catch (LoopSignal stopped) {
            return stopped.answer();
        }
    }

    protected static Value runOneRoundCatchingContinue(
            Evaluator evaluator, AnyBlockValue body, Context where) {
        try {
            return evaluator.evaluateOrRaise(body, where);
        } catch (ContinueSignal skipped) {
            return UnsetValue.unset();
        }
    }

    protected static boolean isTrueForLoop(Value tested) {
        if (tested instanceof UnsetValue) {
            throw Raised.of(EvaluationFailure.NO_RETURN);
        }
        return tested.isTruthy();
    }

    protected static Optional<RebolSeries> findSteppedSeries(Value value) {
        return value instanceof RebolSeries series
                && !(value instanceof HashValue) && !(value instanceof GobValue)
                ? Optional.of(series)
                : Optional.empty();
    }

    protected static long readWholeNumber(Value count) {
        return switch (count) {
            case IntegerValue(long whole) -> whole;
            case AnyDecimalValue number -> (long) number.quantity();
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, count);
        };
    }

    protected static List<AnyWordValue> loopNamesIn(Value target) {
        if (!(target instanceof AnyBlockValue block)) {
            if (target instanceof AnyWordValue single) {
                return List.of(single);
            }
            throw Raised.of(EvaluationFailure.INVALID_ARG, target);
        }
        if (block.lengthFromHere() == 0) {
            throw Raised.of(EvaluationFailure.INVALID_ARG, block);
        }
        List<AnyWordValue> names = new ArrayList<>(block.lengthFromHere());
        for (Value item : block.remaining()) {
            names.add(requireLoopName(item));
        }
        return List.copyOf(names);
    }

    private static AnyWordValue requireLoopName(Value item) {
        return switch (item) {
            case WordValue takesValue -> takesValue;
            case SetWordValue standsAtPosition -> standsAtPosition;
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, item);
        };
    }
}
