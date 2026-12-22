package org.jebol.domain.eval;

import org.jebol.domain.host.DigestPort;

import java.util.Arrays;
import java.util.function.UnaryOperator;

final class KeptOctetsDigest implements DigestPort.RunningDigest {

    private final UnaryOperator<byte[]> digesting;

    private byte[] kept = new byte[0];

    private int length;

    KeptOctetsDigest(UnaryOperator<byte[]> digesting) {
        this.digesting = digesting;
    }

    @Override
    public void add(byte[] octets, int from, int count) {
        if (length + count > kept.length) {
            kept = Arrays.copyOf(kept, Math.max(length + count, kept.length * 2));
        }
        System.arraycopy(octets, from, kept, length, count);
        length += count;
    }

    @Override
    public byte[] soFar() {
        return digesting.apply(Arrays.copyOf(kept, length));
    }
}
