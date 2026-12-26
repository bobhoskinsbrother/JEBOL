package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.DecimalValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.AnyWordValue;

import java.util.List;
import java.util.Set;

public class ForSkipNative extends SteppingThroughNative {

    @Override
    public String nativeName() {
        return "forskip";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("word"),
                Parameter.of("size", Set.of(IntegerValue.TYPE, DecimalValue.TYPE)),
                Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> walkBySteps(
                evaluator,
                (AnyWordValue) arguments.get(0),
                arguments.get(1),
                (AnyBlockValue) arguments.get(2));
    }
}
