package dev.jebol.domain.eval;

import dev.jebol.domain.host.DigestPort;

import java.util.function.Supplier;

public record CarriedDigest(String method, int keyBlockBytes, Supplier<DigestPort.RunningDigest> starting) {

    private static final byte INNER_MASK = 0x36;

    private static final byte OUTER_MASK = 0x5c;

    byte[] digest(byte[] octets) {
        return digestOneAfterAnother(new byte[0], octets);
    }

    byte[] digestWithKey(byte[] octets, byte[] key) {
        byte[] fitted = key.length > keyBlockBytes ? digest(key) : key;
        return digestOneAfterAnother(maskKey(fitted, OUTER_MASK),
                digestOneAfterAnother(maskKey(fitted, INNER_MASK), octets));
    }

    private byte[] digestOneAfterAnother(byte[] first, byte[] second) {
        DigestPort.RunningDigest running = starting.get();
        running.add(first, 0, first.length);
        running.add(second, 0, second.length);
        return running.soFar();
    }

    private byte[] maskKey(byte[] key, byte mask) {
        byte[] masked = new byte[keyBlockBytes];
        for (int at = 0; at < keyBlockBytes; at++) {
            masked[at] = (byte) ((at < key.length ? key[at] : 0) ^ mask);
        }
        return masked;
    }
}
