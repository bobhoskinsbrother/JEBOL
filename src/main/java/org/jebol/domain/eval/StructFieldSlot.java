package org.jebol.domain.eval;

import org.jebol.domain.value.AnyBlockValue;
import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.Slot;
import org.jebol.domain.value.StructFieldType;
import org.jebol.domain.value.StructValue;
import org.jebol.domain.value.Value;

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
