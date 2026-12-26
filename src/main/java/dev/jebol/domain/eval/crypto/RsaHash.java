package dev.jebol.domain.eval.crypto;

import dev.jebol.domain.eval.Encodings;

import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

public final class RsaHash {

    private record Known(int length, String digestInfo) {
    }

    private static final Map<String, Known> KNOWN = Map.of(
            "md5", new Known(16, "3020300c06082a864886f70d020505000410"),
            "sha1", new Known(20, "3021300906052b0e03021a05000414"),
            "sha224", new Known(28, "302d300d06096086480165030402040500041c"),
            "sha256", new Known(32, "3031300d060960864801650304020105000420"),
            "sha384", new Known(48, "3041300d060960864801650304020205000430"),
            "sha512", new Known(64, "3051300d060960864801650304020305000440"),
            "ripemd160", new Known(20, "3021300906052b2403020105000414"));

    private final UnaryOperator<byte[]> digesting;
    private final int length;
    private final byte[] digestInfo;

    private RsaHash(UnaryOperator<byte[]> digesting, int length, byte[] digestInfo) {
        this.digesting = digesting;
        this.length = length;
        this.digestInfo = digestInfo;
    }

    public static Optional<RsaHash> named(String name, Encodings encodings) {
        return Optional.ofNullable(KNOWN.get(name))
                .filter(known -> encodings.canDigest(name))
                .map(known -> new RsaHash(message -> encodings.digestOf(message, name),
                        known.length(), readHex(known.digestInfo())));
    }

    private static byte[] readHex(String digits) {
        byte[] octets = new byte[digits.length() / 2];
        for (int at = 0; at < octets.length; at++) {
            octets[at] = (byte) Integer.parseInt(digits.substring(2 * at, 2 * at + 2), 16);
        }
        return octets;
    }

    public static RsaHash none() {
        return new RsaHash(UnaryOperator.identity(), 0, new byte[0]);
    }

    boolean isNone() {
        return length == 0;
    }

    int length() {
        return length;
    }

    byte[] digest(byte[] message) {
        return digesting.apply(message);
    }

    byte[] encodeForSigning(byte[] message) {
        byte[] digested = digest(message);
        byte[] encoded = new byte[digestInfo.length + digested.length];
        System.arraycopy(digestInfo, 0, encoded, 0, digestInfo.length);
        System.arraycopy(digested, 0, encoded, digestInfo.length, digested.length);
        return encoded;
    }
}
