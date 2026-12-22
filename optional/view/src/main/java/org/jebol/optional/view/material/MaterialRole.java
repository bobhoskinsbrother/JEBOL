package org.jebol.optional.view.material;

import org.jebol.optional.view.material.google.DynamicColor;
import org.jebol.optional.view.material.google.MaterialDynamicColors;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.Function;

public enum MaterialRole {
    PRIMARY(MaterialDynamicColors::primary),
    ON_PRIMARY(MaterialDynamicColors::onPrimary),
    PRIMARY_CONTAINER(MaterialDynamicColors::primaryContainer),
    ON_PRIMARY_CONTAINER(MaterialDynamicColors::onPrimaryContainer),
    INVERSE_PRIMARY(MaterialDynamicColors::inversePrimary),
    PRIMARY_FIXED(MaterialDynamicColors::primaryFixed),
    PRIMARY_FIXED_DIM(MaterialDynamicColors::primaryFixedDim),
    ON_PRIMARY_FIXED(MaterialDynamicColors::onPrimaryFixed),
    ON_PRIMARY_FIXED_VARIANT(MaterialDynamicColors::onPrimaryFixedVariant),
    SECONDARY(MaterialDynamicColors::secondary),
    ON_SECONDARY(MaterialDynamicColors::onSecondary),
    SECONDARY_CONTAINER(MaterialDynamicColors::secondaryContainer),
    ON_SECONDARY_CONTAINER(MaterialDynamicColors::onSecondaryContainer),
    SECONDARY_FIXED(MaterialDynamicColors::secondaryFixed),
    SECONDARY_FIXED_DIM(MaterialDynamicColors::secondaryFixedDim),
    ON_SECONDARY_FIXED(MaterialDynamicColors::onSecondaryFixed),
    ON_SECONDARY_FIXED_VARIANT(MaterialDynamicColors::onSecondaryFixedVariant),
    TERTIARY(MaterialDynamicColors::tertiary),
    ON_TERTIARY(MaterialDynamicColors::onTertiary),
    TERTIARY_CONTAINER(MaterialDynamicColors::tertiaryContainer),
    ON_TERTIARY_CONTAINER(MaterialDynamicColors::onTertiaryContainer),
    TERTIARY_FIXED(MaterialDynamicColors::tertiaryFixed),
    TERTIARY_FIXED_DIM(MaterialDynamicColors::tertiaryFixedDim),
    ON_TERTIARY_FIXED(MaterialDynamicColors::onTertiaryFixed),
    ON_TERTIARY_FIXED_VARIANT(MaterialDynamicColors::onTertiaryFixedVariant),
    ERROR(MaterialDynamicColors::error),
    ON_ERROR(MaterialDynamicColors::onError),
    ERROR_CONTAINER(MaterialDynamicColors::errorContainer),
    ON_ERROR_CONTAINER(MaterialDynamicColors::onErrorContainer),
    BACKGROUND(MaterialDynamicColors::background),
    ON_BACKGROUND(MaterialDynamicColors::onBackground),
    SURFACE(MaterialDynamicColors::surface),
    ON_SURFACE(MaterialDynamicColors::onSurface),
    SURFACE_VARIANT(MaterialDynamicColors::surfaceVariant),
    ON_SURFACE_VARIANT(MaterialDynamicColors::onSurfaceVariant),
    SURFACE_DIM(MaterialDynamicColors::surfaceDim),
    SURFACE_BRIGHT(MaterialDynamicColors::surfaceBright),
    SURFACE_CONTAINER_LOWEST(MaterialDynamicColors::surfaceContainerLowest),
    SURFACE_CONTAINER_LOW(MaterialDynamicColors::surfaceContainerLow),
    SURFACE_CONTAINER(MaterialDynamicColors::surfaceContainer),
    SURFACE_CONTAINER_HIGH(MaterialDynamicColors::surfaceContainerHigh),
    SURFACE_CONTAINER_HIGHEST(MaterialDynamicColors::surfaceContainerHighest),
    INVERSE_SURFACE(MaterialDynamicColors::inverseSurface),
    INVERSE_ON_SURFACE(MaterialDynamicColors::inverseOnSurface),
    SURFACE_TINT(MaterialDynamicColors::surfaceTint),
    OUTLINE(MaterialDynamicColors::outline),
    OUTLINE_VARIANT(MaterialDynamicColors::outlineVariant),
    SHADOW(MaterialDynamicColors::shadow),
    SCRIM(MaterialDynamicColors::scrim);

    private final Function<MaterialDynamicColors, DynamicColor> definition;

    MaterialRole(Function<MaterialDynamicColors, DynamicColor> definition) {
        this.definition = definition;
    }

    public String word() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static MaterialRole fromWord(String word) {
        return Arrays.stream(values())
                .filter(role -> role.word().equals(word))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no Material role " + word));
    }

    DynamicColor definitionIn(MaterialDynamicColors colours) {
        return definition.apply(colours);
    }
}
