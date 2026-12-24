package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public class PickzNative extends PickingNative {

    @Override
    public String nativeName() {
        return "pickz";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("series"),
                Parameter.of("index", Set.of(IntegerValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            Value subject = arguments.get(0);
            long fromNought = ((IntegerValue) arguments.get(1)).magnitude();
            boolean countsFromOne = fromNought >= 0 && !(subject instanceof BitsetValue);
            return pickBy(subject, IntegerValue.of(countsFromOne ? fromNought + 1 : fromNought));
        };
    }
}
