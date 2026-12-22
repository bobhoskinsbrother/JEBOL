package org.jebol.domain.cipher;

import java.nio.ByteBuffer;
import java.util.Arrays;

public final class GaloisCipher implements RunningCipher {

    private static final int BLOCK = 16;
    private static final int SHORTEST_TAG = 4;
    private static final int VECTOR_USED_AS_IT_IS = 12;
    private static final int COUNT_STARTS_AT = 12;
    private static final byte REDUCTION = (byte) 0xE1;

    private final CipherWork work;
    private final BlockKeying keying;
    private final int keyOctets;

    private OneBlock keyed;
    private byte[] hashKey = new byte[BLOCK];
    private byte[] tagMask = new byte[BLOCK];
    private byte[] counter = new byte[BLOCK];
    private byte[] hashed = new byte[BLOCK];
    private byte[] keystream = new byte[BLOCK];
    private long headerLength;
    private long messageLength;

    public GaloisCipher(CipherWork work, BlockKeying keying, int keyOctets) {
        this.work = work;
        this.keying = keying;
        this.keyOctets = keyOctets;
    }

    @Override
    public int blockOctets() {
        return 0;
    }

    @Override
    public Tagging tagging() {
        return Tagging.WHEN_FINISHED;
    }

    @Override
    public boolean start() {
        keyed = keying.keyWith(work.key(keyOctets), false);
        hashKey = keyed.encipher(new byte[BLOCK]);
        byte[] vector = work.vectorAsGiven();
        if (vector.length == 0) {
            return false;
        }
        counter = countFrom(vector);
        tagMask = keyed.encipher(counter.clone());
        hashed = new byte[BLOCK];
        headerLength = 0;
        messageLength = 0;
        return true;
    }

    @Override
    public int write(byte[] octets) {
        if (keyed == null) {
            return REFUSED;
        }
        byte[] message = octets;
        int header = work.headerOctets();
        if (work.stage() == CipherWork.Stage.NOTHING_TO_READ && header != 0) {
            if (Integer.compareUnsigned(octets.length, header) < 0) {
                return REFUSED;
            }
            hashHeader(Arrays.copyOf(octets, header));
            message = Arrays.copyOfRange(octets, header, octets.length);
        }
        work.emit(mask(message));
        return octets.length;
    }

    @Override
    public boolean finish() {
        int tagOctets = work.tagOctets();
        if (tagOctets == 0) {
            return true;
        }
        finishPartHeader();
        if (tagOctets < SHORTEST_TAG || tagOctets > BLOCK) {
            return false;
        }
        if (messageLength % BLOCK != 0) {
            multiplyHashed();
        }
        byte[] tag = tagMask.clone();
        if (messageLength != 0 || headerLength != 0) {
            combineInto(hashed, lengthsInBits(headerLength, messageLength));
            multiplyHashed();
            combineInto(tag, hashed);
        }
        work.emit(Arrays.copyOf(tag, tagOctets));
        work.moveTo(CipherWork.Stage.FINISHED);
        return true;
    }

    private byte[] countFrom(byte[] vector) {
        if (vector.length == VECTOR_USED_AS_IT_IS) {
            byte[] counting = Arrays.copyOf(vector, BLOCK);
            counting[BLOCK - 1] = 1;
            return counting;
        }
        byte[] hashedVector = multiply(Arrays.copyOf(vector, BLOCK), hashKey);
        combineInto(hashedVector, lengthsInBits(0, vector.length));
        return multiply(hashedVector, hashKey);
    }

    private void hashHeader(byte[] header) {
        for (byte octet : header) {
            int within = (int) (headerLength % BLOCK);
            hashed[within] ^= octet;
            headerLength++;
            if (within == BLOCK - 1) {
                multiplyHashed();
            }
        }
    }

    private byte[] mask(byte[] message) {
        byte[] masked = new byte[message.length];
        if (message.length > 0) {
            finishPartHeader();
        }
        for (int at = 0; at < message.length; at++) {
            int within = (int) (messageLength % BLOCK);
            if (within == 0) {
                countOn();
                keystream = keyed.encipher(counter.clone());
            }
            masked[at] = (byte) (message[at] ^ keystream[within]);
            hashed[within] ^= work.deciphering() ? message[at] : masked[at];
            messageLength++;
            if (within == BLOCK - 1) {
                multiplyHashed();
            }
        }
        return masked;
    }

    private void finishPartHeader() {
        if (messageLength == 0 && headerLength % BLOCK != 0) {
            multiplyHashed();
        }
    }

    private void countOn() {
        ByteBuffer counting = ByteBuffer.wrap(counter);
        counting.putInt(COUNT_STARTS_AT, counting.getInt(COUNT_STARTS_AT) + 1);
    }

    private void multiplyHashed() {
        hashed = multiply(hashed, hashKey);
    }

    private static byte[] lengthsInBits(long header, long message) {
        return ByteBuffer.allocate(BLOCK)
                .putLong(header * Byte.SIZE).putLong(message * Byte.SIZE).array();
    }

    private static void combineInto(byte[] target, byte[] given) {
        for (int at = 0; at < given.length; at++) {
            target[at] ^= given[at];
        }
    }

    private static byte[] multiply(byte[] left, byte[] right) {
        byte[] product = new byte[BLOCK];
        byte[] running = right.clone();
        for (int bit = 0; bit < BLOCK * Byte.SIZE; bit++) {
            if ((left[bit / 8] >>> 7 - bit % 8 & 1) != 0) {
                combineInto(product, running);
            }
            boolean fellOff = (running[BLOCK - 1] & 1) != 0;
            shiftTowardsTop(running);
            if (fellOff) {
                running[0] ^= REDUCTION;
            }
        }
        return product;
    }

    private static void shiftTowardsTop(byte[] octets) {
        for (int at = BLOCK - 1; at > 0; at--) {
            octets[at] = (byte) ((octets[at] & 0xFF) >>> 1 | (octets[at - 1] & 1) << 7);
        }
        octets[0] = (byte) ((octets[0] & 0xFF) >>> 1);
    }
}
