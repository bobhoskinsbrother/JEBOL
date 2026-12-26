package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.ActionSentToPort;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;

import java.util.List;
import java.util.Set;

public class OpenAction extends PortAction {

    public OpenAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "open";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("spec"),
                Parameter.belongTo("allow", "access", Set.of(BlockValue.TYPE)));
    }

    @Override
    public Set<String> refinementsDeclaredApart() {
        return Set.of("new", "read", "write", "seek", "allow");
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            PortValue port = ports.makePortFor(arguments.get(0), evaluator, context);
            return ActionSentToPort
                    .answerOnPort(port, this, arguments, refinements, evaluator)
                    .orElseGet(() -> ports.open(port, evaluator, refinements));
        };
    }
}
