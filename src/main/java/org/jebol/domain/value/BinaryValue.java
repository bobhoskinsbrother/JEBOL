package org.jebol.domain.value;

import org.jebol.domain.eval.BitsetActions;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;

public record BinaryValue(BinaryStorage storage, int index) implements RebolSeries {

    @Override
    public Value randomise(RandomDraw draw) {
        List<Integer> octets = new ArrayList<>();
        for (int at = index; at <= storageLength(); at++) {
            octets.add(storage.at(at));
        }
        draw.shuffle(octets);
        for (int at = 0; at < octets.size(); at++) {
            storage.set(index + at, octets.get(at));
        }
        return this;
    }

    @Override
    public Value pickAtRandom(RandomDraw draw) {
        byte[] octets = octetsFromHere();
        if (octets.length == 0) {
            return NoneValue.none();
        }
        return IntegerValue.of(octets[new CharacterBoundary().drawIn(octets, draw)] & 0xFF);
    }

    @Override
    public long asRandomSeed(ToLongFunction<byte[]> octetChecksum) {
        return octetChecksum.applyAsLong(octetsFromHere());
    }

    @Override
    public boolean isProtected() {
        return storage.isProtected();
    }

    @Override
    public Value copy(boolean deeply, Set<Datatype> kinds) {
        return copyFirst(lengthFromHere());
    }

    @Override
    public byte[] asOctets() {
        return octetsFromHere();
    }

    @Override
    public Value readItemAt(int positionFromHead) {
        return IntegerValue.of(storage.at(positionFromHead));
    }

    @Override
    public Value copyFront(int howMany, boolean deeply, Set<Datatype> kinds) {
        return copyFirst(howMany);
    }

    @Override
    public RebolSeries reverseFront(int howMany) {
        for (int near = index, far = index + howMany - 1; near < far; near++, far--) {
            int held = storage.at(near);
            storage.set(near, storage.at(far));
            storage.set(far, held);
        }
        return this;
    }

    @Override
    public void putItemAt(int positionFromHead, Value item) {
        storage.set(positionFromHead, (int) ((IntegerValue) item).magnitude());
    }

    @Override
    public void refuseNeedleItCannotHold(Value needle, String nativeName) {
        if (!(needle instanceof AnyStringValue || needle instanceof BinaryValue || needle instanceof IntegerValue
                || needle instanceof BitsetValue || needle instanceof CharacterValue)) {
            throw Raised.of(EvaluationFailure.NOT_SAME_TYPE);
        }
        if (needle instanceof IntegerValue(long magnitude) && (magnitude < 0 || magnitude > 255)) {
            throw Raised.of(EvaluationFailure.OUT_OF_RANGE, needle);
        }
    }

    @Override
    public List<Value> listItems() {
        List<Value> read = new ArrayList<>(lengthFromHere());
        for (int at = 0; at < lengthFromHere(); at++) {
            read.add(IntegerValue.of(storage.at(index + at)));
        }
        return List.copyOf(read);
    }

    @Override
    public Value combineBitwise(Value right, BitwiseOperation operation) {
        return cycleAgainstLonger(takeSomeOctetsFrom(right), operation);
    }

    private BinaryValue takeSomeOctetsFrom(Value right) {
        if (right instanceof BinaryValue octets) {
            return octets;
        }
        throw Raised.of(EvaluationFailure.INVALID_ARG, right);
    }

    private Value cycleAgainstLonger(
            BinaryValue right, BitwiseOperation operation) {

        BinaryValue longer = lengthFromHere() >= right.lengthFromHere() ? this : right;
        BinaryValue shorter = longer == this ? right : this;
        int cycle = shorter.lengthFromHere();
        int[] combined = new int[longer.lengthFromHere()];
        for (int at = 0; at < combined.length; at++) {
            int theirs = cycle == 0 ? 0 : shorter.storage().at(shorter.index() + at % cycle);
            combined[at] = (int) operation.onWholeElements(
                    longer.storage().at(longer.index() + at), theirs) & 0xFF;
        }
        return BinaryValue.of(combined);
    }


