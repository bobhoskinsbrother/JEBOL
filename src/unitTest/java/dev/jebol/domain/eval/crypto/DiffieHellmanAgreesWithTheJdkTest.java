package dev.jebol.domain.eval.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.crypto.KeyAgreement;
import javax.crypto.interfaces.DHPublicKey;
import javax.crypto.spec.DHParameterSpec;
import javax.crypto.spec.DHPublicKeySpec;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Arrays;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class DiffieHellmanAgreesWithTheJdkTest {

    private static final BigInteger SECOND_OAKLEY_PRIME = new BigInteger(
            "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74020BBEA63B139B22514A08798E3404DD"
                    + "EF9519B3CD3A431B302B0A6DF25F14374FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7ED"
                    + "EE386BFB5A899FA5AE9F24117C4B1FE649286651ECE65381FFFFFFFFFFFFFFFF", 16);
    private static final BigInteger TWO = BigInteger.TWO;

    @Test
    @DisplayName("agreeing with a JDK key gives the secret the JDK agrees on, padded to the prime's width")
    void agreesAsTheJdkDoes() throws Exception {
        for (int round = 0; round < 5; round++) {
            DiffieHellmanKey ours = DiffieHellmanKey.generateFor(TWO.toByteArray(),
                    unsigned(SECOND_OAKLEY_PRIME)).orElseThrow();
            KeyPairGenerator generating = KeyPairGenerator.getInstance("DH");
            generating.initialize(new DHParameterSpec(SECOND_OAKLEY_PRIME, TWO));
            KeyPair theirs = generating.generateKeyPair();
            KeyAgreement agreeing = KeyAgreement.getInstance("DH");
            agreeing.init(theirs.getPrivate());
            agreeing.doPhase(KeyFactory.getInstance("DH").generatePublic(new DHPublicKeySpec(
                    new BigInteger(1, ours.paddedPublicValue()), SECOND_OAKLEY_PRIME, TWO)), true);
            byte[] expected = agreeing.generateSecret();

            assertThat(ours.agreeWith(unsigned(((DHPublicKey) theirs.getPublic()).getY()))).hasValue(expected);
        }
    }

    @Test
    @DisplayName("the public value is the prime's width, and no two keys share it")
    void publishesValueAsWideAsThePrime() {
        DiffieHellmanKey first = DiffieHellmanKey.generateFor(TWO.toByteArray(), unsigned(SECOND_OAKLEY_PRIME))
                .orElseThrow();
        DiffieHellmanKey second = DiffieHellmanKey.generateFor(TWO.toByteArray(), unsigned(SECOND_OAKLEY_PRIME))
                .orElseThrow();

        assertThat(first.paddedPublicValue()).hasSize(128);
        assertThat(first.paddedPublicValue()).isNotEqualTo(second.paddedPublicValue());
        assertThat(first.agreeWith(second.paddedPublicValue()).orElseThrow())
                .isEqualTo(second.agreeWith(first.paddedPublicValue()).orElseThrow());
    }

    @Test
    @DisplayName("a peer's value below two, or above the prime less two, is not agreed with, as mbedtls checks")
    void refusesValuesOutsideTheField() {
        DiffieHellmanKey ours = DiffieHellmanKey.generateFor(TWO.toByteArray(), unsigned(SECOND_OAKLEY_PRIME))
                .orElseThrow();

        assertThat(ours.agreeWith(new byte[128])).isEmpty();
        assertThat(ours.agreeWith(new byte[] {1})).isEmpty();
        assertThat(ours.agreeWith(unsigned(SECOND_OAKLEY_PRIME.subtract(BigInteger.ONE)))).isEmpty();
        assertThat(ours.agreeWith(new byte[] {2})).isPresent();
        assertThat(ours.agreeWith(unsigned(SECOND_OAKLEY_PRIME))).isEmpty();
        assertThat(ours.agreeWith(unsigned(SECOND_OAKLEY_PRIME.add(BigInteger.ONE)))).isEmpty();
    }

    @Test
    @DisplayName("a prime narrower than 64 bytes or wider than 512, or a generator outside it, makes no key")
    void refusesUnusableGroups() {
        byte[] narrow = HexFormat.of().parseHex("ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffc5");
        byte[] wide = new byte[513];
        Arrays.fill(wide, (byte) 0xff);

        assertThat(DiffieHellmanKey.generateFor(TWO.toByteArray(), narrow)).isEmpty();
        assertThat(DiffieHellmanKey.generateFor(TWO.toByteArray(), wide)).isEmpty();
        assertThat(DiffieHellmanKey.generateFor(new byte[] {0}, unsigned(SECOND_OAKLEY_PRIME))).isEmpty();
        assertThat(DiffieHellmanKey.generateFor(unsigned(SECOND_OAKLEY_PRIME), unsigned(SECOND_OAKLEY_PRIME)))
                .isEmpty();
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] raw = value.toByteArray();
        return raw[0] == 0 ? Arrays.copyOfRange(raw, 1, raw.length) : raw;
    }
}
