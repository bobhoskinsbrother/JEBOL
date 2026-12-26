package dev.jebol.optional.imagenatives;

import dev.jebol.domain.eval.GrantedServices;
import dev.jebol.domain.eval.OptionalNatives;
import dev.jebol.domain.value.DefaultNative;

import java.util.List;

public final class ImageNativesPart implements OptionalNatives {

    @Override
    public String partName() {
        return "image-natives";
    }

    @Override
    public List<DefaultNative> make(GrantedServices granted) {
        return List.of(
                new HsvToRgbNative(), new RgbToHsvNative(), new ColorDistanceNative(), new ImageDiffNative(),
                new TintNative(), new LuminosityNative(), new GrayscaleNative(), new ResizeNative(),
                new PremultiplyNative(), new BlurNative());
    }

    @Override
    public List<String> addToCatalogue(String catalogue) {
        return catalogue.equals("filters") ? ResizeFilter.listNames() : List.of();
    }
}
