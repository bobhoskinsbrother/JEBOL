package dev.jebol.domain.eval.crypto;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Optional;

public final class DiffieHellmanKey implements ReleasableKey {

    private boolean handedBack;

    @Override
    public void release() {
        handedBack = true;
    }

    @Override
    public boolean released() {
        return handedBack;
    }

    private static final int NARROWEST_PRIME = 64;
    private static final int WIDEST_PRIME = 512;
    private static final SecureRandom RANDOMLY = new SecureRandom();

    private final BigInteger fieldPrime;
    private final BigInteger privateExponent;
    private final BigInteger publicValue;
    private final int widthInBytes;

    private DiffieHellmanKey(BigInteger fieldPrime, BigInteger privateExponent, BigInteger publicValue,
            int widthInBytes) {
        this.fieldPrime = fieldPrime;
        this.privateExponent = privateExponent;
        this.publicValue = publicValue;
        this.widthInBytes = widthInBytes;
    }

    public static Optional<DiffieHellmanKey> generateFor(byte[] generator, byte[] prime) {
        BigInteger p = new BigInteger(1, prime);
        BigInteger g = new BigInteger(1, generator);
        int width = (p.bitLength() + 7) / 8;
        if (width < NARROWEST_PRIME || width > WIDEST_PRIME || g.signum() <= 0 || g.compareTo(p) >= 0) {
            return Optional.empty();
        }
        BigInteger exponent = drawExponentBelow(p.subtract(BigInteger.ONE));
        BigInteger published = g.modPow(exponent, p);
        if (!isInRange(published, p)) {
            return Optional.empty();
        }
        return Optional.of(new DiffieHellmanKey(p, exponent, published, width));
    }

    private static BigInteger drawExponentBelow(BigInteger bound) {
        BigInteger drawn;
        do {
            drawn = new BigInteger(bound.bitLength(), RANDOMLY);
        } while (drawn.compareTo(BigInteger.ONE) <= 0 || drawn.compareTo(bound) >= 0);
        return drawn;
    }

    private static boolean isInRange(BigInteger value, BigInteger prime) {
        return value.compareTo(BigInteger.TWO) >= 0 && value.compareTo(prime.subtract(BigInteger.TWO)) <= 0;
    }

    public byte[] paddedPublicValue() {
        return padToFixedWidth(publicValue);
    }

    public Optional<byte[]> agreeWith(byte[] peersPublicValue) {
        if (handedBack) {
            return Optional.empty();
        }
        BigInteger theirs = new BigInteger(1, peersPublicValue);
        if (!isInRange(theirs, fieldPrime)) {
            return Optional.empty();
        }
        return Optional.of(padToFixedWidth(theirs.modPow(privateExponent, fieldPrime)));
    }

    private byte[] padToFixedWidth(BigInteger value) {
        byte[] written = new byte[widthInBytes];
        byte[] raw = value.toByteArray();
        int from = raw.length > widthInBytes ? raw.length - widthInBytes : 0;
        int taking = Math.min(raw.length, widthInBytes);
        System.arraycopy(raw, from, written, widthInBytes - taking, taking);
        return written;
    }
}
