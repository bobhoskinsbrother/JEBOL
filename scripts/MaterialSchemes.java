import dynamiccolor.DynamicColor;
import dynamiccolor.DynamicScheme;
import dynamiccolor.MaterialDynamicColors;
import hct.Hct;
import scheme.SchemeTonalSpot;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

public final class MaterialSchemes {

    private static final List<Integer> SEEDS = List.of(
            0x6750A4, 0x0078D7, 0x000000, 0xFFFFFF, 0x808080, 0x010101, 0xFEFEFE,
            0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF,
            0x4285F4, 0xEA4335, 0xFBBC05, 0x34A853,
            0x7F6E00, 0x6B6B00, 0x8B8000, 0xA0A060,
            0xB3261E, 0x1E1E2E, 0xF5F0E6, 0x3C4696, 0xFFCD28,
            0x123456, 0x654321, 0x00AA88, 0xAA0088, 0x88AA00, 0xC0FFEE);

    private MaterialSchemes() {
    }

    public static void main(String[] arguments) {
        MaterialDynamicColors colours = new MaterialDynamicColors();
        Map<String, Function<MaterialDynamicColors, DynamicColor>> roles = roles();
        boolean isDark = arguments[0].equals("dark");
        StringBuilder table = new StringBuilder();
        for (int seed : SEEDS) {
            DynamicScheme scheme = new SchemeTonalSpot(Hct.fromInt(0xFF000000 | seed), isDark, 0.0);
            for (Map.Entry<String, Function<MaterialDynamicColors, DynamicColor>> role : roles.entrySet()) {
                int argb = role.getValue().apply(colours).getArgb(scheme);
                table.append(hex(seed)).append(' ').append(role.getKey()).append(' ')
                        .append(hex(argb & 0xFFFFFF)).append('\n');
            }
        }
        System.out.print(table);
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "%06X", rgb);
    }

    private static Map<String, Function<MaterialDynamicColors, DynamicColor>> roles() {
        Map<String, Function<MaterialDynamicColors, DynamicColor>> roles = new LinkedHashMap<>();
        roles.put("primary", MaterialDynamicColors::primary);
        roles.put("on-primary", MaterialDynamicColors::onPrimary);
        roles.put("primary-container", MaterialDynamicColors::primaryContainer);
        roles.put("on-primary-container", MaterialDynamicColors::onPrimaryContainer);
        roles.put("inverse-primary", MaterialDynamicColors::inversePrimary);
        roles.put("primary-fixed", MaterialDynamicColors::primaryFixed);
        roles.put("primary-fixed-dim", MaterialDynamicColors::primaryFixedDim);
        roles.put("on-primary-fixed", MaterialDynamicColors::onPrimaryFixed);
        roles.put("on-primary-fixed-variant", MaterialDynamicColors::onPrimaryFixedVariant);
        roles.put("secondary", MaterialDynamicColors::secondary);
        roles.put("on-secondary", MaterialDynamicColors::onSecondary);
        roles.put("secondary-container", MaterialDynamicColors::secondaryContainer);
        roles.put("on-secondary-container", MaterialDynamicColors::onSecondaryContainer);
        roles.put("secondary-fixed", MaterialDynamicColors::secondaryFixed);
        roles.put("secondary-fixed-dim", MaterialDynamicColors::secondaryFixedDim);
        roles.put("on-secondary-fixed", MaterialDynamicColors::onSecondaryFixed);
        roles.put("on-secondary-fixed-variant", MaterialDynamicColors::onSecondaryFixedVariant);
        roles.put("tertiary", MaterialDynamicColors::tertiary);
        roles.put("on-tertiary", MaterialDynamicColors::onTertiary);
        roles.put("tertiary-container", MaterialDynamicColors::tertiaryContainer);
        roles.put("on-tertiary-container", MaterialDynamicColors::onTertiaryContainer);
        roles.put("tertiary-fixed", MaterialDynamicColors::tertiaryFixed);
        roles.put("tertiary-fixed-dim", MaterialDynamicColors::tertiaryFixedDim);
        roles.put("on-tertiary-fixed", MaterialDynamicColors::onTertiaryFixed);
        roles.put("on-tertiary-fixed-variant", MaterialDynamicColors::onTertiaryFixedVariant);
        roles.put("error", MaterialDynamicColors::error);
        roles.put("on-error", MaterialDynamicColors::onError);
        roles.put("error-container", MaterialDynamicColors::errorContainer);
        roles.put("on-error-container", MaterialDynamicColors::onErrorContainer);
        roles.put("background", MaterialDynamicColors::background);
        roles.put("on-background", MaterialDynamicColors::onBackground);
        roles.put("surface", MaterialDynamicColors::surface);
        roles.put("on-surface", MaterialDynamicColors::onSurface);
        roles.put("surface-variant", MaterialDynamicColors::surfaceVariant);
        roles.put("on-surface-variant", MaterialDynamicColors::onSurfaceVariant);
        roles.put("surface-dim", MaterialDynamicColors::surfaceDim);
        roles.put("surface-bright", MaterialDynamicColors::surfaceBright);
        roles.put("surface-container-lowest", MaterialDynamicColors::surfaceContainerLowest);
        roles.put("surface-container-low", MaterialDynamicColors::surfaceContainerLow);
        roles.put("surface-container", MaterialDynamicColors::surfaceContainer);
        roles.put("surface-container-high", MaterialDynamicColors::surfaceContainerHigh);
        roles.put("surface-container-highest", MaterialDynamicColors::surfaceContainerHighest);
        roles.put("inverse-surface", MaterialDynamicColors::inverseSurface);
        roles.put("inverse-on-surface", MaterialDynamicColors::inverseOnSurface);
        roles.put("surface-tint", MaterialDynamicColors::surfaceTint);
        roles.put("outline", MaterialDynamicColors::outline);
        roles.put("outline-variant", MaterialDynamicColors::outlineVariant);
        roles.put("shadow", MaterialDynamicColors::shadow);
        roles.put("scrim", MaterialDynamicColors::scrim);
        return roles;
    }
}
