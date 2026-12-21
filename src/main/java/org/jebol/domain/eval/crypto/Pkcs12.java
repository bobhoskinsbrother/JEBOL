package org.jebol.domain.eval.crypto;

import org.jebol.domain.cipher.Aes;
import org.jebol.domain.cipher.BlockModes;
import org.jebol.domain.host.DigestPort;
import org.jebol.domain.host.RsaServerKey;
import org.jebol.domain.value.Lists;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;

import static org.jebol.domain.eval.crypto.DerWriting.explicit;
import static org.jebol.domain.eval.crypto.DerWriting.integer;
import static org.jebol.domain.eval.crypto.DerWriting.join;
import static org.jebol.domain.eval.crypto.DerWriting.nothing;
import static org.jebol.domain.eval.crypto.DerWriting.objectIdentifier;
import static org.jebol.domain.eval.crypto.DerWriting.octetString;
import static org.jebol.domain.eval.crypto.DerWriting.sequence;
import static org.jebol.domain.eval.crypto.DerWriting.set;

public final class Pkcs12 {

    private static final String DATA = "1.2.840.113549.1.7.1";
    private static final String SHROUDED_KEY_BAG = "1.2.840.113549.1.12.10.1.2";
    private static final String CERTIFICATE_BAG = "1.2.840.113549.1.12.10.1.3";
    private static final String X509_CERTIFICATE = "1.2.840.113549.1.9.22.1";
    private static final String LOCAL_KEY_ID = "1.2.840.113549.1.9.21";
    private static final String RSA_ENCRYPTION = "1.2.840.113549.1.1.1";
    private static final String PBES2 = "1.2.840.113549.1.5.13";
    private static final String PBKDF2 = "1.2.840.113549.1.5.12";
    private static final String HMAC_WITH_SHA256 = "1.2.840.113549.2.9";
    private static final String AES_256_CBC = "2.16.840.1.101.3.4.1.42";
    private static final String SHA256 = "2.16.840.1.101.3.4.2.1";
    private static final String DIGEST = "sha256";
    private static final int VERSION = 3;
    private static final int ITERATIONS = 2048;
    private static final int SALT_OCTETS = 16;
    private static final int KEY_OCTETS = 32;
    private static final int DIGEST_OCTETS = 32;
    private static final int DIGEST_BLOCK_OCTETS = 64;
    private static final int MAC_KEY_PURPOSE = 3;
    private static final SecureRandom RANDOMLY = new SecureRandom();

    private Pkcs12() {
    }

    public static byte[] write(List<byte[]> chain, RsaServerKey key, String password, DigestPort digests) {
        byte[] localKeyId = digests.digestOf(DIGEST, Lists.first(chain));
        byte[][] certificateBags = new byte[chain.size()][];
        for (int at = 0; at < chain.size(); at++) {
            byte[] certificate = sequence(objectIdentifier(X509_CERTIFICATE), explicit(0, octetString(chain.get(at))));
            certificateBags[at] = at == 0
                    ? bagWithKeyId(CERTIFICATE_BAG, certificate, localKeyId)
                    : sequence(objectIdentifier(CERTIFICATE_BAG), explicit(0, certificate));
        }
        byte[] keyBag = bagWithKeyId(SHROUDED_KEY_BAG, encryptKeyInfo(writePrivateKeyInfo(key), password, digests),
                localKeyId);
        byte[] authenticatedSafe = sequence(
                wrapAsData(sequence(certificateBags)),
                wrapAsData(sequence(keyBag)));
        return sequence(integer(VERSION), wrapAsData(authenticatedSafe), writeMac(authenticatedSafe, password, digests));
    }

    private static byte[] wrapAsData(byte[] contents) {
        return sequence(objectIdentifier(DATA), explicit(0, octetString(contents)));
    }

    private static byte[] bagWithKeyId(String bagType, byte[] value, byte[] localKeyId) {
        return sequence(objectIdentifier(bagType), explicit(0, value),
                set(sequence(objectIdentifier(LOCAL_KEY_ID), set(octetString(localKeyId)))));
    }

