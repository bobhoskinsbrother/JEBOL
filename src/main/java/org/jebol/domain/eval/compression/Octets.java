package org.jebol.domain.eval.compression;

import org.jebol.domain.value.EvaluationFailure;
import org.jebol.domain.value.Raised;

import java.util.Arrays;

public final class Octets {

    private static final int LARGEST_ARRAY = Integer.MAX_VALUE - 8;

    private byte[] held = new byte[64];
    private int used;

    public void write(int octet) {
        makeRoomFor(1);
        held[used++] = (byte) octet;
    }

    public void write(byte[] more, int from, int count) {
        makeRoomFor(count);
        System.arraycopy(more, from, held, used, count);
        used += count;
    }

    private void makeRoomFor(int more) {
        long needed = (long) used + more;
        if (needed <= held.length) {
            return;
        }
        if (needed > LARGEST_ARRAY) {
            throw Raised.of(EvaluationFailure.NO_MEMORY);
        }
        held = Arrays.copyOf(held, (int) Math.min(LARGEST_ARRAY, Math.max(needed, held.length * 2L)));
    }

    int length() {
        return used;
    }

    public byte[] toArray() {
        return Arrays.copyOf(held, used);
    }
}
