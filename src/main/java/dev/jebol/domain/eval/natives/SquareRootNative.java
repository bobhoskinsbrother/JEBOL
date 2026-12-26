package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Comparison;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class SquareRootNative extends ArithmeticNative {

    @Override
    public String nativeName() {
        return "square-root";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsOnlyNumbers("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
        {
            Value left = arguments.get(0);
            return DecimalValue.of(Math.sqrt(Comparison.asDouble(left)));
        };
    }
    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of();
    }

}
