package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.WordValue;

import java.util.List;
import java.util.Set;

public class ChangePoliciesNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "change-policies";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("policies", Set.of(ObjectValue.TYPE)),
                Parameter.of("asked", Set.of(WordValue.TYPE, BlockValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            evaluator.policies().change(arguments.get(0), arguments.get(1));
            return UnsetValue.unset();
        };
    }
}
