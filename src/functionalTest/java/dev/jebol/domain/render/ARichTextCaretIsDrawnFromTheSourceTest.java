package dev.jebol.domain.render;

import dev.jebol.application.Bounds;
import dev.jebol.application.AnInterpreter;
import dev.jebol.application.Interpreter;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.ObjectValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ARichTextCaretIsDrawnFromTheSourceTest {

    private final Interpreter interpreter = AnInterpreter.withBounds(
            Bounds.standard().grant(HostService.WINDOWS));

    private PaintInstruction.Writing writeTheLineFor(String caretFields) {
        String source = String.format("""
                text: copy {abcd}
                labelled: make gob! [size: 200x40]
                labelled/text: reduce [
                    'font make object! [shadow: 2x2]
                    'caret make object! [caret: none start: none end: none]
                    text
                ]
                the-caret: select labelled/text 'caret
                do bind [%s] the-caret
                labelled""", caretFields);
        interpreter.defineNewWordsIn(source);
        GobValue gob = (GobValue) interpreter.run(source).value();
        ObjectValue dialect = (ObjectValue) interpreter.run("system/dialects/draw").value();
        List<PaintInstruction.Writing> text = PaintList.of(gob, dialect).instructions().stream()
                .filter(PaintInstruction.Writing.class::isInstance)
                .map(PaintInstruction.Writing.class::cast).collect(Lists.snapshot());
        assertThat(text).hasSize(1);
        return Lists.first(text);
    }

    @Test
    @DisplayName("a caret set in the rich text is carried to the renderer, before the character it names")
    void carriesASetCaret() {
        TextCaret caret = writeTheLineFor("""
                caret: reduce [at labelled/text 5 at text 3] start: none end: none""").caret();

        assertThat(caret.isShown()).isTrue();
        assertThat(caret.run()).isZero();
        assertThat(caret.character()).isEqualTo(2);
        assertThat(caret.marksSelection()).isFalse();
    }

    @Test
    @DisplayName("a caret whose place is unset is not drawn, as the 2010 GUI leaves it while a field has no focus")
    void skipsAnUnsetCaret() {
        assertThat(writeTheLineFor("caret: [0 0] start: [0 0] end: [0 0]").caret().isShown()).isFalse();
    }

    @Test
    @DisplayName("a start and an end that differ mark the text between them")
    void carriesASelection() {
        TextCaret caret = writeTheLineFor("""
                caret: reduce [at labelled/text 5 at text 4]
                start: reduce [at labelled/text 5 at text 2]
                end: reduce [at labelled/text 5 at text 4]""").caret();

        assertThat(caret.marksSelection()).isTrue();
        assertThat(caret.selectionFrom()).isEqualTo(new TextLines.RunAndCharacter(0, 1));
        assertThat(caret.selectionTo()).isEqualTo(new TextLines.RunAndCharacter(0, 3));
    }

    @Test
    @DisplayName("a start and an end at the same place mark nothing")
    void marksNothingForAnEmptySelection() {
        assertThat(writeTheLineFor("""
                caret: reduce [at labelled/text 5 at text 2]
                start: reduce [at labelled/text 5 at text 2]
                end: reduce [at labelled/text 5 at text 2]""").caret().marksSelection()).isFalse();
    }

    @Test
    @DisplayName("the caret object is not a font, so the font's shadow before it still stands")
    void isNotReadAsAFont() {
        assertThat(Lists.first(writeTheLineFor("caret: [0 0] start: [0 0] end: [0 0]").runs()).shadow())
                .contains(new TextShadow(2, 2, Colour.BLACK));
    }

    @Test
    @DisplayName("a gob with no caret in its text draws none")
    void drawsNoneWithNoCaret() {
        String source = """
                make gob! [size: 100x20 text: {plain}]""";
        interpreter.defineNewWordsIn(source);
        GobValue gob = (GobValue) interpreter.run(source).value();
        PaintInstruction.Writing text = (PaintInstruction.Writing) Lists.first(PaintList.of(gob).instructions());

        assertThat(text.caret().isShown()).isFalse();
    }
}
