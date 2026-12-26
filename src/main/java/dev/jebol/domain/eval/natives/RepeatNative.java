package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.RebolSeries;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;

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
