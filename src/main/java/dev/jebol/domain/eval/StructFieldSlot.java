package dev.jebol.domain.eval;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Slot;
import dev.jebol.domain.value.StructFieldType;
import dev.jebol.domain.value.StructValue;
import dev.jebol.domain.value.Value;

record StructFieldSlot(StructValue struct, Value field, Value held) implements Slot {

    boolean holdsCopiedWords() {
        return held instanceof AnyBlockValue
                && field instanceof AnyWordValue asked
                && struct.findFieldCalled(asked.spelling())
                        .filter(found -> found.type() instanceof StructFieldType.NamedWord)
                        .isPresent();
    }

    @Override
    public Value value() {
        return held;
    }

    @Override
    public void setValue(Value replacement) {
        StructPath.write(struct, field, replacement);
    }
}
