package dev.jebol.domain.eval.crypto;

import dev.jebol.domain.host.RsaServerKey;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Optional;

public final class RsaKey {

    private static final SecureRandom RANDOMLY = new SecureRandom();
    private static final int LEAST_PADDING = 11;
    private static final int LEAST_FILLER = 8;

    private record PrivateParts(BigInteger p, BigInteger q, BigInteger exponentModP, BigInteger exponentModQ,
            BigInteger inverseOfQ) {
    }

    private final BigInteger modulus;
    private final BigInteger publicExponent;
    private final PrivateParts privateParts;
    private final int width;
    private RsaServerKey servingParts;

    private RsaKey(BigInteger modulus, BigInteger publicExponent, PrivateParts privateParts) {
        this.modulus = modulus;
        this.publicExponent = publicExponent;
        this.privateParts = privateParts;
        this.width = (modulus.bitLength() + 7) / 8;
    }

    public boolean canDecryptAndSign() {
        return privateParts != null;
    }

    public static Optional<RsaKey> makePublicKeyFrom(byte[] modulus, byte[] publicExponent) {
        BigInteger n = new BigInteger(1, modulus);
        BigInteger e = new BigInteger(1, publicExponent);
        if (n.signum() <= 0 || e.signum() <= 0 || !n.testBit(0) || n.bitLength() < 16) {
            return Optional.empty();
        }
        return Optional.of(new RsaKey(n, e, null));
    }

    public static Optional<RsaKey> makePrivateKeyFrom(byte[] modulus, byte[] publicExponent,
                                                      byte[] privateExponent, byte[] firstPrime, byte[] secondPrime) {
        BigInteger n = new BigInteger(1, modulus);
        BigInteger e = new BigInteger(1, publicExponent);
        BigInteger d = new BigInteger(1, privateExponent);
        BigInteger p = new BigInteger(1, firstPrime);
        BigInteger q = new BigInteger(1, secondPrime);
        if (p.signum() <= 0 || q.signum() <= 0 || !p.multiply(q).equals(n) || n.bitLength() < 16
                || !doExponentsAgree(e, d, p, q)) {
            return Optional.empty();
        }
        BigInteger one = BigInteger.ONE;
        RsaKey made = new RsaKey(n, e, new PrivateParts(p, q, d.mod(p.subtract(one)), d.mod(q.subtract(one)),
                q.modInverse(p)));
        made.servingParts = new RsaServerKey(modulus.clone(), publicExponent.clone(), privateExponent.clone(),
                firstPrime.clone(), secondPrime.clone());
        return Optional.of(made);
    }

    public Optional<RsaServerKey> servingParts() {
        return Optional.ofNullable(servingParts);
    }

    private static boolean doExponentsAgree(BigInteger e, BigInteger d, BigInteger p, BigInteger q) {
        BigInteger one = BigInteger.ONE;
        BigInteger belowP = p.subtract(one);
        BigInteger belowQ = q.subtract(one);
        BigInteger smallestPeriod = belowP.divide(belowP.gcd(belowQ)).multiply(belowQ);
        return e.multiply(d).mod(smallestPeriod).equals(one);
    }

    public Optional<byte[]> encipher(byte[] data) {
        int filler = width - data.length - 3;
        if (filler < LEAST_FILLER) {
            return Optional.empty();
        }
        byte[] block = new byte[width];
        block[1] = 2;
        for (int at = 2; at < 2 + filler; at++) {
            block[at] = drawNonZeroOctet();
        }
        System.arraycopy(data, 0, block, 3 + filler, data.length);
        return Optional.of(applyPublic(block));
    }

    public Optional<byte[]> decipher(byte[] enciphered) {
        return applyPrivate(enciphered).flatMap(RsaKey::unpadForEnciphering);
    }

    private static Optional<byte[]> unpadForEnciphering(byte[] block) {
        if (block[0] != 0 || block[1] != 2) {
            return Optional.empty();
        }
        int separator = 2;
        while (separator < block.length && block[separator] != 0) {
            separator++;
        }
        if (separator == block.length || separator - 2 < LEAST_FILLER) {
            return Optional.empty();
        }
        return Optional.of(Arrays.copyOfRange(block, separator + 1, block.length));
    }

