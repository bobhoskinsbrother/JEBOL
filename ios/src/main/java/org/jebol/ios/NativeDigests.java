package org.jebol.ios;

import org.jebol.domain.host.DigestPort;
import org.jebol.domain.host.Sha3;
import org.teavm.interop.Address;
import org.teavm.interop.Import;
import org.teavm.interop.c.Include;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class NativeDigests implements DigestPort {

    private static final Set<String> IN_C = Set.of("md5", "sha1", "sha224", "sha256", "sha384", "sha512");

    private static final Map<String, Integer> CARRIED_SHA3_OUTPUT_BYTES = Map.of(
            "sha3-224", 28,
            "sha3-256", 32,
            "sha3-384", 48,
            "sha3-512", 64);

    private static final int LONGEST_DIGEST = 64;

    private static final Set<String> METHODS = everyMethod();

    private static Set<String> everyMethod() {
        Set<String> every = new HashSet<>(IN_C);
        every.addAll(CARRIED_SHA3_OUTPUT_BYTES.keySet());
        return Set.copyOf(every);
    }

    @Override
    public Set<String> methods() {
        return METHODS;
    }

    @Override
    public RunningDigest start(String method) {
        Integer sha3OutputBytes = CARRIED_SHA3_OUTPUT_BYTES.get(method);
        if (sha3OutputBytes != null) {
            Sha3 running = new Sha3(sha3OutputBytes);
            return new RunningDigest() {

                @Override
                public void add(byte[] octets, int from, int length) {
                    running.add(octets, from, length);
                }

                @Override
                public byte[] soFar() {
                    return running.copy().digest();
                }
            };
        }
        requireInC(method);
        return new RunningDigest() {

            private byte[] kept = new byte[0];

            @Override
            public void add(byte[] octets, int from, int length) {
                byte[] grown = Arrays.copyOf(kept, kept.length + length);
                System.arraycopy(octets, from, grown, kept.length, length);
                kept = grown;
            }

            @Override
            public byte[] soFar() {
                return digestOf(method, kept);
            }
        };
    }

    @Override
    public byte[] digestOf(String method, byte[] octets) {
        Integer sha3OutputBytes = CARRIED_SHA3_OUTPUT_BYTES.get(method);
        if (sha3OutputBytes != null) {
            Sha3 running = new Sha3(sha3OutputBytes);
            running.add(octets, 0, octets.length);
            return running.digest();
        }
        requireInC(method);
        byte[] out = new byte[LONGEST_DIGEST];
        int length = jebol_digest(Address.ofData(nameOf(method)), Address.ofData(atLeastOneByte(octets)),
                octets.length, Address.ofData(out));
        if (length < 0) {
            throw new Refused("feature-na", method + " is not a method this host has");
        }
        return Arrays.copyOf(out, length);
    }

    @Override
    public byte[] digestWithKey(String method, byte[] octets, byte[] key) {
        byte[] secret = key.length == 0 ? new byte[1] : key;
        Integer sha3OutputBytes = CARRIED_SHA3_OUTPUT_BYTES.get(method);
        if (sha3OutputBytes != null) {
            return Sha3.hmac(sha3OutputBytes, secret, octets);
        }
        requireInC(method);
        byte[] out = new byte[LONGEST_DIGEST];
        int length = jebol_keyed_digest(Address.ofData(nameOf(method)), Address.ofData(secret), secret.length,
                Address.ofData(atLeastOneByte(octets)), octets.length, Address.ofData(out));
        if (length < 0) {
            throw new Refused("feature-na", method + " has no keyed form here");
        }
        return Arrays.copyOf(out, length);
    }

    private static void requireInC(String method) {
        if (!IN_C.contains(method)) {
            throw new Refused("feature-na", method + " is not a method this host has");
        }
    }

    private static byte[] nameOf(String method) {
        return (method + "\0").getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] atLeastOneByte(byte[] octets) {
        return octets.length == 0 ? new byte[1] : octets;
    }

    @Import(name = "jebol_digest")
    @Include("jebol_native.h")
    private static native int jebol_digest(Address name, Address data, int count, Address out);

    @Import(name = "jebol_keyed_digest")
    @Include("jebol_native.h")
    private static native int jebol_keyed_digest(Address name, Address key, int keyLength, Address data, int count,
            Address out);
}
