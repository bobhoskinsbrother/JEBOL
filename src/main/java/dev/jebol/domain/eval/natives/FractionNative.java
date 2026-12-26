package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class FractionNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "fraction";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("number", Set.of(DecimalValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            double whole = Comparison.asDouble(arguments.get(0));
            return DecimalValue.of(whole - (long) whole);
        };
    }
}
