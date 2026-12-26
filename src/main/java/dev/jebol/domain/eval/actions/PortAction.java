package dev.jebol.domain.eval.actions;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.PortRequest;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.eval.natives.HostNative;
import dev.jebol.domain.value.ActionValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Set;

public abstract class PortAction extends HostNative implements ActionValue {

    protected final Ports ports;

    protected PortAction(GrantedServices granted, Ports ports) {
        super(granted);
        this.ports = ports;
    }

    protected PortRequest readRequest(List<Value> arguments, Set<String> refinements) {
        return new PortRequest(
                refinementArgument("part", 0, arguments, refinements),
                refinementArgument("seek", 0, arguments, refinements),
                refinements);
    }
}
