package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Arithmetic;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class SubtractAction extends ArithmeticNative implements ActionValue {

    public String nativeName() {
        return "subtract";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAllNumbers("value1", "value2");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                Arithmetic.subtract(arguments.get(0), arguments.get(1));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of();
    }

}
