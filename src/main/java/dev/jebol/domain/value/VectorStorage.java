package dev.jebol.domain.value;

import java.util.Arrays;
import java.util.List;

/**
 * The mutable buffer behind a {@code vector!} value.
 *
 * <p>Every element is held as the bits that would sit in memory at the
 * vector's own width, already reduced by {@link VectorKind#store}. That is
 * what makes a vector a vector: the width is decided once for the whole
 * buffer, so nothing here needs to ask what type a particular element is.
 */
public final class VectorStorage extends ProtectableStorage {

    private static final int INITIAL_CAPACITY = 8;

    private final VectorKind kind;
    private long[] elements;
    private int length;

    private final SeriesMemory.Reservation reserved;

    public VectorStorage(VectorKind kind, int howMany) {
        this.kind = kind;
        this.elements = new long[Math.max(INITIAL_CAPACITY, howMany)];
        this.length = howMany;
        this.reserved = SeriesMemory.reserve(this, bytesInBuffer());
    }

    private long bytesInBuffer() {
        return (long) elements.length * Long.BYTES;
    }

    public static VectorStorage hold(VectorKind kind, long... stored) {
        VectorStorage made = new VectorStorage(kind, stored.length);
        System.arraycopy(stored, 0, made.elements, 0, stored.length);
        return made;
    }

    public VectorKind kind() {
        return kind;
    }

    public int length() {
        return length;
    }


    /** The stored bits of the element at a 1-based position. */
    public long at(int oneBasedIndex) {
        if (oneBasedIndex < 1 || oneBasedIndex > length) {
            throw new IndexOutOfBoundsException(
                    "element " + oneBasedIndex + " outside 1.." + length);
        }
        return elements[oneBasedIndex - 1];
    }

    public void set(int oneBasedIndex, long stored) {
        admitChange();
        elements[oneBasedIndex - 1] = stored;
    }

    public void setBeneathAnyProtection(int oneBasedIndex, long stored) {
        elements[oneBasedIndex - 1] = stored;
    }

    public void append(long stored) {
        admitChange();
        makeRoomForOneMore();
        elements[length] = stored;
        length++;
    }

    public void insertAt(int oneBasedIndex, long stored) {
        admitChange();
        makeRoomForOneMore();
        System.arraycopy(elements, oneBasedIndex - 1, elements, oneBasedIndex,
                length - oneBasedIndex + 1);
        elements[oneBasedIndex - 1] = stored;
        length++;
    }

    public long removeAt(int oneBasedIndex) {
        admitChange();
        long taken = elements[oneBasedIndex - 1];
        System.arraycopy(elements, oneBasedIndex, elements, oneBasedIndex - 1,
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
        System.arraycopy(elements, next, elements, oneBasedIndex - 1, length - next);
        length -= removed;
    }

    public void moveItems(int fromIndex, int toIndex, int howMany) {
        admitChange();
        System.arraycopy(elements, fromIndex - 1, elements, toIndex - 1, howMany);
    }

    public void insertAllAt(int oneBasedIndex, List<Long> added) {
        if (added.isEmpty()) {
            return;
        }
        admitChange();
        int grown = Math.addExact(length, added.size());
        if (grown > elements.length) {
            elements = Arrays.copyOf(elements, Math.max(grown, elements.length * 2));
            reserved.growTo(bytesInBuffer());
        }
        System.arraycopy(elements, oneBasedIndex - 1, elements, oneBasedIndex - 1 + added.size(),
                length - oneBasedIndex + 1);
        for (int at = 0; at < added.size(); at++) {
            elements[oneBasedIndex - 1 + at] = added.get(at);
        }
        length = grown;
    }

    /** Drops everything from a 1-based position onwards, which is what CLEAR does. */
    public void clearFrom(int oneBasedIndex) {
        admitChange();
        if (oneBasedIndex <= length) {
            Arrays.fill(elements, oneBasedIndex - 1, length, 0L);
            length = oneBasedIndex - 1;
        }
    }

    private void makeRoomForOneMore() {
        if (length == elements.length) {
            elements = Arrays.copyOf(elements,
                    Math.max(INITIAL_CAPACITY, elements.length * 2));
            reserved.growTo(bytesInBuffer());
        }
    }

    public long[] snapshot() {
        return Arrays.copyOf(elements, length);
    }

    @Override
    public String toString() {
        return "VectorStorage(" + length + " " + kind.spelling() + ")";
    }
}
