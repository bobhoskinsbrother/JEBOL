package org.jebol.domain.value;

import java.util.Arrays;

final class CodepointBuffer {

    private static final int INITIAL_CAPACITY = 16;

    private int[] codepoints;
    private int length;
    private final SeriesMemory.Reservation reserved;

    CodepointBuffer() {
        this(INITIAL_CAPACITY);
    }

    CodepointBuffer(int roomFor) {
        this.codepoints = new int[Math.max(INITIAL_CAPACITY, roomFor)];
        this.length = 0;
        this.reserved = SeriesMemory.reserve(this, bytesInBuffer());
    }

    CodepointBuffer(String text) {
        this.codepoints = listCodepoints(text);
        this.length = codepoints.length;
        this.reserved = SeriesMemory.reserve(this, bytesInBuffer());
    }

    private static int[] listCodepoints(String text) {
        int[] listed = new int[text.length()];
        int found = 0;
        for (int at = 0; at < listed.length; found++) {
            listed[found] = text.codePointAt(at);
            at += Character.charCount(listed[found]);
        }
        return found == listed.length ? listed : Arrays.copyOf(listed, found);
    }

    private long bytesInBuffer() {
        return (long) codepoints.length * Integer.BYTES;
    }

    int length() {
        return length;
    }

    int at(int zeroBasedIndex) {
        if (zeroBasedIndex < 0 || zeroBasedIndex >= length) {
            throw new IndexOutOfBoundsException(
                    "codepoint " + zeroBasedIndex + " outside 0.." + (length - 1));
        }
        return codepoints[zeroBasedIndex];
    }

    void set(int zeroBasedIndex, int codepoint) {
        if (zeroBasedIndex < 0 || zeroBasedIndex >= length) {
            throw new IndexOutOfBoundsException(
                    "codepoint " + zeroBasedIndex + " outside 0.." + (length - 1));
        }
        codepoints[zeroBasedIndex] = codepoint;
    }

    void append(int codepoint) {
        ensureCapacityFor(length + 1);
        codepoints[length] = codepoint;
        length++;
    }

    void insertAt(int zeroBasedIndex, int codepoint) {
        ensureCapacityFor(length + 1);
        System.arraycopy(codepoints, zeroBasedIndex, codepoints, zeroBasedIndex + 1,
                length - zeroBasedIndex);
        codepoints[zeroBasedIndex] = codepoint;
        length++;
    }

    void replaceFrom(int zeroBasedIndex, int[] replacement) {
        ensureCapacityFor(zeroBasedIndex + replacement.length);
        System.arraycopy(replacement, 0, codepoints, zeroBasedIndex, replacement.length);
        length = zeroBasedIndex + replacement.length;
    }

    int removeAt(int zeroBasedIndex) {
        int removed = at(zeroBasedIndex);
        System.arraycopy(codepoints, zeroBasedIndex + 1, codepoints, zeroBasedIndex,
                length - zeroBasedIndex - 1);
        length--;
        return removed;
    }

    void insertAllAt(int zeroBasedIndex, int[] added) {
        ensureCapacityFor(Math.addExact(length, added.length));
        System.arraycopy(codepoints, zeroBasedIndex, codepoints, zeroBasedIndex + added.length,
                length - zeroBasedIndex);
        System.arraycopy(added, 0, codepoints, zeroBasedIndex, added.length);
        length += added.length;
    }

    void removeBetween(int zeroBasedFrom, int zeroBasedTo) {
        System.arraycopy(codepoints, zeroBasedTo, codepoints, zeroBasedFrom, length - zeroBasedTo);
        length -= zeroBasedTo - zeroBasedFrom;
    }

    void moveCodepoints(int zeroBasedFrom, int zeroBasedTo, int howMany) {
        System.arraycopy(codepoints, zeroBasedFrom, codepoints, zeroBasedTo, howMany);
    }

    String text(int zeroBasedFrom, int zeroBasedTo) {
        if (zeroBasedFrom >= zeroBasedTo) {
            return "";
        }
        StringBuilder rendered = new StringBuilder(zeroBasedTo - zeroBasedFrom);
        for (int position = zeroBasedFrom; position < zeroBasedTo; position++) {
            rendered.appendCodePoint(codepoints[position]);
        }
        return rendered.toString();
    }

    private void ensureCapacityFor(int required) {
        if (required <= codepoints.length) {
            return;
        }
        int grown = Math.max(required, codepoints.length * 2);
        codepoints = Arrays.copyOf(codepoints, grown);
        reserved.growTo(bytesInBuffer());
    }
}
