package dev.jebol.application;

import dev.jebol.domain.read.LibraryFile;
import dev.jebol.domain.read.TranscodeResult;
import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

final class LibrarySource {

    private LibrarySource() {
    }

    private static final Map<String, AnyBlockValue> READ_VALUES = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> CANNOT_BE_COPIED = new ConcurrentHashMap<>();

    private static final Map<String, LibraryOutline> OUTLINES = new ConcurrentHashMap<>();
    private static final Map<String, String> WAITING_TEXTS = new ConcurrentHashMap<>();

    static boolean readsAsRebol(String name, Supplier<String> source) {
        return READ_VALUES.containsKey(name) || CANNOT_BE_COPIED.containsKey(name)
                || read(name, source).values().isPresent();
    }

    static LibraryOutline outline(String name, Supplier<LibraryFile> file) {
        LibraryOutline known = OUTLINES.get(name);
        if (known != null) {
            return known;
        }
        LibraryOutline outline = LibraryOutline.of(file.get());
        OUTLINES.put(name, outline);
        return outline;
    }

    static Optional<String> waitingText(String name) {
        return Optional.ofNullable(WAITING_TEXTS.get(name));
    }

    static void keepWaitingText(String name, String text) {
        WAITING_TEXTS.put(name, text);
    }

    static TranscodeResult read(String name, Supplier<String> source) {
        if (CANNOT_BE_COPIED.containsKey(name)) {
            return Transcoder.transcode(source.get());
        }
        AnyBlockValue current = READ_VALUES.get(name);
        if (current != null) {
            return new TranscodeResult.Success((AnyBlockValue) newCopy(current));
        }
        TranscodeResult read = Transcoder.transcode(source.get());
        if (read.values().isEmpty()) {
            return read;
        }
        AnyBlockValue values = read.values().orElseThrow();
        if (cannotCopySeries(values)) {
            CANNOT_BE_COPIED.put(name, true);
            return read;
        }
        READ_VALUES.put(name, values);
        return new TranscodeResult.Success((AnyBlockValue) newCopy(values));
    }

    private static Value newCopy(Value value) {
        return switch (value) {
            case AnyBlockValue block -> copyBlock(block);
            case AnyStringValue text -> text.wrap(text.text());
            case BinaryValue octets -> new BinaryValue(new BinaryStorage(octets.octetsFromHere()), 1);
            case BitsetValue set -> copyBitset(set);
            case MapValue map -> copyMap(map);
            default -> scalar(value);
        };
    }

    private static Value copyBitset(BitsetValue set) {
        BitsetValue copy = BitsetValue.of(set.octets());
        copy = set.isComplemented() ? copy.complement() : copy;
        copy.changeProtection(set.protection());
        return copy;
    }

    private static Value copyMap(MapValue map) {
        List<Value> flattened = map.flatten();
        List<Value> members = new ArrayList<>(flattened.size());
        for (Value member : flattened) {
            members.add(newCopy(member));
        }
        MapValue copy = MapValue.of(members);
        copy.changeProtection(map.protection());
        return copy;
    }

    private static Value scalar(Value value) {
        return value;
    }

    private static AnyBlockValue copyBlock(AnyBlockValue block) {
        List<Value> items = new ArrayList<>(block.lengthFromHere());
        for (Value item : block.remaining()) {
            items.add(newCopy(item));
        }
        BlockStorage storage = new BlockStorage(items);
        storage.takeLineBreaksFrom(block.storage(), block.index());
        return block.wrap(storage);
    }

    private static final List<Class<? extends Value>> COPIED_WHOLE = List.of(
            BitsetValue.class, AnyStringValue.class, BinaryValue.class, IntegerValue.class, AnyDecimalValue.class,
            MoneyValue.class, CharacterValue.class, LogicValue.class, NoneValue.class, UnsetValue.class,
            DateValue.class, TimeValue.class, PairValue.class, TupleValue.class, AnyWordValue.class, Datatype.class);

    private static boolean cannotCopySeries(Value value) {
        return switch (value) {
            case AnyBlockValue block -> cannotCopyMembers(block.remaining());
            case MapValue map -> cannotCopyMembers(map.flatten());
            default -> COPIED_WHOLE.stream().noneMatch(kind -> kind.isInstance(value));
        };
    }

    private static boolean cannotCopyMembers(List<Value> members) {
        for (Value member : members) {
            if (cannotCopySeries(member)) { return true; }
        }
        return false;
    }
}
