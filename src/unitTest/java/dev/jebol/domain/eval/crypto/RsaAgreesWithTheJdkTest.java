package dev.jebol.domain.eval.crypto;

import dev.jebol.domain.eval.Encodings;
import dev.jebol.domain.host.JvmDigests;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class RsaAgreesWithTheJdkTest {

    private static final Encodings ENCODINGS = new Encodings(new JvmDigests());
    private static final Map<Integer, KeyPair> PAIRS = new HashMap<>();

    @ParameterizedTest(name = "a {0}-bit key")
    @ValueSource(ints = {1024, 1032, 2048})
    @DisplayName("PKCS #1 v1.5 enciphering here is deciphered by the JDK, and the other way")
    void enciphersAsTheJdkDoes(int bits) throws Exception {
        KeyPair pair = pairOf(bits);
        RsaKey ours = privateKeyFrom(pair);
        byte[] message = message(bits / 8 - 11, bits);

        byte[] enciphered = ours.encipher(message).orElseThrow();
        Cipher jdk = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        jdk.init(Cipher.DECRYPT_MODE, pair.getPrivate());
        assertThat(jdk.doFinal(enciphered)).isEqualTo(message);

        jdk.init(Cipher.ENCRYPT_MODE, pair.getPublic());
        assertThat(ours.decipher(jdk.doFinal(message))).hasValue(message);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"sha1, SHA-1", "sha256, SHA-256", "sha512, SHA-512"})
    @DisplayName("OAEP uses the hash named for itself and for its mask, both ways with the JDK")
    void enciphersOptimallyAsTheJdkDoes(String name, String jdkName) throws Exception {
        KeyPair pair = pairOf(2048);
        RsaKey ours = privateKeyFrom(pair);
        RsaHash hash = RsaHash.named(name, ENCODINGS).orElseThrow();
        byte[] message = message(40, name.length());
        OAEPParameterSpec parameters = new OAEPParameterSpec(jdkName, "MGF1",
                new MGF1ParameterSpec(jdkName), PSource.PSpecified.DEFAULT);
        Cipher jdk = Cipher.getInstance("RSA/ECB/OAEPPadding");

        jdk.init(Cipher.DECRYPT_MODE, pair.getPrivate(), parameters);
        assertThat(jdk.doFinal(ours.encipherOptimally(message, hash).orElseThrow())).isEqualTo(message);

        jdk.init(Cipher.ENCRYPT_MODE, pair.getPublic(), parameters);
        assertThat(ours.decipherOptimally(jdk.doFinal(message), hash)).hasValue(message);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"md5, MD5withRSA", "sha1, SHA1withRSA", "sha224, SHA224withRSA",
            "sha256, SHA256withRSA", "sha384, SHA384withRSA", "sha512, SHA512withRSA"})
    @DisplayName("a PKCS #1 v1.5 signature is the very one the JDK makes, and verifies")
    void signsAsTheJdkDoes(String name, String jdkName) throws Exception {
        KeyPair pair = pairOf(2048);
        RsaKey ours = privateKeyFrom(pair);
        RsaHash hash = RsaHash.named(name, ENCODINGS).orElseThrow();
        byte[] message = message(300, jdkName.length());
        Signature jdk = Signature.getInstance(jdkName);
        jdk.initSign(pair.getPrivate());
        jdk.update(message);
        byte[] expected = jdk.sign();

        assertThat(ours.sign(message, hash)).hasValue(expected);
        assertThat(publicKeyFrom(pair).verifies(message, expected, hash)).isTrue();
    }

    @Test
    @DisplayName("with no hash the data itself is signed, as the JDK's NONEwithRSA signs it")
    void signsDataItselfWithNoHash() throws Exception {
        KeyPair pair = pairOf(1024);
        byte[] data = message(36, 36);
        Signature jdk = Signature.getInstance("NONEwithRSA");
        jdk.initSign(pair.getPrivate());
        jdk.update(data);
        byte[] expected = jdk.sign();

        assertThat(privateKeyFrom(pair).sign(data, RsaHash.none())).hasValue(expected);
        assertThat(publicKeyFrom(pair).verifies(data, expected, RsaHash.none())).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"sha1, SHA-1", "sha256, SHA-256", "sha384, SHA-384", "sha512, SHA-512"})
    @DisplayName("a PSS signature salted as long as the hash verifies in the JDK, and the JDK's verify here")
    void signsProbabilisticallyAsTheJdkVerifies(String name, String jdkName) throws Exception {
        KeyPair pair = pairOf(2048);
        RsaKey ours = privateKeyFrom(pair);
        RsaHash hash = RsaHash.named(name, ENCODINGS).orElseThrow();
        byte[] message = message(77, jdkName.hashCode());
        int hashLength = RsaHash.named(name, ENCODINGS).orElseThrow().length();
        Signature jdk = Signature.getInstance("RSASSA-PSS");
        jdk.setParameter(new PSSParameterSpec(jdkName, "MGF1", new MGF1ParameterSpec(jdkName), hashLength, 1));
        jdk.initVerify(pair.getPublic());
        jdk.update(message);

        byte[] signature = ours.signProbabilistically(message, hash).orElseThrow();
        assertThat(jdk.verify(signature)).isTrue();
        assertThat(ours.signProbabilistically(message, hash).orElseThrow()).isNotEqualTo(signature);

        jdk.setParameter(new PSSParameterSpec(jdkName, "MGF1", new MGF1ParameterSpec(jdkName), 7, 1));
        jdk.initSign(pair.getPrivate());
        jdk.update(message);
        assertThat(publicKeyFrom(pair).verifiesProbabilistically(message, jdk.sign(), hash)).isTrue();
    }

    @Test
    @DisplayName("a changed message or signature, or one of the wrong length, does not verify")
    void refusesChangedSignatures() throws Exception {
        KeyPair pair = pairOf(1024);
        RsaKey ours = privateKeyFrom(pair);
        RsaHash hash = RsaHash.named("sha256", ENCODINGS).orElseThrow();
        byte[] message = message(20, 1);
        byte[] signature = ours.sign(message, hash).orElseThrow();
        byte[] salted = ours.signProbabilistically(message, hash).orElseThrow();
        byte[] changed = message.clone();
        changed[3] ^= 1;
        byte[] flipped = signature.clone();
        flipped[60] ^= 1;

        assertThat(ours.verifies(changed, signature, hash)).isFalse();
        assertThat(ours.verifies(message, flipped, hash)).isFalse();
        assertThat(ours.verifies(message, Arrays.copyOf(signature, 127), hash)).isFalse();
        assertThat(ours.verifiesProbabilistically(changed, salted, hash)).isFalse();
        assertThat(ours.verifiesProbabilistically(message, signature, hash)).isFalse();
        assertThat(ours.verifies(message, signature, RsaHash.named("sha1", ENCODINGS).orElseThrow())).isFalse();
    }

    @Test
    @DisplayName("what is too long for the padding, or not a padded block, gives nothing")
    void givesNothingForWhatCannotBePadded() throws Exception {
        RsaKey ours = privateKeyFrom(pairOf(1024));
        RsaHash hash = RsaHash.named("sha256", ENCODINGS).orElseThrow();

        assertThat(ours.encipher(new byte[118])).isEmpty();
        assertThat(ours.encipherOptimally(new byte[63], hash)).isEmpty();
        assertThat(ours.decipher(message(128, 5))).isEmpty();
        assertThat(ours.decipherOptimally(ours.encipher(new byte[10]).orElseThrow(), hash)).isEmpty();
        assertThat(ours.signProbabilistically(new byte[10], RsaHash.none())).isEmpty();
    }

    @Test
    @DisplayName("a key of public parts alone enciphers and verifies, and neither deciphers nor signs")
    void publicKeyCannotDecipherOrSign() throws Exception {
        KeyPair pair = pairOf(1024);
        RsaKey published = publicKeyFrom(pair);
        RsaHash hash = RsaHash.named("sha256", ENCODINGS).orElseThrow();
        byte[] enciphered = published.encipher(new byte[] {1, 2, 3}).orElseThrow();

        assertThat(published.canDecryptAndSign()).isFalse();
        assertThat(published.decipher(enciphered)).isEmpty();
        assertThat(published.sign(new byte[] {1}, hash)).isEmpty();
        assertThat(privateKeyFrom(pair).decipher(enciphered)).hasValue(new byte[] {1, 2, 3});
    }

    @Test
    @DisplayName("the hashes of R3's Core product are known; RIPEMD-160 without its part, SHA-3 and other words are not")
    void knowsR3sHashes() {
        assertThat(RsaHash.named("md5", ENCODINGS).orElseThrow().length()).isEqualTo(16);
        assertThat(RsaHash.named("ripemd160", ENCODINGS)).isEmpty();
        assertThat(RsaHash.named("sha224", ENCODINGS).orElseThrow().length()).isEqualTo(28);
        assertThat(RsaHash.named("sha384", ENCODINGS).orElseThrow().length()).isEqualTo(48);
        assertThat(RsaHash.named("sha3-256", ENCODINGS)).isEmpty();
        assertThat(RsaHash.named("crc32", ENCODINGS)).isEmpty();
    }

    @Test
    @DisplayName("parts whose exponents do not agree make no key")
    void refusesDisagreeingExponents() throws Exception {
        RSAPrivateCrtKey parts = (RSAPrivateCrtKey) pairOf(1024).getPrivate();

        assertThat(RsaKey.makePrivateKeyFrom(unsigned(parts.getModulus()), unsigned(parts.getPublicExponent()),
                unsigned(parts.getPrivateExponent().add(BigInteger.TWO)), unsigned(parts.getPrimeP()),
                unsigned(parts.getPrimeQ()))).isEmpty();
    }

    private static synchronized KeyPair pairOf(int bits) throws Exception {
        if (!PAIRS.containsKey(bits)) {
            KeyPairGenerator generating = KeyPairGenerator.getInstance("RSA");
            generating.initialize(bits);
            PAIRS.put(bits, generating.generateKeyPair());
        }
        return PAIRS.get(bits);
    }

    private static RsaKey privateKeyFrom(KeyPair pair) {
        RSAPrivateCrtKey parts = (RSAPrivateCrtKey) pair.getPrivate();
        return RsaKey.makePrivateKeyFrom(unsigned(parts.getModulus()), unsigned(parts.getPublicExponent()),
                unsigned(parts.getPrivateExponent()), unsigned(parts.getPrimeP()), unsigned(parts.getPrimeQ()))
                .orElseThrow();
    }

    private static RsaKey publicKeyFrom(KeyPair pair) {
        RSAPrivateCrtKey parts = (RSAPrivateCrtKey) pair.getPrivate();
        return RsaKey.makePublicKeyFrom(unsigned(parts.getModulus()), unsigned(parts.getPublicExponent()))
                .orElseThrow();
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] raw = value.toByteArray();
        return raw[0] == 0 ? Arrays.copyOfRange(raw, 1, raw.length) : raw;
    }

    private static byte[] message(int length, int seed) {
        byte[] message = new byte[length];
        new Random(seed).nextBytes(message);
        return message;
    }
}
