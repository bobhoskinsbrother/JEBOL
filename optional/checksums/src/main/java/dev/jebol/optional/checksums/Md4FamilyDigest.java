package dev.jebol.optional.checksums;

import dev.jebol.domain.host.DigestPort;

abstract class Md4FamilyDigest implements DigestPort.RunningDigest {

    private static final int BLOCK_BYTES = 64;
    private static final int WORDS_IN_BLOCK = 16;
    private static final int LENGTH_STARTS_AT = 56;
    private static final byte END_MARK = (byte) 0x80;

    private final int[] words;
    private final byte[] partial = new byte[BLOCK_BYTES];
    private int held;
    private long total;

    Md4FamilyDigest(int[] startingWords) {
        this.words = startingWords.clone();
    }

    abstract void compress(int[] words, int[] block);

    @Override
    public void add(byte[] octets, int from, int length) {
        total += length;
        int at = from;
        int end = from + length;
        while (at < end) {
            int taken = Math.min(BLOCK_BYTES - held, end - at);
            System.arraycopy(octets, at, partial, held, taken);
            held += taken;
            at += taken;
            if (held == BLOCK_BYTES) {
                compress(words, readBlockAt(partial, 0));
                held = 0;
            }
        }
    }

    @Override
    public byte[] soFar() {
        int[] finished = words.clone();
        byte[] padded = padPartial();
        for (int at = 0; at < padded.length; at += BLOCK_BYTES) {
            compress(finished, readBlockAt(padded, at));
        }
        return writeLittleEndian(finished);
    }

    private byte[] padPartial() {
        byte[] padded = new byte[held < LENGTH_STARTS_AT ? BLOCK_BYTES : 2 * BLOCK_BYTES];
        System.arraycopy(partial, 0, padded, 0, held);
        padded[held] = END_MARK;
        long bits = total * 8;
        for (int at = 0; at < 8; at++) {
            padded[padded.length - 8 + at] = (byte) (bits >>> at * 8);
        }
        return padded;
    }

    private static int[] readBlockAt(byte[] octets, int from) {
        int[] block = new int[WORDS_IN_BLOCK];
        for (int word = 0; word < WORDS_IN_BLOCK; word++) {
            int at = from + word * 4;
            block[word] = octets[at] & 0xFF
                    | (octets[at + 1] & 0xFF) << 8
                    | (octets[at + 2] & 0xFF) << 16
                    | (octets[at + 3] & 0xFF) << 24;
        }
        return block;
    }

    private static byte[] writeLittleEndian(int[] words) {
        byte[] digest = new byte[words.length * 4];
        for (int word = 0; word < words.length; word++) {
            for (int at = 0; at < 4; at++) {
                digest[word * 4 + at] = (byte) (words[word] >>> at * 8);
            }
        }
        return digest;
    }
}
