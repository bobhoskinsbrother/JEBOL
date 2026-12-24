package org.jebol.domain.eval.bincode;

import org.jebol.domain.value.AnyWordValue;
import org.jebol.domain.value.BinaryStorage;
import org.jebol.domain.value.BinaryValue;
import org.jebol.domain.value.BitsetValue;
import org.jebol.domain.value.DecimalValue;
import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.LogicValue;
import org.jebol.domain.value.Raised;
import org.jebol.domain.value.SetWordValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.TupleValue;
import org.jebol.domain.value.Value;
import org.jebol.domain.value.WordValue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class BincodeReader {

    private static final int FIRST_BIT = 0x80;
    private static final int OCTET = 0xFF;
    private static final int LENGTH_FOLLOWS = 0x7F;
    private static final int SEVEN_BITS = 7;
    private static final long THIRTY_TWO_BITS = 0xFFFF_FFFFL;
    private static final double FIXED_BITS_UNIT = 65536.0;
    private static final float FIXED16_UNIT = 65536.0f;
    private static final float FIXED8_UNIT = 256.0f;
    private static final BincodeNumber FIXED8 = new BincodeNumber(2, false, true);
    private static final BincodeNumber FIXED16 = new BincodeNumber(4, false, true);

    private final BincodeContext context;
    private final BincodeDialect dialect;
    private final BiConsumer<AnyWordValue, Value> setWord;
    private final Consumer<Value> keep;
    private final BinaryStorage storage;
    private final List<AnyWordValue> wordsWaiting = new ArrayList<>();
    private int step;
    private int at;
    private int mask;

    public BincodeReader(BincodeContext context, BincodeDialect dialect,
                         BiConsumer<AnyWordValue, Value> setWord, Consumer<Value> keep) {
        this.context = context;
        this.dialect = dialect;
        this.setWord = setWord;
        this.keep = keep;
        this.storage = context.storage();
        this.at = context.readPosition();
        this.mask = context.bitMask();
    }

    public void read() {
        try {
            for (step = 0; step < dialect.size(); step++) {
                readItem(dialect.asWritten(step));
            }
        } finally {
            if (at != context.readPosition()) {
                context.moveReaderTo(at);
            }
        }
    }

    private void readItem(Value item) {
        switch (item) {
            case SetWordValue naming -> wordsWaiting.add(naming);
            case BinaryValue expected -> give(LogicValue.of(skipWhenSame(expected.octetsFromHere())));
            case WordValue word -> readCode(word, word.canonical());
            default -> throw refuseItem();
        }
    }

    private void give(Value value) {
        wordsWaiting.forEach(word -> setWord.accept(word, value));
        wordsWaiting.clear();
        keep.accept(value);
    }

    private boolean skipWhenSame(byte[] expected) {
        if (expected.length > countLeft()
                || !Arrays.equals(expected, storage.copyOctets(at + 1, expected.length))) {
            return false;
        }
        at += expected.length;
        return true;
    }

    private void readCode(WordValue code, String name) {
        Optional<BincodeNumber> number = BincodeNumber.readBy(name);
        Optional<BincodeFloat> fraction = BincodeFloat.named(name);
        Optional<BincodeNumber> length = BincodeNumber.lengthReadBy(name);
        if (number.isPresent()) {
            give(IntegerValue.of(readNumber(code, number.get())));
        } else if (fraction.isPresent()) {
            give(DecimalValue.of(fraction.get().read(take(code, fraction.get().width()))));
        } else if (length.isPresent()) {
            give(readCountedBytes(code, length.get()));
        } else {
            readOtherCode(code, name);
        }
    }

    private void readOtherCode(WordValue code, String name) {
        switch (name) {
            case "at" -> moveTo(readCount() - 1L);
            case "atz" -> moveTo(readCount());
            case "skip" -> moveTo(at + (long) readCount());
            case "pad" -> padTo(readCount());
            case "skipbits" -> skipBits(readCount());
            case "align" -> alignToByte();
            case "crop" -> cropBytesRead();
            case "index" -> give(IntegerValue.of(at + 1L));
            case "indexz" -> give(IntegerValue.of(at));
            case "length" -> give(IntegerValue.of(readLength(code)));
            case "length?" -> give(IntegerValue.of(countLeft()));
            case "ub" -> give(IntegerValue.of(readBits(readCount())));
            case "sb" -> give(IntegerValue.of(readSignedBits(readCount())));
            case "fb" -> give(DecimalValue.of(readSignedBits(readCount()) / FIXED_BITS_UNIT));
            case "bit" -> give(LogicValue.of(readBit(code)));
            case "not-bit" -> give(LogicValue.of(!readBit(code)));
            case "encodedu32" -> give(IntegerValue.of(readSevenBits(code) & THIRTY_TWO_BITS));
            case "encodedu64" -> give(IntegerValue.of(readSevenBits(code)));
            case "vint" -> give(IntegerValue.of(readVariableNumber(code)));
            case "bitset8" -> give(BitsetValue.of(take(code, 1)));
            case "bitset16" -> give(BitsetValue.of(take(code, 2)));
            case "bitset32" -> give(BitsetValue.of(take(code, 4)));
            case "tuple3" -> give(readTuple(code, 3));
            case "tuple4" -> give(readTuple(code, 4));
            case "fixed8" -> give(DecimalValue.of(readNumber(code, FIXED8) / FIXED8_UNIT));
            case "fixed16" -> give(DecimalValue.of(readNumber(code, FIXED16) / FIXED16_UNIT));
            case "msdos-time" -> give(DosClock.readTime(take(code, 2)));
            case "msdos-date" -> give(DosClock.readDate(take(code, 2)));
            case "msdos-datetime" -> give(DosClock.readDateTime(take(code, 4)));
            case "string" -> give(readZeroEndedText(code));
            case "bytes" -> give(BinaryValue.ofBytes(takeCounted(code)));
            case "string-bytes" -> give(StringValue.of(textBeforeZero(takeCounted(code))));
            case "octal-bytes" -> give(IntegerValue.of(readOctal(takeCounted(code))));
            default -> throw refuseItem();
        }
    }

    private int countLeft() {
        return storage.length() - at;
    }

    private void requireLeft(Value named, long wanted) {
        if (wanted < 0 || wanted > countLeft()) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, named);
        }
    }

    private byte[] take(Value named, int howMany) {
        requireLeft(named, howMany);
        byte[] octets = storage.copyOctets(at + 1, howMany);
        at += howMany;
        return octets;
    }

    private int octetAt(int position) {
        return storage.at(position + 1);
    }

    private long readNumber(Value named, BincodeNumber number) {
        return number.read(take(named, number.width()));
    }

    private Value readCountedBytes(Value code, BincodeNumber length) {
        requireLeft(code, length.width());
        long counted = length.read(storage.copyOctets(at + 1, length.width()));
        requireLeft(code, length.width() + counted);
        at += length.width();
        return BinaryValue.ofBytes(take(code, (int) counted));
    }

    private int readCount() {
        if (step + 1 == dialect.size()) {
            throw refuseItem();
        }
        step++;
        if (dialect.withGetWordFetched(step) instanceof IntegerValue(long count)) {
            if (count != (int) count) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, dialect.asWritten(step));
            }
            return (int) count;
        }
        throw refuseItem();
    }

    private byte[] takeCounted(WordValue code) {
        if (step + 1 == dialect.size()) {
            return take(code, countLeft());
        }
        int count = readCount();
        return take(dialect.asWritten(step), count);
    }

    private void moveTo(long position) {
        if (position < 0 || position > storage.length()) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, dialect.asWritten(step));
        }
        at = (int) position;
    }

    private void padTo(int multiple) {
        long over = multiple == 0 ? 0 : at % Integer.toUnsignedLong(multiple);
        if (over == 0) {
            return;
        }
        long skipped = multiple - over;
        if (skipped < 0 || skipped > storage.length()) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, dialect.asWritten(step));
        }
        advanceNoFurtherThanEnd((int) skipped);
    }

    private void advanceNoFurtherThanEnd(int octets) {
        at = Math.min(at + octets, storage.length());
    }

    private void cropBytesRead() {
        if (storage.isProtected()) {
            throw Raised.of(EvaluationFailure.PROTECTED);
        }
        storage.removeFrom(1, at);
        context.moveWriterTo(Math.max(0, context.writePosition() - at));
        at = 0;
        context.moveReaderTo(at);
    }

    private long readLength(Value code) {
        requireLeft(code, 1);
        int first = octetAt(at);
        if (first <= FIRST_BIT) {
            at++;
            return first;
        }
        int carrying = first & LENGTH_FOLLOWS;
        requireLeft(code, carrying + 1L);
        long length = 0;
        for (int following = 1; following <= carrying; following++) {
            if (length > Long.MAX_VALUE >> Byte.SIZE) {
                throw Raised.of(EvaluationFailure.OUT_OF_RANGE, code);
            }
            length = length << Byte.SIZE | octetAt(at + following);
        }
        at += carrying + 1;
        return length;
    }

    private boolean readBit(Value code) {
        requireLeft(code, 1);
        int wanted = bitWanted();
        boolean set = (octetAt(at) & wanted) != 0;
        mask = wanted >> 1;
        if (mask == 0) {
            at++;
        }
        context.keepBitMask(mask);
        return set;
    }

    private int bitWanted() {
        return mask == 0 ? FIRST_BIT : mask;
    }

    private void passBit() {
        mask = bitWanted() >> 1;
        if (mask == 0) {
            mask = FIRST_BIT;
            advanceNoFurtherThanEnd(1);
        }
    }

    private long readBits(int count) {
        Value named = dialect.asWritten(step);
        if (count < 0) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, named);
        }
        if (count == 0) {
            return 0;
        }
        long bits = 0;
        for (int read = 0; read < count; read++) {
            requireLeft(named, 1);
            bits = bits << 1 | ((octetAt(at) & bitWanted()) != 0 ? 1 : 0);
            passBit();
        }
        context.keepBitMask(mask);
        return bits;
    }

    private long readSignedBits(int count) {
        long bits = readBits(count);
        if (count == 0) {
            return bits;
        }
        long signBit = 1L << (count - 1);
        return (bits ^ signBit) - signBit;
    }

    private void skipBits(int count) {
        Value named = dialect.asWritten(step);
        int wholeOctets = count / Byte.SIZE;
        requireLeft(named, count < 0 ? count : wholeOctets);
        at += wholeOctets;
        for (int left = count % Byte.SIZE; left > 0; left--) {
            passBit();
        }
    }

    private void alignToByte() {
        if (mask > 0 && mask < FIRST_BIT) {
            mask = 0;
            advanceNoFurtherThanEnd(1);
            context.keepBitMask(mask);
        }
    }

    private long readSevenBits(Value code) {
        long number = 0;
        int octets = 0;
        int octet;
        do {
            requireLeft(code, octets + 1L);
            octet = octetAt(at + octets);
            number |= (long) (octet & ~FIRST_BIT) << octets * SEVEN_BITS;
            octets++;
        } while ((octet & FIRST_BIT) != 0);
        at += octets;
        return number;
    }

    private long readVariableNumber(Value code) {
        requireLeft(code, 1);
        int first = octetAt(at);
        int octets = Integer.numberOfLeadingZeros(first) - (Integer.SIZE - Byte.SIZE) + 1;
        requireLeft(code, octets);
        long number = first & OCTET >> octets;
        for (int following = 1; following < octets; following++) {
            number = number << Byte.SIZE | octetAt(at + following);
        }
        at += octets;
        return number;
    }

    private Value readTuple(Value code, int parts) {
        byte[] octets = take(code, parts);
        int[] segments = new int[parts];
        for (int part = 0; part < parts; part++) {
            segments[part] = octets[part] & OCTET;
        }
        return TupleValue.of(segments);
    }

    private Value readZeroEndedText(Value code) {
        requireLeft(code, 0);
        int end = at;
        while (end < storage.length() && octetAt(end) != 0) {
            end++;
        }
        byte[] text = storage.copyOctets(at + 1, end - at);
        advanceNoFurtherThanEnd(text.length + 1);
        return StringValue.of(new String(text, StandardCharsets.UTF_8));
    }

    private static int countBeforeZero(byte[] octets) {
        int count = 0;
        while (count < octets.length && octets[count] != 0) {
            count++;
        }
        return count;
    }

    private static String textBeforeZero(byte[] octets) {
        return new String(octets, 0, countBeforeZero(octets), StandardCharsets.UTF_8);
    }

    private static long readOctal(byte[] digits) {
        long number = 0;
        int count = countBeforeZero(digits);
        for (int digit = 0; digit < count; digit++) {
            number = number << 3 | (digits[digit] & OCTET) - '0';
        }
        return number;
    }

    private Raised refuseItem() {
        return Raised.of(EvaluationFailure.INVALID_SPEC, dialect.asWritten(step));
    }
}
