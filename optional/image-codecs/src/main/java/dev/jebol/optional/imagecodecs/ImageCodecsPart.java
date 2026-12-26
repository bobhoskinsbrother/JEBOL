package dev.jebol.optional.imagecodecs;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.OptionalNatives;
import dev.jebol.domain.value.DefaultNative;

import java.util.List;

public final class ImageCodecsPart implements OptionalNatives {

    @Override
    public String partName() {
        return "image-codecs";
    }

    @Override
    public List<DefaultNative> make(GrantedServices granted) {
        return List.of(new ImageNative(granted));
    }
}