    public BinaryValue {
        if (storage == null) {
            throw new IllegalArgumentException("a binary value needs storage");
        }
        if (index < 1 || index > storage.length() + 1) {
            throw new IllegalArgumentException(
                    "index " + index + " is outside 1.." + (storage.length() + 1));
        }
    }

    public static BinaryValue of(int... octets) {
        return new BinaryValue(BinaryStorage.of(octets), 1);
    }

    public static BinaryValue ofBytes(byte[] bytes) {
        return new BinaryValue(new BinaryStorage(bytes), 1);
    }

    public String asText() {
        return new String(octetsFromHere(), StandardCharsets.UTF_8);
    }

    public byte[] octetsFromHere() {
        return copyOctetsUpTo(storageLength() + 1);
    }

    @Override
    public Value trim(Trimming trimming) {
        refuseChangeIfProtected();
        trimming.refuseWhatOnlyTextServes();
        int first = index;
        int last = storageLength();
        while (trimming.fromHead() && first <= last && storage.at(first) == 0) {
            first++;
        }
        while (trimming.fromTail() && last >= first && storage.at(last) == 0) {
            last--;
        }
        IntStream between = IntStream.rangeClosed(first, last).map(storage::at);
        int[] kept = (trimming.everywhere() ? between.filter(octet -> octet != 0) : between).toArray();
        storage.removeFrom(index, lengthFromHere());
        storage.insertAllAt(index, kept);
        return this;
    }

    public byte[] readBytesFromHere() {
        int howMany = lengthFromHere();
        byte[] bytes = new byte[howMany];
        for (int at = 0; at < howMany; at++) {
            bytes[at] = (byte) storage.at(index + at);
        }
        return bytes;
    }

    public BinaryValue copyFirst(int howMany) {
        BinaryStorage copied = new BinaryStorage();
        for (int at = 0; at < howMany; at++) {
            copied.append(storage.at(index + at));
        }
        storage.originAt(index).ifPresent(copied::comesFrom);
        return new BinaryValue(copied, 1);
    }

    public int findByteOrderMark() {
        if (startsWith(0xEF, 0xBB, 0xBF)) {
            return 8;
        }
        if (startsWith(0xFE, 0xFF)) {
            return 16;
        }
        if (startsWith(0xFF, 0xFE)) {
            return startsWith(0xFF, 0xFE, 0x00, 0x00) ? -32 : -16;
        }
        if (startsWith(0x00, 0x00, 0xFE, 0xFF)) {
            return 32;
        }
        return 0;
    }

    private boolean startsWith(int... expected) {
        if (lengthFromHere() < expected.length) {
            return false;
        }
        for (int at = 0; at < expected.length; at++) {
            if (readOctetAt(index + at) != expected[at]) {
                return false;
            }
        }
        return true;
    }

    public Optional<BinaryValue> findFirstMalformedUtf8() {
        int end = storageLength() + 1;
        int at = index;
        while (at < end) {
            int width = measureUtf8Sequence(readOctetAt(at));
            if (width > 0 && at + width <= end && continuesCorrectly(at, width)) {
                at += width;
                continue;
            }
            if (isSurrogateHalfAt(at, end) && !isLowSurrogateAt(at)
                    && isSurrogateHalfAt(at + 3, end) && isLowSurrogateAt(at + 3)) {
                at += 6;
                continue;
            }
            return Optional.of(atIndex(at));
        }
        return Optional.empty();
    }

    private int readOctetAt(int position) {
        return storage.at(position) & 0xFF;
    }

    private int measureUtf8Sequence(int lead) {
        if (lead < 0x80) {
            return 1;
        }
        if (lead < 0xC2 || lead > 0xF4) {
            return 0;
        }
        if (lead < 0xE0) {
            return 2;
        }
        return lead < 0xF0 ? 3 : 4;
    }

