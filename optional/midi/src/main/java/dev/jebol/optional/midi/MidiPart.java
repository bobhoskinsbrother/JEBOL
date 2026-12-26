package dev.jebol.optional.midi;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.ports.OptionalSchemeActor;
import dev.jebol.domain.value.Value;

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
