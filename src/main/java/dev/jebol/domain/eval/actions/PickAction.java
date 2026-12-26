package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.natives.PickingNative;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class PickAction extends PickingNative implements ActionValue {

    @Override
    public String nativeName() {
        return "pick";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsWhateverComesAlong("series", "index");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                pickFrom(arguments.get(0), arguments.get(1), evaluator);
    }
}
