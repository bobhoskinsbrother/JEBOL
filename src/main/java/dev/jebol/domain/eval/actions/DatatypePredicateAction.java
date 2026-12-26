package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.Datatype;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;

import java.util.List;

public class DatatypePredicateAction extends DefaultNative implements ActionValue {

    private final Datatype asked;

    public DatatypePredicateAction(Datatype asked) {
        this.asked = asked;
    }

    @Override
    public String nativeName() {
        return asked.spelling() + "?";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return acceptsAnyType("value");
    }

    @Override
    public boolean reachesPortActor() {
        return false;
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                LogicValue.of(arguments.get(0).datatype() == asked);
    }
}
