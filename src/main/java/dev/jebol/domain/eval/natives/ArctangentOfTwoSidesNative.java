package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class ArctangentOfTwoSidesNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "atan2";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("y", Set.of(DecimalValue.TYPE)),
                Parameter.of("x", Set.of(DecimalValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> DecimalValue.of(
                Math.atan2(Comparison.asDouble(arguments.get(0)),
                        Comparison.asDouble(arguments.get(1))));
    }
}
