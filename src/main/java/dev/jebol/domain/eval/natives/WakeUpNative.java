package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.RefinedCallable;
import dev.jebol.domain.eval.ports.Ports;
import dev.jebol.domain.value.EventValue;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.Parameter;
import dev.jebol.domain.value.PortValue;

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
