package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.domain.render.TextMeasurement;

public final class TheCarriedFont {

    private static final DefaultFont CARRIED = DefaultFont.readFrom(new ClasspathFiles());

    private TheCarriedFont() {
    }

    public static DefaultFont font() {
        return CARRIED;
    }

    public static TextMeasurement measurement() {
        return CARRIED.measurement();
    }
}
