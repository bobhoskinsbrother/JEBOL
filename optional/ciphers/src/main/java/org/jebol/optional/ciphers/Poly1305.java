package org.jebol.optional.ciphers;

import java.math.BigInteger;
import java.util.Arrays;

final class Poly1305 {

    static final int KEY = 32;
    private static final int CHUNK = 16;
    private static final BigInteger PRIME = BigInteger.TWO.pow(130).subtract(BigInteger.valueOf(5));
    private static final BigInteger WHOLE_TAG = BigInteger.TWO.pow(128);

    private final BigInteger point;
    private final BigInteger addedAtEnd;
    private final byte[] waiting = new byte[CHUNK];
    private int waitingLength;
    private BigInteger running = BigInteger.ZERO;

    Poly1305(byte[] key) {
        point = clampPoint(key);
        addedAtEnd = readLittleEndian(key, CHUNK, CHUNK);
    }

    void add(byte[] octets) {
        int at = 0;
        while (at < octets.length) {
            int taking = Math.min(CHUNK - waitingLength, octets.length - at);
            System.arraycopy(octets, at, waiting, waitingLength, taking);
            waitingLength += taking;
            at += taking;
            if (waitingLength == CHUNK) {
                running = includeWaiting();
                waitingLength = 0;
            }
        }
    }

    byte[] computeTag() {
        BigInteger last = waitingLength == 0 ? running : includeWaiting();
        return writeLittleEndian(last.add(addedAtEnd).mod(WHOLE_TAG));
    }

    private BigInteger includeWaiting() {
        BigInteger chunk = readLittleEndian(waiting, 0, waitingLength).setBit(waitingLength * Byte.SIZE);
        return running.add(chunk).multiply(point).mod(PRIME);
    }

    private static BigInteger clampPoint(byte[] key) {
        byte[] clamped = Arrays.copyOf(key, CHUNK);
        for (int at : new int[] {3, 7, 11, 15}) {
            clamped[at] &= 15;
        }
        for (int at : new int[] {4, 8, 12}) {
            clamped[at] &= (byte) 252;
        }
        return readLittleEndian(clamped, 0, CHUNK);
    }

    private static BigInteger readLittleEndian(byte[] octets, int from, int howMany) {
        byte[] mostSignificantFirst = new byte[howMany];
        for (int at = 0; at < howMany; at++) {
            mostSignificantFirst[howMany - 1 - at] = octets[from + at];
        }
        return new BigInteger(1, mostSignificantFirst);
    }

    private static byte[] writeLittleEndian(BigInteger number) {
        byte[] octets = new byte[CHUNK];
        BigInteger left = number;
        for (int at = 0; at < CHUNK; at++) {
            octets[at] = left.byteValue();
            left = left.shiftRight(Byte.SIZE);
        }
        return octets;
    }
}
