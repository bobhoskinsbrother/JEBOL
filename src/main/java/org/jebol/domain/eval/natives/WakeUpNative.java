package org.jebol.domain.eval.natives;

import org.jebol.domain.eval.RefinedCallable;
import org.jebol.domain.eval.ports.Ports;
import org.jebol.domain.value.EventValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.Parameter;
import org.jebol.domain.value.PortValue;

import java.util.List;
import java.util.Set;

public class WakeUpNative extends PortWakingNative {

    private final Ports ports;

    public WakeUpNative(Ports ports) {
        this.ports = ports;
    }

    @Override
    public String nativeName() {
        return "wake-up";
    }

    @Override
    public List<Parameter> parametersAsWritten() {
        return List.of(
                Parameter.of("port", Set.of(PortValue.TYPE)),
                Parameter.of("event", Set.of(EventValue.TYPE)));
    }

    @Override
    public RefinedCallable behaviour() {
        return (arguments, evaluator, context, refinements) -> {
            PortValue port = (PortValue) arguments.get(0);
            ports.updateBeforeWaking(port, (EventValue) arguments.get(1));
            return LogicValue.of(wakes(port, arguments.get(1), evaluator));
        };
    }
}
