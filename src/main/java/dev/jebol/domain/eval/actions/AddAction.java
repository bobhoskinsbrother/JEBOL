package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.Add;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;

public class AddAction extends ArithmeticNative implements ActionValue {
    @Override
    public String nativeName() {
        return "add";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAllNumbers("value1", "value2");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value left = arguments.get(0);
            Value right = arguments.get(1);
            return left.calculate(right, new Add());
        };
    }
}
