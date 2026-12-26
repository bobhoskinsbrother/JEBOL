package dev.jebol.domain.eval.natives;

import dev.jebol.domain.eval.Evaluator;
import dev.jebol.domain.value.AnyFunctionValue;
import dev.jebol.domain.value.DefaultNative;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.PortValue;
import dev.jebol.domain.value.Value;

import java.util.List;

public abstract class PortWakingNative extends DefaultNative {

    protected boolean wakes(PortValue port, Value event, Evaluator evaluator) {
        if (!port.context().holds("awake")) {
            return true;
        }
        Value awake = port.context().ownSlotFor("awake").value();
        if (!(awake instanceof AnyFunctionValue)) {
            return true;
        }
        return evaluator.applyFunction(awake, List.of(event)) instanceof LogicValue(boolean truth)
                && truth;
    }
}
