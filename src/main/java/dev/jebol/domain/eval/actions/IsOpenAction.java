package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Value;

public class IsOpenAction extends ActorFirstPortAction {

    public IsOpenAction(GrantedServices granted, Ports ports) {
        super(granted, ports);
    }

    @Override
    public String nativeName() {
        return "open?";
    }

    @Override
    Value answerHere(PortValue port, Evaluator evaluator) {
        return ports.isOpen(port);
    }
}
