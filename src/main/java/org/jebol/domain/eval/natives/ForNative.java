package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Int32;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PercentValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

public class ForNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "for";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("counter"),
                Parameter.of("start"),
                Parameter.of("end"),
                Parameter.of("step"),
                Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> loopInSteps(
                new CountedLoop(evaluator, context, (AnyWordValue) arguments.get(0), (AnyBlockValue) arguments.get(4)),
                arguments.get(1), arguments.get(2), arguments.get(3));
    }

    private Value loopInSteps(CountedLoop loop, Value start, Value end, Value step) {
        Optional<RebolSeries> series = findSteppedSeries(start);
        if (series.isPresent()) {
            int by = Int32.read(step);
            return loop.countPlaces(series.orElseThrow(), readLastPlace(end), by);
        }
        if (start instanceof IntegerValue(long from)
                && end instanceof IntegerValue(long to)
                && step instanceof IntegerValue(long by)) {
            return loop.countWhole(from, to, by);
        }
        if (start instanceof PairValue from && end instanceof PairValue to && step instanceof PairValue by) {
            return loop.countPair(from, to, by);
        }
        return loop.countDecimal(readNumber(start), readNumber(end), readNumber(step));
    }

    private int readLastPlace(Value end) {
        return findSteppedSeries(end)
                .map(RebolSeries::index)
                .orElseGet(() -> Int32.readAtLeast(1, end));
    }

    private double readNumber(Value bound) {
        return switch (bound) {
            case IntegerValue(long whole) -> whole;
            case DecimalValue number -> number.quantity();
            case PercentValue share -> share.quantity();
            default -> throw Raised.of(EvaluationFailure.INVALID_ARG, bound);
        };
    }
}
