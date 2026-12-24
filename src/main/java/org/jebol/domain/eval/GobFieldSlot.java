package org.jebol.domain.eval;

import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.Slot;
import org.jebol.domain.value.Value;

record GobFieldSlot(GobValue gob, AnyWordValue field, Value held) implements Slot {

    @Override
    public Value value() {
        return held;
    }

    @Override
    public void setValue(Value replacement) {
        GobPath.write(gob, field, replacement);
    }
}
