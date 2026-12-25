package org.jebol.domain.render;

import org.jebol.adapter.host.DrawingJson;
import org.jebol.application.AnInterpreter;
import org.jebol.application.Bounds;
import org.jebol.application.Interpreter;
import org.jebol.application.TheCarriedFont;
import org.jebol.domain.host.HostService;
import org.jebol.domain.value.GobValue;
import org.jebol.domain.value.Lists;
import org.jebol.domain.value.ObjectValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AFontNamedAsAFixedWidthOneIsWrittenInItFromTheSourceTest {

    private final Interpreter interpreter = AnInterpreter.withBounds(
            Bounds.standard().grant(HostService.WINDOWS));

    private PaintList paintingOf(String gobBuiltBy) {
        interpreter.defineNewWordsIn(gobBuiltBy);
        GobValue gob = (GobValue) interpreter.run(gobBuiltBy).value();
        ObjectValue dialect = (ObjectValue) interpreter.run("system/dialects/draw").value();
        return PaintList.of(gob, dialect);
    }

    private PaintList paintingOfTheText(String richText) {
        return paintingOf(String.format("""
                labelled: make gob! [size: 400x40]
                labelled/text: compose [%s]
                labelled""", richText));
    }

    private List<FontFamily> familiesIn(PaintList painting) {
        return painting.instructions().stream()
                .filter(PaintInstruction.Writing.class::isInstance)
                .map(PaintInstruction.Writing.class::cast)
                .flatMap(writing -> writing.runs().stream())
                .map(TextRun::family)
                .collect(Lists.snapshot());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"courier new", "Courier New", "COURIER", "Consolas", "Menlo", "Monaco", "Lucida Console",
            "monospace", "Noto Sans Mono", "DejaVu Sans Mono", "mono"})
    @DisplayName("a name a fixed-width font goes by is written in the carried one")
    void takesTheFixedWidthFont(String name) {
        assertThat(familiesIn(paintingOfTheText(String.format("font (make object! [name: {%s}]) {x}", name))))
                .containsExactly(FontFamily.FIXED_WIDTH);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"{Arial}", "{Noto Sans}", "{Monotype Corsiva}", "{}", "_", "12"})
    @DisplayName("any other name is written in the ordinary font")
    void takesTheOrdinaryFont(String name) {
        assertThat(familiesIn(paintingOfTheText(String.format("font (make object! [name: %s]) {x}", name))))
                .containsExactly(FontFamily.PROPORTIONAL);
    }

    @Test
    @DisplayName("text that says no font is in the ordinary one")
    void isOrdinaryWithNoFont() {
        assertThat(familiesIn(paintingOf("make gob! [size: 200x40 text: {hello}]")))
                .containsExactly(FontFamily.PROPORTIONAL);
    }

    @Test
    @DisplayName("a font with no name leaves the choice as it was, and one with another name ends it")
    void keepsTheChoiceUntilAnotherName() {
        assertThat(familiesIn(paintingOfTheText("""
                {a} font (make object! [name: {courier new}]) {b}
                font (make object! [size: 20]) {c}
                font (make object! [name: {Arial}]) {d}""")))
                .containsExactly(FontFamily.PROPORTIONAL, FontFamily.FIXED_WIDTH,
                        FontFamily.FIXED_WIDTH, FontFamily.PROPORTIONAL);
    }

    @Test
    @DisplayName("DRAW's text command takes the name the same way")
    void drawsTextInIt() {
        assertThat(familiesIn(paintingOf("""
                drawn: make gob! [size: 200x40]
                drawn/draw: compose/deep [
                    text vectorial 0x0 200x40 [font (make object! [name: {courier new}]) {y}]]
                drawn""")))
                .containsExactly(FontFamily.FIXED_WIDTH);
    }

    @Test
    @DisplayName("what a page and an iPhone's screen are sent says which of the two fonts each piece is in")
    void tellsThePageWhichFont() {
        PaintList painting = paintingOfTheText("""
                {a} font (make object! [name: {courier new}]) {b}""");

        String written = DrawingJson.write(painting.calls(TheCarriedFont.measurement()), 400, 40);

        assertThat(written).containsSubsequence("""
                "text":"a",""", """
                "fixed-width":false,""", """
                "text":"b",""", """
                "fixed-width":true,""");
    }
}
