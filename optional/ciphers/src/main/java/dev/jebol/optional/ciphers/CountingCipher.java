package dev.jebol.optional.ciphers;

import dev.jebol.domain.cipher.BlockKeying;
import dev.jebol.domain.cipher.CipherWork;
import dev.jebol.domain.cipher.RunningCipher;

import java.util.Arrays;
import java.util.Optional;

final class CountingCipher implements RunningCipher {

    private static final long UNSIGNED_LENGTH = 0xFFFF_FFFFL;

    private final CipherWork work;
    private final BlockKeying keying;
    private final int keyOctets;
    private final CounterWithCbcMac counting = new CounterWithCbcMac();
    private boolean started;

    CountingCipher(CipherWork work, BlockKeying keying, int keyOctets) {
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
        return Tagging.AT_EACH_WRITE;
    }

    @Override
    public boolean start() {
        counting.useKey(keying.keyWith(work.key(keyOctets), false));
        work.clampVector(CounterWithCbcMac.SHORTEST_NONCE, CounterWithCbcMac.LONGEST_NONCE);
        started = counting.start(!work.deciphering(), work.vectorAsGiven());
        if (work.tagOctets() == 0 && work.headerOctets() == 0) {
            counting.allowNoTag();
        }
        return started;
    }

    @Override
    public int write(byte[] octets) {
        return started && cipherMessage(octets) ? octets.length : REFUSED;
    }

    private boolean cipherMessage(byte[] octets) {
        long header = asUnsigned(work.headerOctets());
        long tag = work.deciphering() ? asUnsigned(work.tagOctets()) : 0;
        long message = asUnsigned(octets.length - header - tag);
        if (!counting.setLengths(header, message, work.tagOctets())
                || header + message + tag != octets.length
                || !counting.authenticate(octets, 0, (int) header)) {
            return false;
        }
        byte[] made = new byte[(int) message];
        if (!counting.update(octets, (int) header, (int) message, made, 0)) {
            return false;
        }
        work.emit(made);
        Optional<byte[]> computed = counting.finish(work.tagOctets());
        if (computed.isEmpty()) {
            return false;
        }
        if (work.deciphering()) {
            byte[] written = Arrays.copyOfRange(octets, (int) (header + message), octets.length);
            return CounterWithCbcMac.agreeInConstantTime(written, computed.get());
        }
        work.emit(computed.get());
        return true;
    }

    private static long asUnsigned(long length) {
        return length & UNSIGNED_LENGTH;
    }
}
