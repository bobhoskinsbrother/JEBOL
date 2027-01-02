package dev.jebol.domain.render;

import dev.jebol.domain.eval.DialectArguments;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.AnyDecimalValue;
import dev.jebol.domain.value.AnyStringValue;
import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.LogicValue;
import dev.jebol.domain.value.ObjectValue;
import dev.jebol.domain.value.PairValue;
import dev.jebol.domain.value.RefinementValue;
import dev.jebol.domain.value.TupleValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;

final class RichText {

    private static final Set<String> COMMANDS = Set.of(
            "bold", "b", "italic", "i", "underline", "u", "font", "para", "size", "shadow", "scroll", "drop",
            "anti-alias", "newline", "nl", "caret", "center", "left", "right");

    private final Deque<TextRun> earlierStyles = new ArrayDeque<>();
    private final List<TextRun> runs = new ArrayList<>();
    private final List<Integer> places = new ArrayList<>();

    private TextRun style;
    private TextLayout layout = TextLayout.STANDARD;
    private Optional<ClipRectangle> seenIn = Optional.empty();
    private Optional<ObjectValue> caretObject = Optional.empty();
    private List<Value> items = List.of();
    private int next;

    RichText(Colour penColour) {
        this.style = new TextRun("", penColour, PaintInstruction.Writing.ORDINARY_SIZE, false, false);
    }

    record Line(List<TextRun> runs, List<Integer> placeOfEachRun, TextLayout layout, TextCaret caret,
            Optional<ClipRectangle> seenIn) {

        Line(List<TextRun> runs, List<Integer> placeOfEachRun, TextLayout layout, TextCaret caret) {
            this(runs, placeOfEachRun, layout, caret, Optional.empty());
        }

        Optional<Integer> findRunAt(int placeInBlock) {
            int run = placeOfEachRun.indexOf(placeInBlock);
            return run < 0 ? Optional.empty() : Optional.of(run);
        }
    }

    Line lineIn(AnyBlockValue block) {
        items = block.remaining().stream().map(this::readVariable).collect(Lists.snapshot());
        while (next < items.size()) {
            int place = block.index() + next;
            obey(items.get(next++), place);
        }
        Line withoutCaret = new Line(List.copyOf(runs), List.copyOf(places), layout, TextCaret.NONE);
        return new Line(withoutCaret.runs(), withoutCaret.placeOfEachRun(), layout,
                caretObject.map(fields -> readCaretIn(fields, withoutCaret)).orElse(TextCaret.NONE), seenIn);
    }

    private Value readVariable(Value item) {
        return item instanceof WordValue word && !COMMANDS.contains(word.canonical())
                ? DialectArguments.withoutEvaluation().evaluate(word).orElse(word)
                : item;
    }

    private void obey(Value item, int place) {
        switch (item) {
            case AnyStringValue said -> write(said.text(), place);
            case TupleValue parts -> changeStyle(style.withColour(Colour.ofTuple(parts)));
            case IntegerValue(long magnitude) -> changeStyle(style.withSize(magnitude));
            case AnyWordValue command -> obeyWord(command, place);
            case ObjectValue fields -> takeFontIn(fields);
            default -> {
            }
        }
    }

    private void obeyWord(AnyWordValue command, int place) {
        switch (command.canonical()) {
            case "bold", "b" -> changeStyle(style.withBold(isTurnedOn(command)));
            case "italic", "i" -> changeStyle(style.withItalic(isTurnedOn(command)));
            case "underline", "u" -> changeStyle(style.withUnderline(isTurnedOn(command)));
            case "center", "left", "right" -> changeStyle(
                    style.withAlignment(TextAlignment.findAlignmentSpelt(command.canonical())));
            case "size" -> takeNext(AnyDecimalValue.class)
                    .ifPresent(asked -> changeStyle(style.withSize(roundToWholePixels(asked.quantity()))));
            case "font" -> takeNext(ObjectValue.class).ifPresent(this::takeFontIn);
            case "para" -> takeNext(ObjectValue.class).ifPresent(this::takeParaIn);
            case "caret" -> takeNext(ObjectValue.class).ifPresent(fields -> caretObject = Optional.of(fields));
            case "newline", "nl" -> write("\n", place);
            case "scroll" -> takeNext(PairValue.class).ifPresent(this::scrollBy);
            case "shadow" -> changeStyle(style.withShadow(makeShadow(takeShadowsParts())));
            case "drop" -> dropStyles(takeNext(IntegerValue.class).map(IntegerValue::magnitude).orElse(1L));
            default -> {
            }
        }
    }

    private void write(String text, int place) {
        runs.add(style.withText(text));
        places.add(place);
    }

    private void changeStyle(TextRun changed) {
        earlierStyles.push(style);
        style = changed;
    }

    private void dropStyles(long count) {
        for (long dropped = 0; dropped < count && !earlierStyles.isEmpty(); dropped++) {
            style = earlierStyles.pop();
        }
    }

    private boolean isTurnedOn(AnyWordValue command) {
        return !(command instanceof RefinementValue)
                && takeNext(LogicValue.class).map(LogicValue::truth).orElse(true);
    }

    private <T extends Value> Optional<T> takeNext(Class<T> wanted) {
        if (next < items.size() && wanted.isInstance(items.get(next))) {
            return Optional.of(wanted.cast(items.get(next++)));
        }
        return Optional.empty();
    }

    private List<Value> takeShadowsParts() {
        List<Value> parts = new ArrayList<>();
        List<Class<? extends Value>> wanted = new ArrayList<>(
                List.of(PairValue.class, TupleValue.class, IntegerValue.class));
        while (next < items.size() && wanted.removeIf(kind -> kind.isInstance(items.get(next)))) {
            parts.add(items.get(next++));
        }
        return parts;
    }

