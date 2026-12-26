package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.ContinueSignal;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;

public class WhileNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "while";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("condition", BLOCK),
                Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            AnyBlockValue condition = (AnyBlockValue) arguments.get(0);
            AnyBlockValue body = (AnyBlockValue) arguments.get(1);
            return runLoop(() -> {
                Value last = NoneValue.none();
                while (isMet(condition, evaluator)) {
                    last = runOneRoundCatchingContinue(evaluator, body, evaluator.systemContext());
                }
                return last;
            });
        };
    }

    private boolean isMet(AnyBlockValue condition, Evaluator evaluator) {
        try {
            return isTrueForLoop(evaluator.evaluateOrRaise(condition, evaluator.systemContext()));
        } catch (ContinueSignal skipped) {
            return true;
        }
    }
}
