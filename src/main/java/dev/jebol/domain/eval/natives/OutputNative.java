package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.*;

import java.util.List;

public abstract class OutputNative extends DefaultNative {

    protected abstract void write(OutputPort output, String text);

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("value");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            write(evaluator.findOutput(), writeForOutput(arguments.get(0), evaluator));
            return UnsetValue.unset();
        };
    }

    private String writeForOutput(Value value, Evaluator evaluator) {
        return Molder.form(value instanceof BlockValue block
                ? BlockValue.of(evaluator.evaluateEachOrRaise(block, evaluator.systemContext()))
                : value);
    }
}
