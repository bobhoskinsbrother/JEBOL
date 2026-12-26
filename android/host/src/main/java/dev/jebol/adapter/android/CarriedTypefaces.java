package dev.jebol.adapter.android;

import android.graphics.Typeface;

import dev.jebol.application.DefaultFont;
import dev.jebol.domain.render.FontFamily;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class CarriedTypefaces {

    private final DefaultFont font;
    private final Map<FontFamily, Typeface> faces = new ConcurrentHashMap<>();

    public CarriedTypefaces(DefaultFont font) {
        this.font = font;
    }

    Typeface faceFor(FontFamily family) {
        return faces.computeIfAbsent(family, wanted -> AndroidSurface.faceFrom(font.readFontBytes(wanted)));
    }
}
