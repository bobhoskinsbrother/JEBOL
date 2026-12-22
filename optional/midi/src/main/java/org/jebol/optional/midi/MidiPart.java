package org.jebol.optional.midi;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.ports.OptionalSchemeActor;
import org.jebol.domain.value.Value;

public final class MidiPart implements OptionalSchemeActor {

    @Override
    public String schemeName() {
        return "midi";
    }

    @Override
    public Value make(GrantedServices granted) {
        return new MidiSchemeActor(granted);
    }
}
