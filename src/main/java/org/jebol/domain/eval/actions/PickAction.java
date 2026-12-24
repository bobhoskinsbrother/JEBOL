package org.jebol.domain.eval.actions;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.natives.PickingNative;
import org.jebol.domain.value.ActionValue;
import org.jebol.domain.value.Parameter;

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
