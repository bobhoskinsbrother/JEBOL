package org.jebol.optional.ciphers;

import org.jebol.domain.cipher.OneBlock;

final class Des {

    public static final int BLOCK = 8;

    private static final int[] INITIAL_PERMUTATION = {
            58, 50, 42, 34, 26, 18, 10, 2, 60, 52, 44, 36, 28, 20, 12, 4,
            62, 54, 46, 38, 30, 22, 14, 6, 64, 56, 48, 40, 32, 24, 16, 8,
            57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3,
            61, 53, 45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7};

    private static final int[] FINAL_PERMUTATION = {
            40, 8, 48, 16, 56, 24, 64, 32, 39, 7, 47, 15, 55, 23, 63, 31,
            38, 6, 46, 14, 54, 22, 62, 30, 37, 5, 45, 13, 53, 21, 61, 29,
            36, 4, 44, 12, 52, 20, 60, 28, 35, 3, 43, 11, 51, 19, 59, 27,
            34, 2, 42, 10, 50, 18, 58, 26, 33, 1, 41, 9, 49, 17, 57, 25};

    private static final int[] EXPANSION = {
            32, 1, 2, 3, 4, 5, 4, 5, 6, 7, 8, 9, 8, 9, 10, 11, 12, 13, 12, 13, 14, 15, 16, 17,
            16, 17, 18, 19, 20, 21, 20, 21, 22, 23, 24, 25, 24, 25, 26, 27, 28, 29, 28, 29, 30, 31, 32, 1};

    private static final int[] ROUND_PERMUTATION = {
            16, 7, 20, 21, 29, 12, 28, 17, 1, 15, 23, 26, 5, 18, 31, 10,
            2, 8, 24, 14, 32, 27, 3, 9, 19, 13, 30, 6, 22, 11, 4, 25};

    private static final int[] KEY_CHOICE_ONE = {
            57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18,
            10, 2, 59, 51, 43, 35, 27, 19, 11, 3, 60, 52, 44, 36,
            63, 55, 47, 39, 31, 23, 15, 7, 62, 54, 46, 38, 30, 22,
            14, 6, 61, 53, 45, 37, 29, 21, 13, 5, 28, 20, 12, 4};

    private static final int[] KEY_CHOICE_TWO = {
            14, 17, 11, 24, 1, 5, 3, 28, 15, 6, 21, 10, 23, 19, 12, 4,
            26, 8, 16, 7, 27, 20, 13, 2, 41, 52, 31, 37, 47, 55, 30, 40,
            51, 45, 33, 48, 44, 49, 39, 56, 34, 53, 46, 42, 50, 36, 29, 32};

    private static final int[] KEY_SHIFTS = {1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1};

    private static final int[][] SUBSTITUTIONS = {
            {14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7,
                    0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8,
                    4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0,
                    15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13},
            {15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10,
                    3, 13, 4, 7, 15, 2, 8, 14, 12, 0, 1, 10, 6, 9, 11, 5,
                    0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15,
                    13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9},
            {10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8,
                    13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1,
                    13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7,
                    1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12},
            {7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15,
                    13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9,
                    10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4,
                    3, 15, 0, 6, 10, 1, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14},
            {2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9,
                    14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6,
                    4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14,
                    11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3},
            {12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11,
                    10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8,
                    9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6,
                    4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13},
            {4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1,
                    13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6,
                    1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2,
                    6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12},
            {13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7,
                    1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2,
                    7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8,
                    2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11}};

    private Des() {
    }

    public static OneBlock keyWith(byte[] key, boolean deciphering) {
        if (key.length != 8) {
            throw new IllegalArgumentException("a DES key is 8 bytes, not " + key.length);
        }
        long[] schedule = scheduleFor(key, deciphering);
        return block -> transform(block, schedule);
    }

    public static OneBlock tripleKeyWith(byte[] key, boolean deciphering) {
        if (key.length != 24) {
            throw new IllegalArgumentException("a triple DES key is 24 bytes, not " + key.length);
        }
        long[] first = scheduleFor(slice(key, 0), deciphering);
        long[] second = scheduleFor(slice(key, 8), !deciphering);
        long[] third = scheduleFor(slice(key, 16), deciphering);
        return deciphering
                ? block -> transform(transform(transform(block, third), second), first)
                : block -> transform(transform(transform(block, first), second), third);
    }

    private static byte[] slice(byte[] key, int from) {
        byte[] part = new byte[8];
        System.arraycopy(key, from, part, 0, 8);
        return part;
    }

    private static long[] scheduleFor(byte[] key, boolean deciphering) {
        long chosen = permute(readLong(key), KEY_CHOICE_ONE, 64);
        long left = chosen >>> 28 & 0xFFFFFFFL;
        long right = chosen & 0xFFFFFFFL;
        long[] schedule = new long[16];
        for (int round = 0; round < 16; round++) {
            left = rotateTwentyEight(left, KEY_SHIFTS[round]);
            right = rotateTwentyEight(right, KEY_SHIFTS[round]);
            long subkey = permute(left << 28 | right, KEY_CHOICE_TWO, 56);
            schedule[deciphering ? 15 - round : round] = subkey;
        }
        return schedule;
    }

    private static long rotateTwentyEight(long half, int by) {
        return (half << by | half >>> (28 - by)) & 0xFFFFFFFL;
    }

    private static byte[] transform(byte[] block, long[] schedule) {
        long permuted = permute(readLong(block), INITIAL_PERMUTATION, 64);
        long left = permuted >>> 32;
        long right = permuted & 0xFFFFFFFFL;
        for (long subkey : schedule) {
            long next = left ^ mangle(right, subkey);
            left = right;
            right = next;
        }
        return writeLong(permute(right << 32 | left, FINAL_PERMUTATION, 64));
    }

    private static long mangle(long half, long subkey) {
        long expanded = permute(half, EXPANSION, 32) ^ subkey;
        long substituted = 0;
        for (int box = 0; box < 8; box++) {
            int six = (int) (expanded >>> (42 - 6 * box) & 0x3F);
            int row = (six & 0x20) >>> 4 | six & 1;
            int column = six >>> 1 & 0xF;
            substituted = substituted << 4 | SUBSTITUTIONS[box][16 * row + column];
        }
        return permute(substituted, ROUND_PERMUTATION, 32);
    }

    private static long permute(long input, int[] table, int inputWidth) {
        long output = 0;
        for (int position : table) {
            output = output << 1 | input >>> (inputWidth - position) & 1;
        }
        return output;
    }

    private static long readLong(byte[] octets) {
        long value = 0;
        for (int at = 0; at < 8; at++) {
            value = value << 8 | octets[at] & 0xFF;
        }
        return value;
    }

    private static byte[] writeLong(long value) {
        byte[] octets = new byte[8];
        for (int at = 7; at >= 0; at--) {
            octets[at] = (byte) value;
            value >>>= 8;
        }
        return octets;
    }
}
