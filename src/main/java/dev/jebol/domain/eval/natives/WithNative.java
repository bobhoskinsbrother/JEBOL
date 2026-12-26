package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Binder;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class WithNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "with";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("context", Set.of(ObjectValue.TYPE)),
                Parameter.of("body", Set.of(BlockValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> evaluator.evaluateOrRaise(
                Binder.bindFromHead((AnyBlockValue) arguments.get(1),
                        arguments.get(0).fieldsAsContext().orElseThrow(), Binder.ALL_WAY_DOWN),
                context);
    }
}
