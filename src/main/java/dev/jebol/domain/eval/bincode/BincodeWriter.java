package dev.jebol.domain.eval.bincode;

import dev.jebol.domain.value.AnyWordValue;
import dev.jebol.domain.value.BinaryStorage;
import dev.jebol.domain.value.BinaryValue;
import dev.jebol.domain.value.EmailValue;
import dev.jebol.domain.value.EvaluationFailure;
import dev.jebol.domain.value.FileValue;
import dev.jebol.domain.value.IntegerValue;
import dev.jebol.domain.value.Raised;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.UrlValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

public final class BincodeWriter {

    private static final Map<String, Integer> FIRST_POSITION = Map.of("at", 1, "atz", 0);

    private static final Map<String, BincodeNumber> CLOCK = Map.of(
            "unixtime-now", new BincodeNumber(4, false, false),
            "unixtime-now-le", new BincodeNumber(4, false, true));

    private static final Set<String> INDEX = Set.of("index", "indexz");

    private final BincodeContext context;
    private final BincodeDialect dialect;
    private final BiConsumer<AnyWordValue, Value> setWord;
    private final LongSupplier secondsSinceEpoch;
    private final BinaryStorage storage;
    private int step;
    private int at;

    public BincodeWriter(BincodeContext context, BincodeDialect dialect,
                         BiConsumer<AnyWordValue, Value> setWord, LongSupplier secondsSinceEpoch) {
        this.context = context;
        this.dialect = dialect;
        this.setWord = setWord;
        this.secondsSinceEpoch = secondsSinceEpoch;
        this.storage = context.storage();
        this.at = context.writePosition();
    }

    public void write() {
        storage.extendThoughProtected(measureItems());
        try {
            writeItems();
        } finally {
            context.moveWriterTo(at);
        }
    }

    private long measureItems() {
        long longest = storage.length();
        long end = at;
        for (step = 0; step < dialect.size(); step++) {
            if (dialect.asWritten(step) instanceof SetWordValue naming) {
                measureSetWord(naming, end);
                continue;
            }
            Value item = dialect.withGetWordFetched(step);
            if (carriesItsOwnBytes(item)) {
                end += BincodeFields.octetsIn(item).length;
                continue;
            }
            String code = requireCode(item);
            if (CLOCK.containsKey(code)) {
                end += CLOCK.get(code).width();
            } else if (FIRST_POSITION.containsKey(code)) {
                longest = Math.max(longest, end);
                end = readPosition(code);
            } else {
                end += measureField(requireField(code), end);
            }
        }
        return Math.max(longest, end);
    }

    private void measureSetWord(SetWordValue naming, long end) {
        if (isIndexCode(step + 1)) {
            step++;
        } else {
            setWord.accept(naming, IntegerValue.of(end + 1));
        }
    }

    private boolean isIndexCode(int following) {
        return following < dialect.size()
                && dialect.asWritten(following) instanceof WordValue word
                && INDEX.contains(word.canonical());
    }

    private long measureField(BincodeField field, long end) {
        Value argument = readArgument();
        requireTaken(field.takes(argument));
        return field.measure(argument, end);
    }

    private void writeItems() {
        for (step = 0; step < dialect.size(); step++) {
            if (dialect.asWritten(step) instanceof SetWordValue naming) {
                setWord.accept(naming, IntegerValue.of(at + 1L));
                refuseIndexCode();
                continue;
            }
            Value item = dialect.withGetWordFetched(step);
            if (carriesItsOwnBytes(item)) {
                put(BincodeFields.octetsIn(item));
                continue;
            }
            String code = requireCode(item);
            if (CLOCK.containsKey(code)) {
                put(CLOCK.get(code).write(secondsSinceEpoch.getAsLong()));
            } else if (FIRST_POSITION.containsKey(code)) {
                at = readPosition(code);
            } else {
                writeField(requireField(code));
            }
        }
    }

    private void refuseIndexCode() {
        if (isIndexCode(step + 1)) {
            throw Raised.of(EvaluationFailure.INVALID_ARG,
                    dialect.asWritten(Math.min(step + 2, dialect.size() - 1)));
        }
    }

    private void writeField(BincodeField field) {
        Value argument = readArgument();
        requireTaken(field.takes(argument));
        put(field.write(argument, at));
    }

    private void put(byte[] octets) {
        storage.overwriteThoughProtected(at + 1, octets);
        at += octets.length;
    }

    private static boolean carriesItsOwnBytes(Value item) {
        return item instanceof BinaryValue
                || item instanceof StringValue
                || item instanceof FileValue
                || item instanceof UrlValue
                || item instanceof EmailValue;
    }

    private int readPosition(String code) {
        Value argument = readArgument();
        requireTaken(argument instanceof IntegerValue);
        long position = (long) BincodeFields.requireThirtyTwoBits(argument) - FIRST_POSITION.get(code);
        if (position < 0) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, argument);
        }
        return (int) position;
    }

    private Value readArgument() {
        if (step + 1 == dialect.size()) {
            throw refuseItem();
        }
        step++;
        return dialect.withGetWordOrPathFetched(step);
    }

    private String requireCode(Value item) {
        if (item instanceof WordValue word) {
            return word.canonical();
        }
        throw refuseItem();
    }

    private BincodeField requireField(String code) {
        Optional<BincodeField> field = BincodeFields.named(code);
        if (field.isEmpty()) {
            throw refuseItem();
        }
        return field.get();
    }

    private void requireTaken(boolean taken) {
        if (!taken) {
            throw refuseItem();
        }
    }

    private Raised refuseItem() {
        return Raised.of(EvaluationFailure.DIALECT, WordValue.of("bincode"), dialect.asWritten(step));
    }
}
