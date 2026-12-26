package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Slot;
import dev.jebol.domain.value.Value;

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
