package org.jebol.optional.imagecodecs;

import org.jebol.domain.eval.OptionalNatives;
import org.jebol.domain.value.DefaultNative;

import java.util.List;

public final class ImageCodecsPart implements OptionalNatives {

    @Override
    public String partName() {
        return "image-codecs";
    }

    @Override
    public List<DefaultNative> make() {
        return List.of(new ImageNative());
    }
}
