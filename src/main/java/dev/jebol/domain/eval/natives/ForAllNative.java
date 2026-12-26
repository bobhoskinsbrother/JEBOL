package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class ForAllNative extends SteppingThroughNative {

    private static final IntegerValue ONE_AT_TIME = IntegerValue.of(1);

    @Override
    public String nativeName() {
        return "forall";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("word"), Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> walkBySteps(
                evaluator,
                (AnyWordValue) arguments.get(0),
                ONE_AT_TIME,
                (AnyBlockValue) arguments.get(1));
    }
}
