package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.NoneValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.Value;

import java.util.List;

public class ForEachNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "foreach";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("target"),
                Parameter.of("series"),
                Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            if (arguments.get(1) instanceof NoneValue nothing) {
                return nothing;
            }
            EachWalk walk = EachWalk.over(arguments.get(1), loopNamesIn(arguments.get(0)),
                    (AnyBlockValue) arguments.get(2), context);
            return runLoop(() -> {
                Value last = NoneValue.none();
                while (walk.hasMore()) {
                    walk.beginRound();
                    last = runOneRoundCatchingContinue(evaluator, walk.body(), walk.locals());
                }
                return last;
            });
        };
    }
}