    private boolean continuesCorrectly(int at, int width) {
        int lead = readOctetAt(at);
        if (width == 1) {
            return true;
        }
        for (int step = 1; step < width; step++) {
            int following = readOctetAt(at + step);
            if (following < 0x80 || following > 0xBF) {
                return false;
            }
        }
        int second = readOctetAt(at + 1);
        if (lead == 0xE0 && second < 0xA0) {
            return false;
        }
        if (lead == 0xED && second > 0x9F) {
            return false;
        }
        if (lead == 0xF0 && second < 0x90) {
            return false;
        }
        return lead != 0xF4 || second <= 0x8F;
    }

    private boolean isSurrogateHalfAt(int at, int end) {
        if (at + 3 > end || readOctetAt(at) != 0xED) {
            return false;
        }
        int second = readOctetAt(at + 1);
        int third = readOctetAt(at + 2);
        return second >= 0xA0 && second <= 0xBF && third >= 0x80 && third <= 0xBF;
    }

    private boolean isLowSurrogateAt(int at) {
        return readOctetAt(at + 1) >= 0xB0;
    }

    public String asStrictText() {
        return decodeStrictlyAsUtf8(withNeverUtf8BytesReadAsControls(octetsFromHere()));
    }

    public String readTextBeforeMalformed(int most) {
        byte[] left = octetsFromHere();
        int count = Math.min(most, left.length);
        ByteBuffer octets = ByteBuffer.wrap(withNeverUtf8BytesReadAsControls(left), 0, count);
        CharBuffer text = CharBuffer.allocate(count);
        StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(octets, text, true);
        return Buffers.flip(text).toString();
    }

    public int findFirstZero() {
        int at = index;
        while (at <= storage.length() && storage.at(at) != 0) {
            at++;
        }
        return at;
    }

    public BinaryValue copyUpToFirstZero() {
        return BinaryValue.ofBytes(copyOctetsUpTo(findFirstZero()));
    }

    public String asStrictTextUpTo(int endIndex) {
        return decodeStrictlyAsUtf8(withNeverUtf8BytesReadAsControls(copyOctetsUpTo(endIndex)));
    }

    private static byte[] withNeverUtf8BytesReadAsControls(byte[] octets) {
        byte[] read = octets.clone();
        for (int at = 0; at < read.length; at++) {
            if (NEVER_IN_UTF8.indexOf(read[at] & 0xFF) >= 0) {
                read[at] = CONTROL_THE_SCANNER_SKIPS;
            }
        }
        return read;
    }

    private static final String NEVER_IN_UTF8 = "ÀÁõÿ";

    private static final byte CONTROL_THE_SCANNER_SKIPS = 0x01;

    private static final int UTF8_MARK_LENGTH = 3;

    private byte[] copyOctetsUpTo(int endIndex) {
        byte[] octets = new byte[Math.max(0, endIndex - index)];
        for (int at = 0; at < octets.length; at++) {
            octets[at] = (byte) storage.at(index + at);
        }
        return octets;
    }

