package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.LoopSignal;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.UnsetValue;
import org.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.List;

public class MapEachNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "map-each";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("word"),
                Parameter.of("series", BLOCK),
                Parameter.of("body", BLOCK));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> gather(evaluator,
                EachWalk.over(arguments.get(1), loopNamesIn(arguments.get(0)),
                        (AnyBlockValue) arguments.get(2), context));
    }

    private Value gather(Evaluator evaluator, EachWalk walk) {
        List<Value> gathered = new ArrayList<>();
        try {
            while (walk.hasMore()) {
                walk.beginRound();
                Value made = runOneRoundCatchingContinue(evaluator, walk.body(), walk.locals());
                if (!(made instanceof UnsetValue)) {
                    gathered.add(made);
                }
            }
        } catch (LoopSignal stopped) {
            if (stopped.carriesAnswer()) {
                return stopped.answer();
            }
        }
        return BlockValue.of(gathered);
    }
}
