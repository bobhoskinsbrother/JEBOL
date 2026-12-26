package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.TypesetValue;
import dev.jebol.domain.value.Value;

import java.util.List;

public class LoopNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "loop";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("count", TypesetValue.NUMBER.members()),
                Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            long passes = readWholeNumber(arguments.get(0));
            AnyBlockValue body = (AnyBlockValue) arguments.get(1);
            return runLoop(() -> {
                Value last = NoneValue.none();
                for (long pass = 0; pass < passes; pass++) {
                    last = runOneRoundCatchingContinue(evaluator, body, evaluator.systemContext());
                }
                return last;
            });
        };
    }
}
