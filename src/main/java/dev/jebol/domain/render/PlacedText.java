package dev.jebol.domain.render;

import dev.jebol.domain.value.Lists;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record PlacedText(
        List<PlacedLine> lines,
        List<PlacedPatch> selection,
        Optional<PlacedCaret> caret,
        List<PlacedPiece> shadows,
        List<PlacedUnderline> underlines) {

    public PlacedText {
        lines = List.copyOf(lines);
        selection = List.copyOf(selection);
        shadows = List.copyOf(shadows);
        underlines = List.copyOf(underlines);
    }

    public record PlacedLine(List<PlacedPiece> pieces) {

        public PlacedLine {
            pieces = List.copyOf(pieces);
        }
    }

    public record PlacedPiece(double across, double baseline, TextRun font, String text) {

        private Optional<PlacedPiece> findShadow() {
            return font.shadow().map(shadow -> new PlacedPiece(
                    across + shadow.across(), baseline + shadow.down(), font.withColour(shadow.colour()), text));
        }
    }

    public record PlacedPatch(double across, double top, double wide, double high) {

        PlacedPatch moveBy(double movedAcross, double movedDown) {
            return new PlacedPatch(across + movedAcross, top + movedDown, wide, high);
        }
    }

    public record PlacedCaret(double across, double top, double wide, double high, Colour colour) {
    }

    public record PlacedUnderline(PlacedPatch where, Colour colour, Optional<TextShadow> shadow) {

        Optional<PlacedUnderline> findShadow() {
            return shadow.map(cast -> new PlacedUnderline(
                    where.moveBy(cast.across(), cast.down()), cast.colour(), Optional.empty()));
        }
    }

    private static final double UNDERLINE_BELOW_BASELINE = 0.1;
    private static final double UNDERLINE_THICKNESS = 0.05;
    private static final double THINNEST_UNDERLINE = 1;

    public static final Colour COLOUR_SELECTION_IS_MARKED_IN = new Colour(170, 200, 245);

    private static final double CARET_WIDTH = 1;

    public static PlacedText of(PaintInstruction.Writing written, TextMeasurement measure) {
        Placement where = written.where();
        TextLayout layout = written.layout();
        TextLines lines = new TextLines(written.runs(), measure, layout.measureRoomForEachLine(where));
        List<PlacedLine> placed = placeLines(lines, layout, where);
        return new PlacedText(
                placed,
                findSelectionIn(written.caret(), lines, layout, where),
                findCaretIn(written, lines, layout, where),
                placed.stream().flatMap(line -> line.pieces().stream())
                        .flatMap(piece -> piece.findShadow().stream()).collect(Lists.snapshot()),
                placeUnderlines(lines, layout, where));
    }

    private static List<PlacedLine> placeLines(
            TextLines lines, TextLayout layout, Placement where) {

        List<PlacedLine> placed = new ArrayList<>();
        for (int index = 0; index < lines.lines().size(); index++) {
            TextLines.Line line = lines.lines().get(index);
            double along = lines.startOfLine(index, layout, where);
            double baseline = lines.lineTop(index, layout, where) + line.ascent();
            List<PlacedPiece> pieces = new ArrayList<>();
            for (TextLines.Piece piece : line.pieces()) {
                pieces.add(new PlacedPiece(along, baseline, piece.font(), piece.text()));
                along += piece.wide();
            }
            placed.add(new PlacedLine(pieces));
        }
        return placed;
    }

    private static List<PlacedUnderline> placeUnderlines(
            TextLines lines, TextLayout layout, Placement where) {

        List<PlacedUnderline> placed = new ArrayList<>();
        for (int index = 0; index < lines.lines().size(); index++) {
            TextLines.Line line = lines.lines().get(index);
            double along = lines.startOfLine(index, layout, where);
            double endOfPrint = along + line.wide();
            double baseline = lines.lineTop(index, layout, where) + line.ascent();
            for (TextLines.Piece piece : line.pieces()) {
                TextRun font = piece.font();
                double end = Math.min(along + piece.wide(), endOfPrint);
                if (font.underlined() && end > along) {
                    double top = baseline + font.size() * UNDERLINE_BELOW_BASELINE;
                    double high = Math.max(THINNEST_UNDERLINE, font.size() * UNDERLINE_THICKNESS);
                    placed.add(new PlacedUnderline(makePatch(along, top, end, top + high), font.colour(),
                            font.shadow()));
                }
                along += piece.wide();
            }
        }
        return placed;
    }

    private static List<PlacedPatch> findSelectionIn(
            TextCaret caret, TextLines lines, TextLayout layout, Placement where) {

        if (!caret.marksSelection()) {
            return List.of();
        }
        TextLines.CaretPlace from = lines.caretPlace(
                caret.selectionFrom().run(), caret.selectionFrom().character(), layout, where);
        TextLines.CaretPlace to = lines.caretPlace(
                caret.selectionTo().run(), caret.selectionTo().character(), layout, where);
        TextLines.CaretPlace first = from.top() < to.top()
                || (from.top() == to.top() && from.across() <= to.across()) ? from : to;
        TextLines.CaretPlace last = first == from ? to : from;
        if (first.top() == last.top()) {
            return List.of(makePatch(first.across(), first.top(), last.across(), first.top() + first.high()));
        }
        return List.of(
                makePatch(first.across(), first.top(), where.across() + where.wide(), first.top() + first.high()),
                makePatch(where.across(), first.top() + first.high(), where.across() + where.wide(), last.top()),
                makePatch(where.across(), last.top(), last.across(), last.top() + last.high()));
    }

    private static PlacedPatch makePatch(double left, double top, double right, double bottom) {
        return new PlacedPatch(left, top, Math.max(0, right - left), Math.max(0, bottom - top));
    }

    private static Optional<PlacedCaret> findCaretIn(
            PaintInstruction.Writing written, TextLines lines, TextLayout layout, Placement where) {

        TextCaret caret = written.caret();
        if (!caret.isShown()) {
            return Optional.empty();
        }
        TextLines.CaretPlace placed = lines.caretPlace(caret.run(), caret.character(), layout, where);
        Colour inked = caret.run() < written.runs().size()
                ? written.runs().get(caret.run()).colour()
                : Colour.BLACK;
        return Optional.of(new PlacedCaret(placed.across(), placed.top(),
                CARET_WIDTH, placed.high(), inked));
    }
}
