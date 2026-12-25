package org.jebol.domain.render;

public record TextRun(String text, Colour colour, double size, boolean bold, boolean italic, double spacing,
                      FontFamily family) {

    public TextRun(String text, Colour colour, double size, boolean bold, boolean italic) {
        this(text, colour, size, bold, italic, 0, FontFamily.PROPORTIONAL);
    }

    public TextRun withText(String other) {
        return new TextRun(other, colour, size, bold, italic, spacing, family);
    }

    public boolean isFixedWidth() {
        return family == FontFamily.FIXED_WIDTH;
    }

    public double spacingAfterEach(String measured) {
        return spacing * measured.codePointCount(0, measured.length());
    }
}
