package org.jebol.domain.value;

import java.util.Arrays;

/** The mutable buffer behind a {@code binary!} value. Octets, unsigned. */
public final class BinaryStorage extends ProtectableStorage {

    private static final int INITIAL_CAPACITY = 16;

    private byte[] bytes;
    private int length;
    private final SeriesMemory.Reservation reserved;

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

    public static BinaryStorage of(int... octets) {
        byte[] initial = new byte[octets.length];
        for (int position = 0; position < octets.length; position++) {
            initial[position] = requireOctet(octets[position]);
        }
        return new BinaryStorage(initial, initial.length);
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
        if (length == bytes.length) {
            bytes = Arrays.copyOf(bytes, Math.max(INITIAL_CAPACITY, bytes.length * 2));
            reserved.growTo(bytes.length);
        }
        bytes[length] = requireOctet(octet);
        length++;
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
        if (length + incoming.length > bytes.length) {
            bytes = Arrays.copyOf(bytes, Math.max(length + incoming.length, bytes.length * 2));
            reserved.growTo(bytes.length);
        }
        System.arraycopy(bytes, oneBasedIndex - 1, bytes, oneBasedIndex - 1 + incoming.length,
                length - (oneBasedIndex - 1));
        System.arraycopy(incoming, 0, bytes, oneBasedIndex - 1, incoming.length);
        length += incoming.length;
    }

    public void overwriteThoughProtected(int oneBasedIndex, byte[] octets) {
        int end = oneBasedIndex - 1 + octets.length;
        if (end > bytes.length) {
            bytes = Arrays.copyOf(bytes, end);
            reserved.growTo(bytes.length);
        }
        System.arraycopy(octets, 0, bytes, oneBasedIndex - 1, octets.length);
        length = Math.max(length, end);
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
