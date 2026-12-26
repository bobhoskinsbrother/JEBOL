package dev.jebol.debug.dap;

import dev.jebol.domain.eval.watch.Evaluation;
import dev.jebol.domain.eval.watch.NamedValue;
import dev.jebol.domain.eval.watch.PausedCall;
import dev.jebol.domain.eval.watch.WordScope;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.Context;
import dev.jebol.domain.value.ErrorValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Lists;
import dev.jebol.domain.value.MapValue;
import dev.jebol.domain.value.Molder;
import dev.jebol.domain.value.PathTargetWithFields;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.UnsetValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;

final class ShownValues {

    private static final int NOTHING_TO_OPEN = 0;
    private static final int LONGEST_IN_LIST = 200;
    private static final int LONGEST_IN_CONSOLE = 10_000;
    private static final int PAGED_FROM = 100;
    private static final int MOST_AT_ONCE = 1_000;
    private static final String CUT = "...";

    private record Part(String name, Value selector, Value value) {
    }

    private interface Opened {

        PausedCall call();

        int size();

        List<Part> list(int from, int to);

        Evaluation set(Part part, String source);
    }

    private final List<Opened> opened = new ArrayList<>();

    void forget() {
        opened.clear();
    }

    int openScope(PausedCall call, WordScope scope) {
        return open(new OpenedScope(call, scope));
    }

    Message evaluateInConsole(PausedCall call, String source) {
        return describe("result", call, requireValue(call.evaluate(source)), Molder::mold, LONGEST_IN_CONSOLE);
    }

    Optional<Message> findTrueValue(PausedCall call, String source) {
        Evaluation evaluation = call.evaluate(source);
        if (evaluation instanceof Evaluation.Halted) {
            return Optional.empty();
        }
        Value given = requireValue(evaluation);
        return given.isTruthy() && !(given instanceof UnsetValue)
                ? Optional.of(describe("result", call, given, Molder::mold, LONGEST_IN_CONSOLE))
                : Optional.empty();
    }

    Message evaluateInShort(PausedCall call, String source) {
        return describe("result", call, requireValue(call.evaluate(source)), Molder::moldFlat, LONGEST_IN_LIST);
    }

    Message pointAt(PausedCall call, String reading) {
        Value held = requireValue(call.evaluate(reading));
        if (held instanceof UnsetValue) {
            throw new IllegalArgumentException("it has no value");
        }
        return describe("result", call, held, Molder::moldFlat, LONGEST_IN_LIST);
    }

    List<Message> list(int reference, int start, int count) {
        Opened parts = find(reference);
        int size = parts.size();
        int from = Math.clamp(start, 0, size);
        int to = Math.min(size, from + (count > 0 ? count : MOST_AT_ONCE));
        List<Message> described = new ArrayList<>();
        for (Part part : parts.list(from, to)) {
            described.add(describeInList(parts.call(), part.value()).with("name", part.name()));
        }
        if (count == 0 && to < size) {
            described.add(Message.empty()
                    .with("name", CUT)
                    .with("value", (size - to) + " more")
                    .with("variablesReference", NOTHING_TO_OPEN));
        }
        return described;
    }

    Message set(int reference, String name, String source) {
        Opened parts = find(reference);
        Part chosen = parts.list(0, parts.size()).stream()
                .filter(part -> part.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("there is no " + name + " here"));
        return describeInList(parts.call(), requireValue(parts.set(chosen, source)));
    }

    private Message describeInList(PausedCall call, Value value) {
        return describe("value", call, value, Molder::moldFlat, LONGEST_IN_LIST);
    }

    private Message describe(String field, PausedCall call, Value value, Function<Value, String> molding, int longest) {
        Message described = Message.empty()
                .with(field, writeWithin(longest, value, molding))
                .with("type", value.datatype().spelling() + "!");
        Opened parts = openParts(call, value);
        int size = parts.size();
        if (size == 0) {
            return described.with("variablesReference", NOTHING_TO_OPEN);
        }
        Message withParts = described.with("variablesReference", open(parts));
        return value instanceof AnyBlockValue && size >= PAGED_FROM
                ? withParts.with("indexedVariables", size)
                : withParts;
    }