    private static byte[] writePrivateKeyInfo(RsaServerKey key) {
        BigInteger d = new BigInteger(1, key.privateExponent());
        BigInteger p = new BigInteger(1, key.firstPrime());
        BigInteger q = new BigInteger(1, key.secondPrime());
        byte[] rsaPrivateKey = sequence(integer(0),
                integer(new BigInteger(1, key.modulus())), integer(new BigInteger(1, key.publicExponent())),
                integer(d), integer(p), integer(q),
                integer(d.mod(p.subtract(BigInteger.ONE))), integer(d.mod(q.subtract(BigInteger.ONE))),
                integer(q.modInverse(p)));
        return sequence(integer(0), sequence(objectIdentifier(RSA_ENCRYPTION), nothing()), octetString(rsaPrivateKey));
    }

    private static byte[] encryptKeyInfo(byte[] privateKeyInfo, String password, DigestPort digests) {
        byte[] salt = generateOctets(SALT_OCTETS);
        byte[] vector = generateOctets(Aes.BLOCK);
        byte[] key = deriveWithPbkdf2(password.getBytes(StandardCharsets.UTF_8), salt, digests);
        byte[] enciphered = BlockModes.chainForwards(Aes.keyWith(key, false), vector.clone(), padToBlocks(privateKeyInfo));
        byte[] algorithm = sequence(objectIdentifier(PBES2), sequence(
                sequence(objectIdentifier(PBKDF2), sequence(octetString(salt), integer(ITERATIONS),
                        sequence(objectIdentifier(HMAC_WITH_SHA256), nothing()))),
                sequence(objectIdentifier(AES_256_CBC), octetString(vector))));
        return sequence(algorithm, octetString(enciphered));
    }

    private static byte[] padToBlocks(byte[] plain) {
        int padding = Aes.BLOCK - plain.length % Aes.BLOCK;
        byte[] padded = Arrays.copyOf(plain, plain.length + padding);
        Arrays.fill(padded, plain.length, padded.length, (byte) padding);
        return padded;
    }

    private static byte[] deriveWithPbkdf2(byte[] password, byte[] salt, DigestPort digests) {
        byte[] block = digests.digestWithKey(DIGEST, join(salt, new byte[] {0, 0, 0, 1}), password);
        byte[] derived = block.clone();
        for (int round = 1; round < ITERATIONS; round++) {
            block = digests.digestWithKey(DIGEST, block, password);
            for (int at = 0; at < derived.length; at++) {
                derived[at] ^= block[at];
            }
        }
        return Arrays.copyOf(derived, KEY_OCTETS);
    }

    private static byte[] writeMac(byte[] authenticatedSafe, String password, DigestPort digests) {
        byte[] salt = generateOctets(SALT_OCTETS);
        byte[] key = deriveForMac(writeBmpString(password), salt, digests);
        byte[] mac = digests.digestWithKey(DIGEST, authenticatedSafe, key);
        return sequence(
                sequence(sequence(objectIdentifier(SHA256), nothing()), octetString(mac)),
                octetString(salt),
                integer(ITERATIONS));
    }

    private static byte[] writeBmpString(String password) {
        return join(password.getBytes(StandardCharsets.UTF_16BE), new byte[2]);
    }

    private static byte[] deriveForMac(byte[] password, byte[] salt, DigestPort digests) {
        byte[] purpose = new byte[DIGEST_BLOCK_OCTETS];
        Arrays.fill(purpose, (byte) MAC_KEY_PURPOSE);
        byte[] input = join(repeatToBlocks(salt), repeatToBlocks(password));
        byte[] hashed = digests.digestOf(DIGEST, join(purpose, input));
        for (int round = 1; round < ITERATIONS; round++) {
            hashed = digests.digestOf(DIGEST, hashed);
        }
        return Arrays.copyOf(hashed, DIGEST_OCTETS);
    }

    private static byte[] repeatToBlocks(byte[] octets) {
        if (octets.length == 0) {
            return octets;
        }
        int blocks = (octets.length + DIGEST_BLOCK_OCTETS - 1) / DIGEST_BLOCK_OCTETS;
        byte[] repeated = new byte[blocks * DIGEST_BLOCK_OCTETS];
        for (int at = 0; at < repeated.length; at++) {
            repeated[at] = octets[at % octets.length];
        }
        return repeated;
    }

    private static byte[] generateOctets(int count) {
        byte[] drawn = new byte[count];
        RANDOMLY.nextBytes(drawn);
        return drawn;
    }
}
