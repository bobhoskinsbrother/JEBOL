package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.NoneValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.Value;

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
