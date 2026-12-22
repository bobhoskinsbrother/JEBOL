package org.jebol.optional.view.material;

import org.jebol.optional.view.material.google.DynamicScheme;
import org.jebol.optional.view.material.google.Hct;
import org.jebol.optional.view.material.google.MaterialDynamicColors;
import org.jebol.optional.view.material.google.SchemeTonalSpot;

public final class MaterialScheme {

    public static final int BASELINE_SEED = 0x6750A4;
    private static final int OPAQUE = 0xFF000000;
    private static final int RGB = 0xFFFFFF;
    private static final double STANDARD_CONTRAST = 0.0;
    private static final MaterialDynamicColors COLOURS = new MaterialDynamicColors();

    private final DynamicScheme scheme;

    private MaterialScheme(DynamicScheme scheme) {
        this.scheme = scheme;
    }

    public static MaterialScheme tonalSpotLight(int seedRgb) {
        return new MaterialScheme(new SchemeTonalSpot(Hct.fromInt(OPAQUE | (seedRgb & RGB)), false, STANDARD_CONTRAST));
    }

    public int colour(MaterialRole role) {
        return role.definitionIn(COLOURS).getArgb(scheme) & RGB;
    }
}
