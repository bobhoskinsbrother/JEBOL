package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class FlushAction extends DefaultNative implements ActionValue {

    @Override
    public String nativeName() {
        return "flush";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("port", Set.of(PortValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            evaluator.findOutput().flush();
            return arguments.get(0);
        };
    }
}
