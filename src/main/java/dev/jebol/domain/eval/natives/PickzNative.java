package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BitsetValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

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
