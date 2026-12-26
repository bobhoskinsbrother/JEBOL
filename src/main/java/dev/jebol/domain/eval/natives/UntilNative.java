package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.ContinueSignal;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;

public class UntilNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "until";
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
                Value last;
                do {
                    last = runRoundAgainOnContinue(evaluator, body);
                } while (!isTrueForLoop(last));
                return last;
            });
        };
    }

    private Value runRoundAgainOnContinue(Evaluator evaluator, AnyBlockValue body) {
        while (true) {
            try {
                return evaluator.evaluateOrRaise(body, evaluator.systemContext());
            } catch (ContinueSignal skipped) {
                continue;
            }
        }
    }
}
