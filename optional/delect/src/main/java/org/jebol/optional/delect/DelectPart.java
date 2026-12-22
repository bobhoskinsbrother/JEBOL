package org.jebol.optional.delect;

import org.jebol.domain.eval.OptionalNatives;
import org.jebol.domain.value.DefaultNative;

import java.util.List;

public final class DelectPart implements OptionalNatives {

    @Override
    public String partName() {
        return "delect";
    }

    @Override
    public List<DefaultNative> make() {
        return List.of(new DelectNative());
    }
}
