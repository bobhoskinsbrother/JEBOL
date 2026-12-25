package org.jebol.adapter.web;

import org.jebol.domain.render.FontFamily;
import org.jebol.domain.render.TextExtent;
import org.jebol.domain.render.TextMeasurement;
import org.jebol.domain.render.TextRun;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSProperty;
import org.teavm.jso.core.JSPromise;

import java.util.EnumSet;
import java.util.Set;

final class BrowserTextMeasurement implements TextMeasurement {

    private final Set<FontFamily> loaded = EnumSet.noneOf(FontFamily.class);

    @Override
    public TextExtent textExtent(TextRun run) {
        if (!loaded.contains(run.family())) {
            loadCarriedFont(run.isFixedWidth()).await();
            loaded.add(run.family());
        }
        Measured measured = measureInWorker(
                run.text(), run.size(), run.bold(), run.italic(), run.isFixedWidth());
        return new TextExtent(measured.getWide(), measured.getAscent(), measured.getDescent());
    }

    interface Measured extends JSObject {

        @JSProperty
        double getWide();

        @JSProperty
        double getAscent();

        @JSProperty
        double getDescent();
    }

    @JSBody(params = "isFixedWidth", script = "return jebolLoadCarriedFont(isFixedWidth);")
    private static native JSPromise<JSObject> loadCarriedFont(boolean isFixedWidth);

    @JSBody(params = {"text", "size", "bold", "italic", "isFixedWidth"},
            script = "return jebolMeasureText(text, size, bold, italic, isFixedWidth);")
    private static native Measured measureInWorker(
            String text, double size, boolean bold, boolean italic, boolean isFixedWidth);
}