    public Optional<byte[]> encipherOptimally(byte[] data, RsaHash hash) {
        int hashLength = hash.length();
        if (hash.isNone() || data.length > width - 2 * hashLength - 2) {
            return Optional.empty();
        }
        byte[] gathered = new byte[width - hashLength - 1];
        System.arraycopy(hash.digest(new byte[0]), 0, gathered, 0, hashLength);
        gathered[gathered.length - data.length - 1] = 1;
        System.arraycopy(data, 0, gathered, gathered.length - data.length, data.length);
        byte[] seed = new byte[hashLength];
        RANDOMLY.nextBytes(seed);
        mask(gathered, maskOfLength(seed, gathered.length, hash));
        mask(seed, maskOfLength(gathered, hashLength, hash));
        byte[] block = new byte[width];
        System.arraycopy(seed, 0, block, 1, hashLength);
        System.arraycopy(gathered, 0, block, 1 + hashLength, gathered.length);
        return Optional.of(applyPublic(block));
    }

    public Optional<byte[]> decipherOptimally(byte[] enciphered, RsaHash hash) {
        int hashLength = hash.length();
        if (hash.isNone() || width < 2 * hashLength + 2) {
            return Optional.empty();
        }
        return applyPrivate(enciphered).flatMap(block -> unpadOptimally(block, hash));
    }

    private Optional<byte[]> unpadOptimally(byte[] block, RsaHash hash) {
        int hashLength = hash.length();
        byte[] seed = Arrays.copyOfRange(block, 1, 1 + hashLength);
        byte[] gathered = Arrays.copyOfRange(block, 1 + hashLength, block.length);
        mask(seed, maskOfLength(gathered, hashLength, hash));
        mask(gathered, maskOfLength(seed, gathered.length, hash));
        boolean labelMatches = isSameOctets(
                Arrays.copyOf(gathered, hashLength), hash.digest(new byte[0]));
        int separator = hashLength;
        while (separator < gathered.length && gathered[separator] == 0) {
            separator++;
        }
        if (block[0] != 0 || !labelMatches || separator == gathered.length || gathered[separator] != 1) {
            return Optional.empty();
        }
        return Optional.of(Arrays.copyOfRange(gathered, separator + 1, gathered.length));
    }

    public Optional<byte[]> sign(byte[] message, RsaHash hash) {
        if (!canDecryptAndSign()) {
            return Optional.empty();
        }
        return paddedForSigning(message, hash).flatMap(this::applyPrivate);
    }

    public boolean verifies(byte[] message, byte[] signature, RsaHash hash) {
        Optional<byte[]> expected = paddedForSigning(message, hash);
        Optional<byte[]> recovered = applyPublicTo(signature);
        return expected.isPresent() && recovered.isPresent()
                && isSameOctets(expected.get(), recovered.get());
    }

    private Optional<byte[]> paddedForSigning(byte[] message, RsaHash hash) {
        byte[] encoded = hash.encodeForSigning(message);
        int filler = width - encoded.length - 3;
        if (filler < LEAST_FILLER) {
            return Optional.empty();
        }
        byte[] block = new byte[width];
        block[1] = 1;
        Arrays.fill(block, 2, 2 + filler, (byte) 0xFF);
        System.arraycopy(encoded, 0, block, 3 + filler, encoded.length);
        return Optional.of(block);
    }

    public Optional<byte[]> signProbabilistically(byte[] message, RsaHash hash) {
        int encodedBits = modulus.bitLength() - 1;
        int encodedLength = (encodedBits + 7) / 8;
        int hashLength = hash.length();
        if (!canDecryptAndSign() || hash.isNone() || encodedLength < hashLength + 2) {
            return Optional.empty();
        }
        int saltLength = encodedLength >= 2 * hashLength + 2 ? hashLength : encodedLength - hashLength - 2;
        byte[] salt = new byte[saltLength];
        RANDOMLY.nextBytes(salt);
        byte[] summary = summarise(hash.digest(message), salt, hash);
        byte[] gathered = new byte[encodedLength - hashLength - 1];
        gathered[gathered.length - saltLength - 1] = 1;
        System.arraycopy(salt, 0, gathered, gathered.length - saltLength, saltLength);
        mask(gathered, maskOfLength(summary, gathered.length, hash));
        gathered[0] &= (byte) (0xFF >>> (8 * encodedLength - encodedBits));
        byte[] encoded = new byte[encodedLength];
        System.arraycopy(gathered, 0, encoded, 0, gathered.length);
        System.arraycopy(summary, 0, encoded, gathered.length, hashLength);
        encoded[encodedLength - 1] = (byte) 0xBC;
        return applyPrivate(widen(encoded));
    }

