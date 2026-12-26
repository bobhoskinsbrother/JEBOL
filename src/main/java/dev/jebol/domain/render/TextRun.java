package dev.jebol.domain.render;

import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.Value;

import java.util.List;
import java.util.Optional;

public record TextRun(String text, Colour colour, double size, boolean bold, boolean italic, double spacing,
                      FontFamily family, boolean underlined, Optional<TextShadow> shadow,
                      Optional<TextAlignment> align) {

    public TextRun(String text, Colour colour, double size, boolean bold, boolean italic) {
        this(text, colour, size, bold, italic, 0, FontFamily.PROPORTIONAL);
    }

    public TextRun(String text, Colour colour, double size, boolean bold, boolean italic, double spacing,
                   FontFamily family) {
        this(text, colour, size, bold, italic, spacing, family, false, Optional.empty(), Optional.empty());
    }

    public TextRun withText(String other) {
        return new TextRun(other, colour, size, bold, italic, spacing, family, underlined, shadow, align);
    }

    TextRun withColour(Colour other) {
        return new TextRun(text, other, size, bold, italic, spacing, family, underlined, shadow, align);
    }

    TextRun withSize(double other) {
        return new TextRun(text, colour, other, bold, italic, spacing, family, underlined, shadow, align);
    }

    TextRun withBold(boolean on) {
        return new TextRun(text, colour, size, on, italic, spacing, family, underlined, shadow, align);
    }

    TextRun withItalic(boolean on) {
        return new TextRun(text, colour, size, bold, on, spacing, family, underlined, shadow, align);
    }

    TextRun withUnderline(boolean on) {
        return new TextRun(text, colour, size, bold, italic, spacing, family, on, shadow, align);
    }

    TextRun withStylesNamed(List<Value> named) {
        return withBold(isAnySpelt("bold", named))
                .withItalic(isAnySpelt("italic", named))
                .withUnderline(isAnySpelt("underline", named));
    }

    private static boolean isAnySpelt(String spelling, List<Value> named) {
        return named.stream().anyMatch(word ->
                word instanceof AnyWordValue said && said.canonical().equals(spelling));
    }

    TextRun withSpacing(double other) {
        return new TextRun(text, colour, size, bold, italic, other, family, underlined, shadow, align);
    }

    TextRun withFamily(FontFamily other) {
        return new TextRun(text, colour, size, bold, italic, spacing, other, underlined, shadow, align);
    }

    TextRun withShadow(Optional<TextShadow> other) {
        return new TextRun(text, colour, size, bold, italic, spacing, family, underlined, other, align);
    }

    TextRun withAlignment(Optional<TextAlignment> other) {
        return new TextRun(text, colour, size, bold, italic, spacing, family, underlined, shadow, other);
    }

    public boolean isFixedWidth() {
        return family == FontFamily.FIXED_WIDTH;
    }

    public double spacingAfterEach(String measured) {
        return spacing * measured.codePointCount(0, measured.length());
    }
}
