package dev.jebol.application;

import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.render.DefaultFontRenderer;
import dev.jebol.domain.render.FontFamily;
import dev.jebol.domain.render.TextExtent;
import dev.jebol.domain.render.TextMeasurement;
import dev.jebol.domain.render.TextRun;

public final class DefaultFont {

    private static final String WHERE_CARRIED_FONT_IS =
            "/dev/jebol/fonts/NotoSans-Regular.ttf";
    private static final String WHERE_FIXED_WIDTH_FONT_IS =
            "/dev/jebol/fonts/NotoSansMono-Regular.ttf";

    private record ReadFont(byte[] bytes, DefaultFontRenderer renderer) {
    }

    private final FilePort files;
    private final ReadFont proportional;
    private volatile ReadFont fixedWidth;

    private DefaultFont(FilePort files) {
        this.files = files;
        this.proportional = readFont(files, WHERE_CARRIED_FONT_IS);
    }

    public static DefaultFont readFrom(FilePort files) {
        return new DefaultFont(files);
    }

    private static ReadFont readFont(FilePort files, String where) {
        try {
            byte[] bytes = files.readBytes(where);
            return new ReadFont(bytes, DefaultFontRenderer.readFrom(bytes));
        } catch (FilePort.Denied missing) {
            throw new IllegalStateException(where + " is missing from the build", missing);
        }
    }

    public TextMeasurement measurement() {
        return this::textExtent;
    }

    private TextExtent textExtent(TextRun run) {
        return fontFor(run.family()).renderer().measure().textExtent(run);
    }

    public DefaultFontRenderer renderer() {
        return proportional.renderer();
    }

    public byte[] readFontBytes(FontFamily family) {
        return fontFor(family).bytes().clone();
    }

    private ReadFont fontFor(FontFamily family) {
        return family == FontFamily.FIXED_WIDTH ? readFixedWidthFontOnce() : proportional;
    }

    private ReadFont readFixedWidthFontOnce() {
        ReadFont read = fixedWidth;
        if (read == null) {
            read = readFont(files, WHERE_FIXED_WIDTH_FONT_IS);
            fixedWidth = read;
        }
        return read;
    }
}
