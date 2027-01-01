package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.AnyFunctionValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.function.BooleanSupplier;

public abstract class PortWakingNative extends DefaultNative {

    protected boolean wakes(PortValue port, Value event, Evaluator evaluator) {
        if (!port.context().holds("awake")) {
            return true;
        }
        Value awake = port.context().ownSlotFor("awake").value();
        if (!(awake instanceof AnyFunctionValue)) {
            return true;
        }
        BooleanSupplier asking = () ->
                evaluator.applyFunction(awake, List.of(event)) instanceof LogicValue(boolean truth) && truth;
        return isEventPort(port) ? evaluator.handleEvent(asking) : asking.getAsBoolean();
    }

    protected static boolean isEventPort(PortValue port) {
        return port.schemeName().equals("event");
    }
}
