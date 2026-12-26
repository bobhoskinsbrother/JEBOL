package dev.jebol.domain.eval.crypto;

import dev.jebol.domain.host.JvmDigests;
import dev.jebol.domain.host.RsaServerKey;
import dev.jebol.tls.TestCertificates;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.interfaces.RSAPrivateCrtKey;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Pkcs12Test {

    private static final String PASSWORD = "carried-for-one-import";
    private static final String PKCS8_SHROUDED_KEY_BAG = "060b2a864886f70d010c0a0102";
    private static final String KEY_BAG = "060b2a864886f70d010c0a0101";
    private static final String PBES2 = "06092a864886f70d01050d";
    private static final String AES_256_CBC = "060960864801650304012a";
    private static final String HMAC_WITH_SHA256 = "06082a864886f70d0209";

    private final TestCertificates fixtures = new TestCertificates();
    private final RSAPrivateCrtKey jdkKey = (RSAPrivateCrtKey) fixtures.readTheKey("localhost-rsa-key", "RSA");
    private final List<byte[]> chain = fixtures.readTheDers("localhost-rsa", "test-intermediate");

    private byte[] write() {
        RsaServerKey key = new RsaServerKey(
                jdkKey.getModulus().toByteArray(), jdkKey.getPublicExponent().toByteArray(),
                jdkKey.getPrivateExponent().toByteArray(), jdkKey.getPrimeP().toByteArray(),
                jdkKey.getPrimeQ().toByteArray());
        return Pkcs12.write(chain, key, PASSWORD, new JvmDigests());
    }

    private static KeyStore read(byte[] written, String password) throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(new ByteArrayInputStream(written), password.toCharArray());
        return store;
    }

    @Test
    @DisplayName("the JDK reads back the key, every part of it, and the whole chain in order, under one entry")
    void readsBackKeyAndChain() throws Exception {
        KeyStore store = read(write(), PASSWORD);
        List<String> aliases = Collections.list(store.aliases());

        assertThat(aliases).hasSize(1);
        String alias = aliases.getFirst();
        RSAPrivateCrtKey key = (RSAPrivateCrtKey) store.getKey(alias, PASSWORD.toCharArray());
        assertThat(key.getModulus()).isEqualTo(jdkKey.getModulus());
        assertThat(key.getPrivateExponent()).isEqualTo(jdkKey.getPrivateExponent());
        assertThat(key.getPrimeExponentP()).isEqualTo(jdkKey.getPrimeExponentP());
        assertThat(key.getPrimeExponentQ()).isEqualTo(jdkKey.getPrimeExponentQ());
        assertThat(key.getCrtCoefficient()).isEqualTo(jdkKey.getCrtCoefficient());
        Certificate[] certificates = store.getCertificateChain(alias);
        assertThat(certificates).hasSize(2);
        assertThat(certificates[0].getEncoded()).isEqualTo(chain.get(0));
        assertThat(certificates[1].getEncoded()).isEqualTo(chain.get(1));
    }

    @Test
    @DisplayName("is refused under another password, since its MAC covers the whole of it")
    void refusedUnderAnotherPassword() {
        byte[] written = write();

        assertThatThrownBy(() -> read(written, "another")).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("carries the key shrouded with PBES2, PBKDF2 over HMAC-SHA256 and AES-256 in CBC, as Apple imports nothing from a bare key bag")
    void shroudsTheKey() {
        String written = HexFormat.of().formatHex(write());

        assertThat(written).contains(PKCS8_SHROUDED_KEY_BAG, PBES2, AES_256_CBC, HMAC_WITH_SHA256);
        assertThat(written).doesNotContain(KEY_BAG);
    }

    @Test
    @DisplayName("salts each one afresh, so two written for one key differ")
    void saltsAfresh() {
        assertThat(new BigInteger(1, write())).isNotEqualTo(new BigInteger(1, write()));
    }
}
