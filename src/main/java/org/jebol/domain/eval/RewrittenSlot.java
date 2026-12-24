package org.jebol.domain.eval;

import org.jebol.domain.value.Slot;
import org.jebol.domain.value.Value;

final class RewrittenSlot implements Slot {

    private final Slot place;

    private Value held;

    RewrittenSlot(Slot place) {
        this.place = place;
        this.held = place.value();
    }

    @Override
    public Value value() {
        return held;
    }

    @Override
    public void setValue(Value replacement) {
        place.setValue(replacement);
        held = replacement;
    }
}
