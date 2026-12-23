package org.jebol.optional.pngfilter;

import org.jebol.domain.eval.GrantedServices;
import org.jebol.domain.eval.OptionalNatives;
import org.jebol.domain.value.DefaultNative;

import java.util.List;

public final class PngFilterPart implements OptionalNatives {

    @Override
    public String partName() {
        return "png-filter";
    }

    @Override
    public List<DefaultNative> make(GrantedServices granted) {
        return List.of(new FilterNative(), new UnfilterNative());
    }
}
