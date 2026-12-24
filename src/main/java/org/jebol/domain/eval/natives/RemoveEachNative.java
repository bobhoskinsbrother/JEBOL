package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.ContinueSignal;
import org.jebol.domain.eval.Evaluator;
import org.jebol.domain.eval.LoopSignal;
import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BlockValue;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.MapValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.VectorValue;

import java.util.List;
import java.util.Set;

public class RemoveEachNative extends LoopingNative {

    @Override
    public String nativeName() {
        return "remove-each";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.quoteSoftly("word"),
                Parameter.of("series", Set.of(BlockValue.TYPE, BinaryValue.TYPE,
                        StringValue.TYPE, MapValue.TYPE, VectorValue.TYPE)),
                Parameter.of("body", BLOCK));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("count");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            EachWalk walk = EachWalk.over(arguments.get(1), loopNamesIn(arguments.get(0)),
                    (AnyBlockValue) arguments.get(2), context);
            walk.refuseRemovalIfProtected();
            try {
                removeWanted(evaluator, walk);
            } catch (LoopSignal stopped) {
                if (stopped.carriesAnswer()) {
                    return stopped.answer();
                }
            } finally {
                walk.closeGap();
            }
            return refinements.contains("count")
                    ? IntegerValue.of(walk.countRemoved())
                    : arguments.get(1);
        };
    }

    private void removeWanted(Evaluator evaluator, EachWalk walk) {
        while (walk.hasMore()) {
            walk.beginRound();
            if (isWanted(evaluator, walk)) {
                walk.dropRound();
            } else {
                walk.keepRound();
            }
        }
    }

    private boolean isWanted(Evaluator evaluator, EachWalk walk) {
        try {
            return evaluator.evaluateOrRaise(walk.body(), walk.locals()).isTruthy();
        } catch (ContinueSignal skipped) {
            return false;
        }
    }
}
