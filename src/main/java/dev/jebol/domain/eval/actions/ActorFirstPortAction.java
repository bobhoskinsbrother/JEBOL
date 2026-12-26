package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public abstract class ActorFirstPortAction extends PortAction {

    protected ActorFirstPortAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    abstract Value answerHere(PortValue port, Evaluator evaluator);

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(Parameter.of("port", Set.of(PortValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) ->
                answerHere((PortValue) arguments.get(0), evaluator);
    }
}
