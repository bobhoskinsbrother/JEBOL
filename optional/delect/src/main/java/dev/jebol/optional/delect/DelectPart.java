package dev.jebol.optional.delect;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.OptionalNatives;
import dev.jebol.domain.value.DefaultNative;

import java.util.List;

public final class DelectPart implements OptionalNatives {

    @Override
    public String partName() {
        return "delect";
    }

    @Override
    public List<DefaultNative> make(GrantedServices granted) {
        return List.of(new DelectNative());
    }
}
