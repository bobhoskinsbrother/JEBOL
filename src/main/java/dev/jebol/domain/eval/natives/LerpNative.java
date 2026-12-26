package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class LerpNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "lerp";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("value1", "value2", "fraction");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                arguments.get(0).partWayTo(arguments.get(1),
                        holdInsideJourney(
                                Comparison.asDouble(arguments.get(2))));
    }

    private double holdInsideJourney(double asked) {
        return Math.max(0, Math.min(1, asked));
    }
}
