package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.ContinueSignal;
import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.LoopSignal;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.ReturnSignal;
import dev.jebol.domain.eval.ThrownSignal;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;
import java.util.Set;

public class ObjectNative extends DefaultNative {

    @Override
    public String nativeName() {
        return "object";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("spec", Set.of(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("only");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                makeObject((AnyBlockValue) arguments.get(0), !refinements.contains("only"),
                        evaluator, context);
    }

    private static ObjectValue makeObject(
            AnyBlockValue spec, boolean bindsNested, Evaluator evaluator, Context enclosing) {


        ObjectValue made = evaluator.makeFreshObjectWithin(enclosing);
        try {
            evaluator.evaluateInto(made, spec.head(), bindsNested);
        } catch (LoopSignal | ContinueSignal | ReturnSignal | ThrownSignal ignored) {
            return made;
        }
        return made;
    }
}