    public boolean verifiesProbabilistically(byte[] message, byte[] signature, RsaHash hash) {
        int encodedBits = modulus.bitLength() - 1;
        int encodedLength = (encodedBits + 7) / 8;
        int hashLength = hash.length();
        Optional<byte[]> recovered = applyPublicTo(signature);
        if (hash.isNone() || recovered.isEmpty() || encodedLength < hashLength + 2) {
            return false;
        }
        byte[] whole = recovered.get();
        int unused = whole.length - encodedLength;
        for (int at = 0; at < unused; at++) {
            if (whole[at] != 0) {
                return false;
            }
        }
        byte[] encoded = Arrays.copyOfRange(whole, unused, whole.length);
        int clearedBits = 8 * encodedLength - encodedBits;
        if (encoded[encodedLength - 1] != (byte) 0xBC || (encoded[0] & 0xFF) >>> (8 - clearedBits) != 0) {
            return false;
        }
        byte[] gathered = Arrays.copyOf(encoded, encodedLength - hashLength - 1);
        byte[] summary = Arrays.copyOfRange(encoded, gathered.length, encodedLength - 1);
        mask(gathered, maskOfLength(summary, gathered.length, hash));
        gathered[0] &= (byte) (0xFF >>> clearedBits);
        int separator = 0;
        while (separator < gathered.length && gathered[separator] == 0) {
            separator++;
        }
        if (separator == gathered.length || gathered[separator] != 1) {
            return false;
        }
        byte[] salt = Arrays.copyOfRange(gathered, separator + 1, gathered.length);
        return isSameOctets(summary, summarise(hash.digest(message), salt, hash));
    }

    private static boolean isSameOctets(byte[] first, byte[] second) {
        if (first.length != second.length) {
            return false;
        }
        int differences = 0;
        for (int at = 0; at < first.length; at++) {
            differences |= first[at] ^ second[at];
        }
        return differences == 0;
    }

    private static byte[] summarise(byte[] messageHash, byte[] salt, RsaHash hash) {
        byte[] prefixed = new byte[8 + messageHash.length + salt.length];
        System.arraycopy(messageHash, 0, prefixed, 8, messageHash.length);
        System.arraycopy(salt, 0, prefixed, 8 + messageHash.length, salt.length);
        return hash.digest(prefixed);
    }

    private byte[] widen(byte[] encoded) {
        byte[] block = new byte[width];
        System.arraycopy(encoded, 0, block, width - encoded.length, encoded.length);
        return block;
    }

    private static byte[] maskOfLength(byte[] seed, int length, RsaHash hash) {
        byte[] mask = new byte[length];
        byte[] counted = Arrays.copyOf(seed, seed.length + 4);
        for (int counter = 0, filled = 0; filled < length; counter++) {
            counted[seed.length] = (byte) (counter >>> 24);
            counted[seed.length + 1] = (byte) (counter >>> 16);
            counted[seed.length + 2] = (byte) (counter >>> 8);
            counted[seed.length + 3] = (byte) counter;
            byte[] digested = hash.digest(counted);
            int taking = Math.min(digested.length, length - filled);
            System.arraycopy(digested, 0, mask, filled, taking);
            filled += taking;
        }
        return mask;
    }

    private static void mask(byte[] octets, byte[] mask) {
        for (int at = 0; at < octets.length; at++) {
            octets[at] ^= mask[at];
        }
    }

    private static byte drawNonZeroOctet() {
        byte[] one = new byte[1];
        do {
            RANDOMLY.nextBytes(one);
        } while (one[0] == 0);
        return one[0];
    }

    private byte[] applyPublic(byte[] block) {
        return writeAtWidth(new BigInteger(1, block).modPow(publicExponent, modulus));
    }

    private Optional<byte[]> applyPublicTo(byte[] signature) {
        BigInteger value = new BigInteger(1, signature);
        if (signature.length != width || value.compareTo(modulus) >= 0) {
            return Optional.empty();
        }
        return Optional.of(writeAtWidth(value.modPow(publicExponent, modulus)));
    }

    private Optional<byte[]> applyPrivate(byte[] block) {
        BigInteger value = new BigInteger(1, block);
        if (!canDecryptAndSign() || block.length != width || value.compareTo(modulus) >= 0) {
            return Optional.empty();
        }
        PrivateParts parts = privateParts;
        BigInteger modP = value.modPow(parts.exponentModP(), parts.p());
        BigInteger modQ = value.modPow(parts.exponentModQ(), parts.q());
        BigInteger combined = modP.subtract(modQ).multiply(parts.inverseOfQ()).mod(parts.p())
                .multiply(parts.q()).add(modQ);
        if (!combined.modPow(publicExponent, modulus).equals(value)) {
            return Optional.empty();
        }
        return Optional.of(writeAtWidth(combined));
    }

    private byte[] writeAtWidth(BigInteger value) {
        byte[] raw = value.toByteArray();
        byte[] written = new byte[width];
        int taking = Math.min(raw.length, width);
        System.arraycopy(raw, raw.length - taking, written, width - taking, taking);
        return written;
    }
}
