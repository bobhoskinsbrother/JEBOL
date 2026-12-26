package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Arithmetic;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class IntegerDivideNative extends ArithmeticNative {

    @Override
    public String nativeName() {
        return "integer-divide";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAllNumbers("dividend", "divisor");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                Arithmetic.divideWhole(arguments.get(0), arguments.get(1));
    }
}
