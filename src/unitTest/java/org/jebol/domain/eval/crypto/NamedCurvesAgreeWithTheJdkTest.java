package org.jebol.domain.eval.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.crypto.KeyAgreement;
import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class NamedCurvesAgreeWithTheJdkTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"secp256r1", "secp384r1", "secp521r1"})
    @DisplayName("the curve is carried here, its generator on it with the stated order")
    void carriesCurve(String name) {
        assertThat(WeierstrassCurve.findCurveNamed(name)).isPresent();
        assertThat(WeierstrassCurve.findCurveNamed(name).orElseThrow().hasValidGenerator()).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"secp256r1", "secp384r1", "secp521r1"})
    @DisplayName("agreeing with a JDK key gives the secret the JDK agrees on")
    void agreesAsTheJdkDoes(String name) throws Exception {
        for (int round = 0; round < 5; round++) {
            EllipticCurveKey ours = EllipticCurveKey.onCurve(name).orElseThrow();
            KeyPair theirs = jdkPairOn(name);
            KeyAgreement agreeing = KeyAgreement.getInstance("ECDH");
            agreeing.init(theirs.getPrivate());
            agreeing.doPhase(jdkPublicKeyAt(ours.publishPoint(), name), true);

            assertThat(ours.agreeWith(publish((ECPublicKey) theirs.getPublic(), name)))
                    .hasValue(agreeing.generateSecret());
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"secp256r1", "secp384r1", "secp521r1"})
    @DisplayName("the JDK verifies what is signed here, and a changed hash fails it")
    void signsWhatTheJdkVerifies(String name) throws Exception {
        EllipticCurveKey ours = EllipticCurveKey.onCurve(name).orElseThrow();
        byte[] hash = hashOfLength(32, name.hashCode());
        byte[] signature = ours.sign(hash).orElseThrow();
        PublicKey published = jdkPublicKeyAt(ours.publishPoint(), name);

        assertThat(jdkVerifies(published, hash, signature)).isTrue();
        hash[0] ^= 1;
        assertThat(jdkVerifies(published, hash, signature)).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"secp256r1", "secp384r1", "secp521r1"})
    @DisplayName("what the JDK signs is verified here, by the key and by its published point")
    void verifiesWhatTheJdkSigns(String name) throws Exception {
        KeyPair theirs = jdkPairOn(name);
        byte[] hash = hashOfLength(48, name.length());
        Signature signing = Signature.getInstance("NONEwithECDSA");
        signing.initSign(theirs.getPrivate());
        signing.update(hash);
        byte[] signature = signing.sign();
        byte[] point = publish((ECPublicKey) theirs.getPublic(), name);

        assertThat(EllipticCurveKey.verifiesWithPublishedPoint(point, name, hash, signature)).isTrue();
        byte[] changed = hash.clone();
        changed[5] ^= 0x40;
        assertThat(EllipticCurveKey.verifiesWithPublishedPoint(point, name, changed, signature)).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"secp256r1", "secp384r1", "secp521r1"})
    @DisplayName("a point that is not on the curve is not agreed with")
    void refusesPointOffCurve(String name) throws Exception {
        EllipticCurveKey ours = EllipticCurveKey.onCurve(name).orElseThrow();
        byte[] point = publish((ECPublicKey) jdkPairOn(name).getPublic(), name);
        point[point.length - 1] ^= 1;

        assertThat(ours.agreeWith(point)).isEmpty();
    }

    private static KeyPair jdkPairOn(String name) throws Exception {
        KeyPairGenerator generating = KeyPairGenerator.getInstance("EC");
        generating.initialize(new ECGenParameterSpec(name));
        return generating.generateKeyPair();
    }

    private static ECParameterSpec jdkCurve(String name) throws Exception {
        AlgorithmParameters describing = AlgorithmParameters.getInstance("EC");
        describing.init(new ECGenParameterSpec(name));
        return describing.getParameterSpec(ECParameterSpec.class);
    }

    private static int width(String name) throws Exception {
        return (jdkCurve(name).getCurve().getField().getFieldSize() + 7) / 8;
    }

    private static PublicKey jdkPublicKeyAt(byte[] point, String name) throws Exception {
        int width = width(name);
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(point, 1, 1 + width));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(point, 1 + width, point.length));
        return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), jdkCurve(name)));
    }

    private static byte[] publish(ECPublicKey key, String name) throws Exception {
        int width = width(name);
        byte[] point = new byte[1 + 2 * width];
        point[0] = 4;
        writeRightAligned(key.getW().getAffineX(), point, 1, width);
        writeRightAligned(key.getW().getAffineY(), point, 1 + width, width);
        return point;
    }

    private static void writeRightAligned(BigInteger value, byte[] into, int at, int width) {
        byte[] raw = value.toByteArray();
        int taking = Math.min(raw.length, width);
        System.arraycopy(raw, raw.length - taking, into, at + width - taking, taking);
    }

    private static boolean jdkVerifies(PublicKey key, byte[] hash, byte[] signature) throws Exception {
        Signature checking = Signature.getInstance("NONEwithECDSA");
        checking.initVerify(key);
        checking.update(hash);
        return checking.verify(signature);
    }

    private static byte[] hashOfLength(int length, int seed) {
        byte[] hash = new byte[length];
        new Random(seed).nextBytes(hash);
        return hash;
    }
}
