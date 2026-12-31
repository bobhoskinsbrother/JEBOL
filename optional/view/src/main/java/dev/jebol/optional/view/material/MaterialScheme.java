package dev.jebol.optional.view.material;

import dev.jebol.domain.host.ColourScheme;
import dev.jebol.optional.view.material.google.DynamicScheme;
import dev.jebol.optional.view.material.google.Hct;
import dev.jebol.optional.view.material.google.MaterialDynamicColors;
import dev.jebol.optional.view.material.google.SchemeTonalSpot;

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

    public static MaterialScheme tonalSpot(int seedRgb, ColourScheme brightness) {
        return new MaterialScheme(new SchemeTonalSpot(Hct.fromInt(OPAQUE | (seedRgb & RGB)),
                brightness == ColourScheme.DARK, STANDARD_CONTRAST));
    }

    public int colour(MaterialRole role) {
        return role.definitionIn(COLOURS).getArgb(scheme) & RGB;
    }
}
