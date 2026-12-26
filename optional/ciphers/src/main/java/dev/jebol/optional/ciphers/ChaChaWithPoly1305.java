package dev.jebol.optional.ciphers;

import dev.jebol.domain.cipher.CipherWork;
import dev.jebol.domain.cipher.RunningCipher;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

final class ChaChaWithPoly1305 implements RunningCipher {

    private static final int CHUNK = 16;
    private static final int NONCE = 12;
    private static final int SEQUENCE_NUMBER = 8;
    private static final int OCTETS_KEYING_THE_TAG = 64;

    private enum Part { NONE, HEADER, MESSAGE, TAG }

    private final CipherWork work;
    private byte[] key;
    private ChaCha20 stream;
    private Poly1305 authenticating;
    private long headerLength;
    private long messageLength;
    private Part part = Part.NONE;

    ChaChaWithPoly1305(CipherWork work) {
        this.work = work;
    }

    @Override
    public int blockOctets() {
        return 0;
    }

    @Override
    public Tagging tagging() {
        return Tagging.WHEN_FINISHED_WHATEVER_RAN_BEFORE;
    }

    @Override
    public boolean start() {
        key = work.key(ChaChaCipher.KEY);
        return true;
    }

    @Override
    public int write(byte[] octets) {
        if (key != null && work.stage() == CipherWork.Stage.NOTHING_TO_READ) {
            takeHeader(octets);
            return octets.length;
        }
        if (part != Part.HEADER && part != Part.MESSAGE) {
            return REFUSED;
        }
        takeMessage(octets);
        return octets.length;
    }

    @Override
    public boolean finish() {
        if (part == Part.NONE) {
            work.moveTo(CipherWork.Stage.FINISHED);
            return false;
        }
        if (part == Part.HEADER) {
            pad(headerLength);
        } else if (part == Part.MESSAGE) {
            pad(messageLength);
        }
        part = Part.TAG;
        authenticating.add(ByteBuffer.allocate(CHUNK).order(ByteOrder.LITTLE_ENDIAN)
                .putLong(headerLength).putLong(messageLength).array());
        work.emit(authenticating.computeTag());
        work.moveTo(CipherWork.Stage.FINISHED);
        return true;
    }

    private void takeHeader(byte[] header) {
        stream = new ChaCha20(key, makeNonce(work.vectorInPlace(), header), 0);
        authenticating = new Poly1305(Arrays.copyOf(stream.keystream(OCTETS_KEYING_THE_TAG), Poly1305.KEY));
        authenticating.add(header);
        headerLength = header.length;
        messageLength = 0;
        part = Part.HEADER;
        work.moveTo(CipherWork.Stage.HEADER_TAKEN);
    }

    private void takeMessage(byte[] message) {
        if (part == Part.HEADER) {
            pad(headerLength);
            part = Part.MESSAGE;
        }
        messageLength += message.length;
        byte[] masked = stream.mask(message);
        authenticating.add(work.deciphering() ? message : masked);
        work.emit(masked);
    }

    private void pad(long length) {
        authenticating.add(new byte[(int) (-length & CHUNK - 1)]);
    }

    private static byte[] makeNonce(byte[] vector, byte[] header) {
        byte[] nonce = Arrays.copyOf(vector, NONCE);
        int folded = Math.min(header.length, SEQUENCE_NUMBER);
        for (int at = 0; at < folded; at++) {
            nonce[NONCE - folded + at] ^= header[at];
        }
        return nonce;
    }
}
