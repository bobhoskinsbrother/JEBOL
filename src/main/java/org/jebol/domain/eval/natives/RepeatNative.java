package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.Datatype;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.RebolSeries;
import org.jebol.domain.value.TypesetValue;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class RepeatNative extends LoopingNative {

    private static final Set<Datatype> WHAT_REPEAT_COUNTS_BY = TypesetValue.NUMBER.membersAnd(
            TypesetValue.SERIES.membersAnd(PairValue.TYPE, NoneValue.TYPE)
                    .toArray(Datatype[]::new));

    @Override
    public String nativeName() {
        return "repeat";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("counter"),
                Parameter.of("count", WHAT_REPEAT_COUNTS_BY),
                Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (arguments.get(1) instanceof NoneValue nothing) {
                return nothing;
            }
            CountedLoop loop = new CountedLoop(evaluator, context,
                    (AnyWordValue) arguments.get(0), (AnyBlockValue) arguments.get(2));
            return switch (arguments.get(1)) {
                case PairValue grid -> loop.countPair(PairValue.of(1, 1), grid, PairValue.of(1, 1));
                case RebolSeries walked -> findSteppedSeries(walked)
                        .map(series -> loop.countPlaces(series, series.storageLength(), 1))
                        .orElseGet(NoneValue::none);
                case Value count -> loop.countWhole(1, readWholeNumber(count), 1);
            };
        };
    }
}
