package dev.jebol.domain.render;

import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BlockValue;
import dev.jebol.domain.value.GobStorage;
import dev.jebol.domain.value.GobValue;
import dev.jebol.domain.value.Value;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class GobText {

    private static final int PLAIN_STRINGS_PLACE = 1;

    private final GobValue gob;
    private final RichText.Line line;
    private final TextLines lines;

    public GobText(GobValue gob, TextMeasurement measure) {
        this.gob = gob;
        this.line = readLineFrom(gob);
        this.lines = new TextLines(line.runs(), measure, line.layout().measureRoomForEachLine(findGobsOwnBox()));
    }

    private RichText.Line readLineFrom(GobValue written) {
        return switch (written.storage().contentKind()) {
            case TEXT -> written.storage().readContentIfKind(GobStorage.Content.TEXT) instanceof AnyBlockValue rich
                    ? new RichText(Colour.BLACK).lineIn(rich)
                    : writeNothing();
            case STRING -> written.storage().readContentIfKind(GobStorage.Content.STRING) instanceof AnyStringValue plain
                    ? new RichText.Line(
                            List.of(new TextRun(plain.text(), Colour.BLACK,
                                    PaintInstruction.Writing.ORDINARY_SIZE, false, false)),
                            List.of(PLAIN_STRINGS_PLACE), TextLayout.STANDARD, TextCaret.NONE)
                    : writeNothing();
            default -> writeNothing();
        };
    }

    private RichText.Line writeNothing() {
        return new RichText.Line(List.of(), List.of(), TextLayout.STANDARD, TextCaret.NONE);
    }

    public TextLines lines() {
        return lines;
    }

    public TextLayout layout() {
        return line.layout();
    }

    public Placement findGobsOwnBox() {
        int wide = (int) Math.round(gob.storage().size().x());
        int high = (int) Math.round(gob.storage().size().y());
        return new Placement(0, 0, wide, high, ClipRectangle.coverWholeSurface(Math.max(1, wide), Math.max(1, high)),
                Placement.OPAQUE);
    }

    public int findRunAt(int placeInBlock) {
        return line.findRunAt(placeInBlock).orElse(line.runs().size());
    }

    public Optional<AnyBlockValue> findBlockAtCaret(TextLines.RunAndCharacter nearest) {
        if (nearest.isNowhere()) {
            return Optional.empty();
        }
        List<Value> copied = new ArrayList<>(readRichTextAsWritten());
        TextLines.RunAndCharacter caret = isBeforeNewlineWord(nearest, copied)
                ? findEndOfRun(nearest.run() - 1)
                : nearest;
        int place = line.placeOfEachRun().get(caret.run());
        if (copied.get(place - 1) instanceof AnyStringValue written) {
            copied.set(place - 1, written.atIndex(caret.character() + 1));
        }
        return Optional.of(BlockValue.of(copied).atIndex(place));
    }

    private boolean isBeforeNewlineWord(TextLines.RunAndCharacter caret, List<Value> written) {
        return caret.run() > 0 && caret.character() == 0
                && written.get(line.placeOfEachRun().get(caret.run()) - 1) instanceof AnyWordValue
                && line.runs().get(caret.run()).text().equals("\n");
    }

    private TextLines.RunAndCharacter findEndOfRun(int run) {
        String text = line.runs().get(run).text();
        return new TextLines.RunAndCharacter(run, text.codePointCount(0, text.length()));
    }

    private List<Value> readRichTextAsWritten() {
        Value content = gob.storage().contentKind() == GobStorage.Content.TEXT
                ? gob.storage().readContentIfKind(GobStorage.Content.TEXT)
                : gob.storage().readContentIfKind(GobStorage.Content.STRING);
        if (content instanceof AnyBlockValue rich) {
            return rich.storage().snapshot();
        }
        return List.of(content);
    }
}
