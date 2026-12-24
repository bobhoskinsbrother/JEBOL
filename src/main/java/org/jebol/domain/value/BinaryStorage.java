package org.jebol.domain.value;

import java.util.Arrays;
import java.util.Optional;

/** The mutable buffer behind a {@code binary!} value. Octets, unsigned. */
public final class BinaryStorage extends ProtectableStorage {

    private static final int INITIAL_CAPACITY = 16;

    private static final int LARGEST_LENGTH = Integer.MAX_VALUE - 8;

    private boolean writtenOnlyByItsMaker;

    private byte[] bytes;
    private int length;
    private final SeriesMemory.Reservation reserved;

    private SourceOrigin origin;
    private long changesBeforeOriginWasTold;

    public BinaryStorage() {
        this(INITIAL_CAPACITY);
    }

    public BinaryStorage(int roomFor) {
        this.bytes = new byte[Math.max(INITIAL_CAPACITY, roomFor)];
        this.length = 0;
        this.reserved = SeriesMemory.reserve(this, bytes.length);
    }

    public BinaryStorage(byte[] initialBytes) {
        this(initialBytes.clone(), initialBytes.length);
    }

    private BinaryStorage(byte[] ownBytes, int length) {
        this.bytes = ownBytes;
        this.length = length;
        this.reserved = SeriesMemory.reserve(this, bytes.length);
    }

    public static BinaryStorage writtenOnlyByItsMaker() {
        BinaryStorage made = new BinaryStorage();
        made.writtenOnlyByItsMaker = true;
        made.changeProtection(Protection.PROTECTED);
        return made;
    }

    public boolean isProtectedByScript() {
        return isProtected() && !writtenOnlyByItsMaker;
    }

    public static BinaryStorage of(int... octets) {
        byte[] initial = new byte[octets.length];
        for (int position = 0; position < octets.length; position++) {
            initial[position] = requireOctet(octets[position]);
        }
        return new BinaryStorage(initial, initial.length);
    }

    public void comesFrom(SourceOrigin told) {
        this.origin = told;
        this.changesBeforeOriginWasTold = changesAdmitted();
    }

    public Optional<SourceOrigin> originAt(int oneBasedIndex) {
        if (origin == null || changesAdmitted() != changesBeforeOriginWasTold) {
            return Optional.empty();
        }
        return Optional.of(new SourceOrigin(origin.file(), origin.firstLine() + countLinesEndedBefore(oneBasedIndex)));
    }

    private int countLinesEndedBefore(int oneBasedIndex) {
        int ended = 0;
        for (int at = 0; at < oneBasedIndex - 1; at++) {
            boolean waitsForItsLineFeed = bytes[at] == '\r' && at + 1 < length && bytes[at + 1] == '\n';
            if (bytes[at] == '\n' || bytes[at] == '\r' && !waitsForItsLineFeed) {
                ended++;
            }
        }
        return ended;
    }

    public int length() {
        return length;
    }

    /** The octet at a 1-based position, as an unsigned value from 0 to 255. */
    public int at(int oneBasedIndex) {
        if (oneBasedIndex < 1 || oneBasedIndex > length) {
            throw new IndexOutOfBoundsException(
                    "byte " + oneBasedIndex + " outside 1.." + length);
        }
        return Byte.toUnsignedInt(bytes[oneBasedIndex - 1]);
    }

    public void append(int octet) {
        admitChange();
        makeRoomFor(length + 1L);
        bytes[length] = requireOctet(octet);
        length++;
    }

    private void makeRoomFor(long wanted) {
        if (wanted <= bytes.length) {
            return;
        }
        if (wanted > LARGEST_LENGTH) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
        try {
            long doubled = Math.max(INITIAL_CAPACITY, Math.min(LARGEST_LENGTH, bytes.length * 2L));
            bytes = Arrays.copyOf(bytes, (int) Math.max(wanted, doubled));
        } catch (OutOfMemoryError nothingLeftToGive) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
        reserved.growTo(bytes.length);
    }

    /**
     * Replaces one octet.
     *
     * <p>This storage was append-only, which made a binary the one series
     * REVERSE and REMOVE could not touch. A binary is a series like any
     * other and the natives that take one should take it.
     */
    public void set(int oneBasedIndex, int octet) {
        admitChange();
        bytes[oneBasedIndex - 1] = (byte) octet;
    }

    public void insertAt(int oneBasedIndex, int octet) {
        admitChange();
        append(0);
        System.arraycopy(bytes, oneBasedIndex - 1, bytes, oneBasedIndex,
                length - oneBasedIndex);
        bytes[oneBasedIndex - 1] = (byte) octet;
    }

    public void insertAllAt(int oneBasedIndex, int[] octets) {
        admitChange();
        byte[] incoming = new byte[octets.length];
        for (int at = 0; at < octets.length; at++) {
            incoming[at] = requireOctet(octets[at]);
        }
        makeRoomFor((long) length + incoming.length);
        System.arraycopy(bytes, oneBasedIndex - 1, bytes, oneBasedIndex - 1 + incoming.length,
                length - (oneBasedIndex - 1));
        System.arraycopy(incoming, 0, bytes, oneBasedIndex - 1, incoming.length);
        length += incoming.length;
    }

    public void overwriteThoughProtected(int oneBasedIndex, byte[] octets) {
        extendThoughProtected(oneBasedIndex - 1L + octets.length);
        System.arraycopy(octets, 0, bytes, oneBasedIndex - 1, octets.length);
        countChange();
    }

    public void extendThoughProtected(long wantedLength) {
        if (wantedLength <= length) {
            return;
        }
        makeRoomFor(wantedLength);
        Arrays.fill(bytes, length, (int) wantedLength, (byte) 0);
        length = (int) wantedLength;
        countChange();
    }

    public void emptyThoughProtected() {
        length = 0;
        countChange();
    }

    public byte[] copyOctets(int oneBasedIndex, int howMany) {
        return Arrays.copyOfRange(bytes, oneBasedIndex - 1, oneBasedIndex - 1 + howMany);
    }

    public int removeAt(int oneBasedIndex) {
        admitChange();
        int taken = bytes[oneBasedIndex - 1] & 0xFF;
        System.arraycopy(bytes, oneBasedIndex, bytes, oneBasedIndex - 1,
                length - oneBasedIndex);
        length--;
        return taken;
    }

    public void removeFrom(int oneBasedIndex, int howMany) {
        int removed = Math.min(howMany, length - oneBasedIndex + 1);
        if (removed <= 0) {
            return;
        }
        admitChange();
        int next = oneBasedIndex - 1 + removed;
        System.arraycopy(bytes, next, bytes, oneBasedIndex - 1, length - next);
        length -= removed;
    }

    public void moveItems(int fromIndex, int toIndex, int howMany) {
        admitChange();
        System.arraycopy(bytes, fromIndex - 1, bytes, toIndex - 1, howMany);
    }

    public byte[] snapshot() {
        return Arrays.copyOf(bytes, length);
    }

    private static byte requireOctet(int octet) {
        if (octet < 0 || octet > 255) {
            throw new IllegalArgumentException("not an octet: " + octet);
        }
        return (byte) octet;
    }

    @Override
    public String toString() {
        return "BinaryStorage(" + length + " bytes)";
    }
}