    private static String decodeStrictlyAsUtf8(byte[] octets) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(octets))
                    .toString();
        } catch (CharacterCodingException notText) {
            throw Raised.of(EvaluationFailure.INVALID_CHARS);
        }
    }

    @Override
    public Optional<Value> asDecimal(AnyDecimalValue.AnyDecimalDatatype wanted, Conversion asking) {
        return Optional.of(countInHundredths(
                wanted, Double.longBitsToDouble(leadingBits())));
    }

    public String decodeAsText() {
        return switch (UtfStringDecoder.decode(octetsFromHere(), 0)) {
            case UtfStringDecoder.Text decoded -> decoded.text();
            case UtfStringDecoder.Refused refused -> throw Raised.of(
                    EvaluationFailure.INVALID_UTF, atIndex(index + refused.acceptedRunEnd()));
        };
    }

    public String decodeStrictlyJoiningSurrogatePairs() {
        byte[] bytes = octetsFromHere();
        int marked = findByteOrderMark();
        if (marked != 0) {
            return textBehindMark(bytes, marked);
        }
        CharsetDecoder strictly = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        byte[] joined = withSurrogatePairsJoined(bytes);
        ByteBuffer reading = ByteBuffer.wrap(joined);
        CharBuffer written = CharBuffer.allocate(joined.length + 1);
        CoderResult stopped = strictly.decode(reading, written, true);
        if (stopped.isError()) {
            throw Raised.of(EvaluationFailure.INVALID_UTF, BinaryValue.ofBytes(
                    Arrays.copyOfRange(joined, reading.position(), joined.length)));
        }
        strictly.flush(written);
        return Buffers.flip(written).toString();
    }

    private byte[] withSurrogatePairsJoined(byte[] bytes) {
        byte[] joined = new byte[bytes.length];
        int written = 0;
        int at = 0;
        while (at < bytes.length) {
            int high = readSurrogateAt(bytes, at, 0xA0);
            int low = high < 0 ? -1 : readSurrogateAt(bytes, at + 3, 0xB0);
            if (low < 0) {
                joined[written] = bytes[at];
                written++;
                at++;
                continue;
            }
            written = writeFourBytesOf(joined, written,
                    0x10000 + ((high - 0xD800) << 10) + (low - 0xDC00));
            at += 6;
        }
        return Arrays.copyOf(joined, written);
    }

    private int readSurrogateAt(byte[] bytes, int at, int leadingHalf) {
        if (at + 2 >= bytes.length || (bytes[at] & 0xFF) != 0xED) {
            return -1;
        }
        int second = bytes[at + 1] & 0xFF;
        int third = bytes[at + 2] & 0xFF;
        if (second < leadingHalf || second >= leadingHalf + 0x10
                || third < 0x80 || third > 0xBF) {
            return -1;
        }
        return 0xD000 | (second & 0x3F) << 6 | third & 0x3F;
    }

    private int writeFourBytesOf(byte[] joined, int written, int codepoint) {
        joined[written] = (byte) (0xF0 | codepoint >> 18);
        joined[written + 1] = (byte) (0x80 | codepoint >> 12 & 0x3F);
        joined[written + 2] = (byte) (0x80 | codepoint >> 6 & 0x3F);
        joined[written + 3] = (byte) (0x80 | codepoint & 0x3F);
        return written + 4;
    }

    private String textBehindMark(byte[] bytes, int marked) {
        if (marked == 8) {
            return utf8BehindMark(bytes);
        }
        int width = Math.abs(marked) / 8;
        return WideUnicode.decode(bytes, width, bytes.length, width, marked > 0)
                .orElseThrow(() -> Raised.of(EvaluationFailure.INVALID_UTF, this));
    }

    private String utf8BehindMark(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, UTF8_MARK_LENGTH, bytes.length - UTF8_MARK_LENGTH))
                    .toString();
        } catch (CharacterCodingException notText) {
            throw Raised.of(EvaluationFailure.INVALID_UTF, this);
        }
    }

    public static final Datatype TYPE = new BinaryDatatype();

    private static final class BinaryDatatype extends PositionedSeriesDatatype {

        private static final int LARGEST_OCTET = 255;

        BinaryDatatype() {
            super("binary");
        }

        @Override
        protected Value withRoomFor(int asked) {
            return new BinaryValue(new BinaryStorage(asked), 1);
        }

        @Override
        public Value as(Value value) {
            return value instanceof BinaryValue ? value : super.as(value);
        }

        @Override
        protected Value build(Conversion asking, Value from, Maker maker) {
            return switch (from) {
                case BinaryValue already -> already;
                case AnyStringValue text -> encode(text);
                case IntegerValue whole -> BinaryValue.ofBytes(
                        ByteBuffer.allocate(Long.BYTES).putLong(whole.magnitude()).array());
                case DecimalValue fractional -> BinaryValue.ofBytes(ByteBuffer.allocate(Long.BYTES)
                        .putLong(Double.doubleToRawLongBits(fractional.quantity())).array());
                case MoneyValue amount -> BinaryValue.ofBytes(amount.toBytes());
                case BlockValue block -> collectOctets(block);
                case VectorValue vector -> BinaryValue.ofBytes(vector.readOctetsFromHere());
                case StructValue struct -> BinaryValue.ofBytes(struct.octets());
                case TupleValue segments -> BinaryValue.ofBytes(octetsFromTuple(segments));
                case BitsetValue members -> BinaryValue.ofBytes(new BitsetActions(members).asOctets());
                case ImageValue picture -> BinaryValue.ofBytes(picture.copyPixelsFromHere());
                case CharacterValue letter -> BinaryValue.ofBytes(
                        new String(Character.toChars(letter.codepoint())).getBytes(StandardCharsets.UTF_8));
                default -> throw Raised.of(EvaluationFailure.INVALID_ARG, from);
            };
        }

        private BinaryValue encode(AnyStringValue text) {
            BinaryValue octets = BinaryValue.ofBytes(text.text().getBytes(StandardCharsets.UTF_8));
            SourceOrigin.findFor(text).ifPresent(octets.storage()::comesFrom);
            return octets;
        }

        private Value collectOctets(AnyBlockValue block) {
            List<byte[]> pieces = new ArrayList<>();
            int total = 0;
            for (Value item : block.remaining()) {
                byte[] octets = readOctetsIn(item);
                pieces.add(octets);
                total += octets.length;
            }
            ByteBuffer joined = ByteBuffer.allocate(total);
            pieces.forEach(joined::put);
            return BinaryValue.ofBytes(joined.array());
        }

        private byte[] readOctetsIn(Value item) {
            return switch (item) {
                case IntegerValue(long magnitude) -> {
                    if (magnitude < 0 || magnitude > LARGEST_OCTET) {
                        throw Raised.of(EvaluationFailure.OUT_OF_RANGE, item);
                    }
                    yield new byte[] {(byte) magnitude};
                }
                case BinaryValue octets -> octets.octetsFromHere();
                case RefValue reference -> throw Raised.of(EvaluationFailure.INVALID_ARG, reference);
                case AnyStringValue text -> text.text().getBytes(StandardCharsets.UTF_8);
                case CharacterValue letter ->
                        new String(Character.toChars(letter.codepoint())).getBytes(StandardCharsets.UTF_8);
                default -> throw Raised.of(EvaluationFailure.INVALID_ARG, item);
            };
        }

        @Override
        protected Value constructFromOne(Value only, Construction construction) {
            if (only instanceof IntegerValue || only instanceof DecimalValue) {
                throw refuseConstruction(List.of(only));
            }
            return super.constructFromOne(only, construction);
        }

        private byte[] octetsFromTuple(TupleValue segments) {
            byte[] octets = new byte[segments.segmentCount()];
            for (int at = 0; at < octets.length; at++) {
                octets[at] = (byte) segments.readOctetAt(at + 1);
            }
            return octets;
        }
    }

    public long leadingBits() {
        int howMany = Math.min(lengthFromHere(), Long.BYTES);
        long bits = 0;
        for (int at = 0; at < howMany; at++) {
            bits = (bits << 8) | (storage().at(index() + at) & 0xFFL);
        }
        return bits;
    }

    @Override
    public Datatype datatype() {
        return TYPE;
    }

    @Override
    public int storageLength() {
        return storage.length();
    }

    @Override
    public BinaryValue atIndex(int oneBasedIndex) {
        return new BinaryValue(storage, oneBasedIndex);
    }

    @Override
    public BinaryValue head() {
        return atIndex(1);
    }

    @Override
    public BinaryValue tail() {
        return atIndex(storage.length() + 1);
    }

    @Override
    public boolean sharesStorageWith(RebolSeries other) {
        return other instanceof BinaryValue binary && binary.storage == storage;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof BinaryValue binary)) {
            return false;
        }
        if (binary.lengthFromHere() != lengthFromHere()) {
            return false;
        }
        for (int offset = 0; offset < lengthFromHere(); offset++) {
            if (binary.storage.at(binary.index + offset) != storage.at(index + offset)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int hash = 7;
        for (int offset = 0; offset < lengthFromHere(); offset++) {
            hash = hash * 31 + storage.at(index + offset);
        }
        return hash;
    }

    @Override
    public String toString() {
        return "binary!@" + index;
    }
}
