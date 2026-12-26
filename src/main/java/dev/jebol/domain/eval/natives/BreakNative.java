package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.LoopSignal;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.TypesetValue;

import java.util.List;
import java.util.Set;

public class BreakNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "break";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.belongTo("return", "value", TypesetValue.ANY_TYPE.members()));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("return");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            throw refinements.contains("return") && !arguments.isEmpty()
                    ? LoopSignal.breakWith(arguments.get(0))
                    : LoopSignal.breaking();
        };
    }
}