    private static Value requireValue(Evaluation evaluation) {
        return switch (evaluation) {
            case Evaluation.Gave gave -> gave.value();
            case Evaluation.Refused refused -> throw new IllegalArgumentException(refused.error().describe());
            case Evaluation.Halted halted -> throw new IllegalArgumentException("halted");
        };
    }

    private int open(Opened parts) {
        opened.add(parts);
        return opened.size();
    }

    private Opened find(int reference) {
        if (reference < 1 || reference > opened.size()) {
            throw new IllegalArgumentException("the script has gone on since that was shown");
        }
        return opened.get(reference - 1);
    }

    private static String writeWithin(int longest, Value value, Function<Value, String> molding) {
        try {
            String written = Molder.moldWithin(value, longest + 1, molding);
            return written.length() <= longest ? written : written.substring(0, longest) + CUT;
        } catch (Raised unwritable) {
            return "(" + unwritable.error().describe() + ")";
        }
    }

    private static Opened openParts(PausedCall call, Value value) {
        return switch (value) {
            case AnyBlockValue block -> new OpenedBlock(call, block);
            case MapValue map -> new OpenedMap(call, map);
            case ErrorValue error -> new OpenedFields(call, value, listFields(error));
            case PathTargetWithFields holder -> new OpenedFields(call, value, listFields(holder.context()));
            default -> new OpenedFields(call, value, List.of());
        };
    }

    private static List<NamedValue> listFields(ErrorValue error) {
        return error.fieldNames().stream()
                .flatMap(name -> error.readField(name).stream().map(value -> new NamedValue(name, value)))
                .collect(Lists.snapshot());
    }

    private static List<NamedValue> listFields(Context context) {
        return context.slots().stream()
                .filter(slot -> !slot.isHidden() && !context.isItsOwnSelf(slot))
                .map(slot -> new NamedValue(slot.spelling(), slot.value()))
                .collect(Lists.snapshot());
    }

    private static List<Part> asParts(List<NamedValue> named) {
        return named.stream()
                .map(each -> new Part(each.name(), WordValue.of(each.name()), each.value()))
                .collect(Lists.snapshot());
    }

    private record OpenedScope(PausedCall call, WordScope scope) implements Opened {

        @Override
        public int size() {
            return call.words(scope).size();
        }

        @Override
        public List<Part> list(int from, int to) {
            return asParts(call.words(scope).subList(from, to));
        }

        @Override
        public Evaluation set(Part part, String source) {
            return call.set(scope, part.name(), source);
        }
    }

    private record OpenedFields(PausedCall call, Value whole, List<NamedValue> fields) implements Opened {

        @Override
        public int size() {
            return fields.size();
        }

        @Override
        public List<Part> list(int from, int to) {
            return asParts(fields.subList(from, to));
        }

        @Override
        public Evaluation set(Part part, String source) {
            return call.setPart(whole, part.selector(), source);
        }
    }

    private record OpenedBlock(PausedCall call, AnyBlockValue block) implements Opened {

        @Override
        public int size() {
            return Math.max(0, block.storageLength() - block.index() + 1);
        }

        @Override
        public List<Part> list(int from, int to) {
            List<Value> items = block.remaining();
            return IntStream.range(from, to)
                    .mapToObj(at -> new Part(String.valueOf(at + 1), IntegerValue.of(at + 1L), items.get(at)))
                    .collect(Lists.snapshot());
        }

        @Override
        public Evaluation set(Part part, String source) {
            return call.setPart(block, part.selector(), source);
        }
    }

    private record OpenedMap(PausedCall call, MapValue map) implements Opened {

        @Override
        public int size() {
            return map.keys().size();
        }

        @Override
        public List<Part> list(int from, int to) {
            List<Value> keys = map.keys();
            List<Value> values = map.values();
            return IntStream.range(from, to)
                    .mapToObj(at -> new Part(
                            writeWithin(LONGEST_IN_LIST, keys.get(at), Molder::moldFlat), keys.get(at), values.get(at)))
                    .collect(Lists.snapshot());
        }

        @Override
        public Evaluation set(Part part, String source) {
            return call.setPart(map, part.selector(), source);
        }
    }
}
