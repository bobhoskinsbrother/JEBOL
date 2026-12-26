package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.ArithmeticNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class AbsoluteAction extends ArithmeticNative implements ActionValue {

    @Override
    public String nativeName() {
        return "absolute";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnythingMeasurable("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                arguments.get(0).makeAbsolute();
    }
}
