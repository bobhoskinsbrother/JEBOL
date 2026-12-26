package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class ForeverNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "forever";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyBlockValue body = (AnyBlockValue) arguments.get(0);
            return runLoop(() -> {
                while (true) {
                    runOneRoundCatchingContinue(evaluator, body, context);
                }
            });
        };
    }
}
