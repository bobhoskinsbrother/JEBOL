package org.jebol.adapter.host;

import org.jebol.application.DefaultFont;
import org.jebol.domain.render.FontFamily;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class CarriedFaces {

    private final DefaultFont font;
    private final Map<FontFamily, Font> faces = new ConcurrentHashMap<>();

    public CarriedFaces(DefaultFont font) {
        this.font = font;
    }

    Font faceFor(FontFamily family) {
        return faces.computeIfAbsent(family, this::createFace);
    }

    private Font createFace(FontFamily family) {
        try {
            return Font.createFont(Font.TRUETYPE_FONT, new ByteArrayInputStream(font.readFontBytes(family)));
        } catch (FontFormatException | IOException unreadable) {
            throw new IllegalStateException(
                    "these bytes are not a font a toolkit can draw with", unreadable);
        }
    }
}
