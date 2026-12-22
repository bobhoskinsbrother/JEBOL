package org.jebol.optional.ciphers;

import org.jebol.domain.cipher.CipherWork;
import org.jebol.domain.cipher.RunningCipher;

import java.nio.ByteBuffer;
import java.util.Arrays;

final class ChaChaCipher implements RunningCipher {

    static final int KEY = 32;
    private static final int OCTETS_WAITED_FOR = 16;
    private static final int NONCE = 12;

    private final CipherWork work;
    private ChaCha20 keyed;

    ChaChaCipher(CipherWork work) {
        this.work = work;
    }

    @Override
    public int blockOctets() {
        return OCTETS_WAITED_FOR;
    }

    @Override
    public boolean start() {
        byte[] vector = work.vectorInPlace();
        keyed = new ChaCha20(work.key(KEY), Arrays.copyOf(vector, NONCE), ByteBuffer.wrap(vector).getInt(NONCE));
        return true;
    }

    @Override
    public int write(byte[] octets) {
        if (keyed == null) {
            return REFUSED;
        }
        work.emit(keyed.mask(octets));
        return octets.length;
    }
}
