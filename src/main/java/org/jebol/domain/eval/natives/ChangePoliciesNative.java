package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.DefaultNative;
import org.jebol.domain.value.ObjectValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.WordValue;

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
