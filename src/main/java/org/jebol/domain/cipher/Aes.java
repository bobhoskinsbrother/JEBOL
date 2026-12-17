package org.jebol.domain.cipher;

public final class Aes {

    public static final int BLOCK = 16;

    private static final int[] SUBSTITUTE = new int[256];
    private static final int[] UNSUBSTITUTE = new int[256];

    static {
        fillSubstitutions();
    }

    private Aes() {
    }

    public static OneBlock keyWith(byte[] key, boolean deciphering) {
        if (key.length != 16 && key.length != 24 && key.length != 32) {
            throw new IllegalArgumentException("an AES key is 16, 24 or 32 bytes, not " + key.length);
        }
        int[][] roundKeys = expandKey(key);
        return deciphering
                ? block -> decipher(block, roundKeys)
                : block -> encipher(block, roundKeys);
    }

    private static int[][] expandKey(byte[] key) {
        int words = key.length / 4;
        int rounds = words + 6;
        int[] expanded = new int[4 * (rounds + 1)];
        for (int at = 0; at < words; at++) {
            expanded[at] = readWordAt(key, 4 * at);
        }
        int roundConstant = 1;
        for (int at = words; at < expanded.length; at++) {
            int previous = expanded[at - 1];
            if (at % words == 0) {
                previous = substituteWord(Integer.rotateLeft(previous, 8)) ^ (roundConstant << 24);
                roundConstant = multiplyByTwo(roundConstant);
            } else if (words > 6 && at % words == 4) {
                previous = substituteWord(previous);
            }
            expanded[at] = expanded[at - words] ^ previous;
        }
        int[][] roundKeys = new int[rounds + 1][16];
        for (int round = 0; round <= rounds; round++) {
            for (int column = 0; column < 4; column++) {
                int word = expanded[4 * round + column];
                for (int row = 0; row < 4; row++) {
                    roundKeys[round][4 * column + row] = word >>> (24 - 8 * row) & 0xFF;
                }
            }
        }
        return roundKeys;
    }

    private static byte[] encipher(byte[] block, int[][] roundKeys) {
        int[] state = readState(block);
        int rounds = roundKeys.length - 1;
        addRoundKey(state, roundKeys[0]);
        for (int round = 1; round <= rounds; round++) {
            substitute(state, SUBSTITUTE);
            shiftRows(state);
            if (round < rounds) {
                mixColumns(state);
            }
            addRoundKey(state, roundKeys[round]);
        }
        return writeState(state);
    }

    private static byte[] decipher(byte[] block, int[][] roundKeys) {
        int[] state = readState(block);
        int rounds = roundKeys.length - 1;
        addRoundKey(state, roundKeys[rounds]);
        for (int round = rounds - 1; round >= 0; round--) {
            unshiftRows(state);
            substitute(state, UNSUBSTITUTE);
            addRoundKey(state, roundKeys[round]);
            if (round > 0) {
                unmixColumns(state);
            }
        }
        return writeState(state);
    }

    private static int[] readState(byte[] block) {
        int[] state = new int[BLOCK];
        for (int at = 0; at < BLOCK; at++) {
            state[at] = block[at] & 0xFF;
        }
        return state;
    }

    private static byte[] writeState(int[] state) {
        byte[] block = new byte[BLOCK];
        for (int at = 0; at < BLOCK; at++) {
            block[at] = (byte) state[at];
        }
        return block;
    }

    private static void addRoundKey(int[] state, int[] roundKey) {
        for (int at = 0; at < BLOCK; at++) {
            state[at] ^= roundKey[at];
        }
    }

    private static void substitute(int[] state, int[] table) {
        for (int at = 0; at < BLOCK; at++) {
            state[at] = table[state[at]];
        }
    }

    private static void shiftRows(int[] state) {
        int[] before = state.clone();
        for (int column = 0; column < 4; column++) {
            for (int row = 0; row < 4; row++) {
                state[4 * column + row] = before[4 * ((column + row) % 4) + row];
            }
        }
    }

    private static void unshiftRows(int[] state) {
        int[] before = state.clone();
        for (int column = 0; column < 4; column++) {
            for (int row = 0; row < 4; row++) {
                state[4 * ((column + row) % 4) + row] = before[4 * column + row];
            }
        }
    }

    private static void mixColumns(int[] state) {
        for (int column = 0; column < 4; column++) {
            int at = 4 * column;
            int a = state[at];
            int b = state[at + 1];
            int c = state[at + 2];
            int d = state[at + 3];
            state[at] = multiply(a, 2) ^ multiply(b, 3) ^ c ^ d;
            state[at + 1] = a ^ multiply(b, 2) ^ multiply(c, 3) ^ d;
            state[at + 2] = a ^ b ^ multiply(c, 2) ^ multiply(d, 3);
            state[at + 3] = multiply(a, 3) ^ b ^ c ^ multiply(d, 2);
        }
    }

    private static void unmixColumns(int[] state) {
        for (int column = 0; column < 4; column++) {
            int at = 4 * column;
            int a = state[at];
            int b = state[at + 1];
            int c = state[at + 2];
            int d = state[at + 3];
            state[at] = multiply(a, 14) ^ multiply(b, 11) ^ multiply(c, 13) ^ multiply(d, 9);
            state[at + 1] = multiply(a, 9) ^ multiply(b, 14) ^ multiply(c, 11) ^ multiply(d, 13);
            state[at + 2] = multiply(a, 13) ^ multiply(b, 9) ^ multiply(c, 14) ^ multiply(d, 11);
            state[at + 3] = multiply(a, 11) ^ multiply(b, 13) ^ multiply(c, 9) ^ multiply(d, 14);
        }
    }

    private static int readWordAt(byte[] octets, int at) {
        return (octets[at] & 0xFF) << 24 | (octets[at + 1] & 0xFF) << 16
                | (octets[at + 2] & 0xFF) << 8 | octets[at + 3] & 0xFF;
    }

    private static int substituteWord(int word) {
        return SUBSTITUTE[word >>> 24] << 24 | SUBSTITUTE[word >>> 16 & 0xFF] << 16
                | SUBSTITUTE[word >>> 8 & 0xFF] << 8 | SUBSTITUTE[word & 0xFF];
    }

    private static int multiplyByTwo(int value) {
        int doubled = value << 1;
        return (doubled & 0x100) != 0 ? (doubled ^ 0x11B) & 0xFF : doubled;
    }

    private static int multiply(int value, int by) {
        int product = 0;
        int running = value;
        for (int remaining = by; remaining != 0; remaining >>>= 1) {
            if ((remaining & 1) != 0) {
                product ^= running;
            }
            running = multiplyByTwo(running);
        }
        return product;
    }

    private static void fillSubstitutions() {
        for (int value = 0; value < 256; value++) {
            int inverse = invert(value);
            int affine = inverse ^ Integer.rotateLeft(inverse, 1) ^ Integer.rotateLeft(inverse, 2)
                    ^ Integer.rotateLeft(inverse, 3) ^ Integer.rotateLeft(inverse, 4);
            int folded = (affine ^ affine >>> 8) & 0xFF ^ 0x63;
            SUBSTITUTE[value] = folded;
            UNSUBSTITUTE[folded] = value;
        }
    }

    private static int invert(int value) {
        if (value == 0) {
            return 0;
        }
        int power = value;
        for (int step = 0; step < 253; step++) {
            power = multiply(power, value);
        }
        return power;
    }
}