    private Optional<TextShadow> makeShadow(List<Value> parts) {
        Colour colour = findFirst(TupleValue.class, parts).map(Colour::ofTuple).orElse(Colour.BLACK);
        return findFirst(PairValue.class, parts)
                .map(offset -> new TextShadow(
                        roundToWholePixels(offset.x()), roundToWholePixels(offset.y()), colour))
                .filter(shadow -> shadow.across() != 0 || shadow.down() != 0);
    }

    private static <T extends Value> Optional<T> findFirst(Class<T> wanted, List<Value> parts) {
        return parts.stream().filter(wanted::isInstance).map(wanted::cast).findFirst();
    }

    private void scrollBy(PairValue offset) {
        layout = layout.withScroll(roundToWholePixels(offset.x()), roundToWholePixels(offset.y()));
    }

    private TextCaret readCaretIn(ObjectValue fields, Line line) {
        return new TextCaret(
                findPlaceNamedBy(readField(fields, "caret"), line),
                findPlaceNamedBy(readField(fields, "start"), line),
                findPlaceNamedBy(readField(fields, "end"), line));
    }

    private TextLines.RunAndCharacter findPlaceNamedBy(Optional<Value> field, Line line) {
        if (field.isEmpty() || !(field.get() instanceof AnyBlockValue pair) || pair.remaining().size() < 2) {
            return TextLines.RunAndCharacter.NOWHERE;
        }
        Optional<Integer> placeInBlock = switch (pair.remaining().get(0)) {
            case AnyBlockValue atString -> Optional.of(atString.index());
            case IntegerValue(long place) when place > 0 -> Optional.of((int) place);
            default -> Optional.empty();
        };
        Optional<Integer> character = switch (pair.remaining().get(1)) {
            case AnyStringValue atCaret -> Optional.of(atCaret.index() - 1);
            case IntegerValue(long place) when place > 0 -> Optional.of((int) place - 1);
            default -> Optional.empty();
        };
        Optional<Integer> run = placeInBlock.flatMap(line::findRunAt);
        return run.isPresent() && character.isPresent()
                ? new TextLines.RunAndCharacter(run.get(), character.get())
                : TextLines.RunAndCharacter.NOWHERE;
    }

    private void takeFontIn(ObjectValue fields) {
        TextRun asked = style;
        asked = readField(fields, "name", AnyStringValue.class)
                .map(name -> FontFamily.named(name.text())).map(asked::withFamily).orElse(asked);
        asked = readField(fields, "size").flatMap(this::readSizeIn).map(asked::withSize).orElse(asked);
        asked = readField(fields, "color", TupleValue.class).map(Colour::ofTuple).map(asked::withColour).orElse(asked);
        asked = readField(fields, "space", PairValue.class).map(PairValue::x).map(asked::withSpacing).orElse(asked);
        asked = asked.withShadow(readField(fields, "shadow").map(RichText::listParts).flatMap(this::makeShadow));
        changeStyle(readField(fields, "style").map(RichText::listParts).map(asked::withStylesNamed).orElse(asked));
    }

    private static List<Value> listParts(Value value) {
        return value instanceof AnyBlockValue several ? several.remaining() : List.of(value);
    }

    private void takeParaIn(ObjectValue fields) {
        readField(fields, "origin", PairValue.class).ifPresent(origin ->
                layout = layout.withOrigin(roundToWholePixels(origin.x()), roundToWholePixels(origin.y())));
        readField(fields, "margin", PairValue.class).ifPresent(margin ->
                layout = layout.withMargin(roundToWholePixels(margin.x()), roundToWholePixels(margin.y())));
        TextAlignment across = readField(fields, "align", AnyWordValue.class).map(AnyWordValue::canonical)
                .flatMap(TextAlignment::findAlignmentSpelt).orElse(TextAlignment.LEFT);
        TextVerticalAlignment down = readField(fields, "valign", AnyWordValue.class).map(AnyWordValue::canonical)
                .flatMap(TextVerticalAlignment::findAlignmentSpelt).orElse(TextVerticalAlignment.TOP);
        layout = layout.align(across, down);
        style = style.withAlignment(Optional.empty());
        readField(fields, "wrap?", LogicValue.class).ifPresent(wraps -> layout = layout.wrap(wraps.truth()));
        readField(fields, "scroll", PairValue.class).ifPresent(this::scrollBy);
        seenIn = readField(fields, "seen-in", AnyBlockValue.class).flatMap(this::makeRectangleBetween);
    }

    private Optional<ClipRectangle> makeRectangleBetween(AnyBlockValue corners) {
        return corners.remaining().size() == 2
                && corners.remaining().get(0) instanceof PairValue from
                && corners.remaining().get(1) instanceof PairValue to
                ? Optional.of(new ClipRectangle(roundToWholePixels(from.x()), roundToWholePixels(from.y()),
                        roundToWholePixels(to.x() - from.x()), roundToWholePixels(to.y() - from.y())))
                : Optional.empty();
    }

    private int roundToWholePixels(double measurement) {
        return (int) measurement;
    }

    private Optional<Double> readSizeIn(Value given) {
        return switch (given) {
            case IntegerValue(long magnitude) -> Optional.of((double) magnitude);
            case AnyDecimalValue number -> Optional.of(number.quantity());
            default -> Optional.empty();
        };
    }

    private Optional<Value> readField(ObjectValue fields, String name) {
        return fields.context().holds(name)
                ? Optional.of(fields.context().ownSlotFor(name).value())
                : Optional.empty();
    }

    private <T extends Value> Optional<T> readField(ObjectValue fields, String name, Class<T> wanted) {
        return readField(fields, name).filter(wanted::isInstance).map(wanted::cast);
    }
}
