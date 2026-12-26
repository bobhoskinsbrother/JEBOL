package dev.jebol.domain.render;

import java.util.Locale;
import java.util.Set;

public enum FontFamily {
    PROPORTIONAL,
    FIXED_WIDTH;

    private static final Set<String> FIXED_WIDTH_NAMES = Set.of(
            "courier", "courier new", "consolas", "menlo", "monaco", "lucida console", "monospace", "mono");
    private static final String FIXED_WIDTH_ENDING = " mono";

    public static FontFamily named(String name) {
        String spelt = name.toLowerCase(Locale.ROOT).strip();
        return FIXED_WIDTH_NAMES.contains(spelt) || spelt.endsWith(FIXED_WIDTH_ENDING) ? FIXED_WIDTH : PROPORTIONAL;
    }
}
