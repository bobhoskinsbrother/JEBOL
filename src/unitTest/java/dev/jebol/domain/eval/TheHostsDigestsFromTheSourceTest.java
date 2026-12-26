package dev.jebol.domain.eval;

import dev.jebol.domain.host.DigestPort;
import dev.jebol.domain.host.JvmDigests;
import dev.jebol.domain.value.Raised;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class TheHostsDigestsFromTheSourceTest {

    private static byte[] readTheBytesOf(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static DigestPort makeAHostWithOnly(String... methods) {
        Set<String> able = Set.of(methods);
        return new DigestPort() {

            @Override
            public Set<String> methods() {
                return able;
            }

            @Override
            public RunningDigest start(String method) {
                throw new DigestPort.Refused("feature-na", method);
            }

            @Override
            public byte[] digestOf(String method, byte[] octets) {
                throw new DigestPort.Refused("feature-na", method);
            }

            @Override
            public byte[] digestWithKey(String method, byte[] octets, byte[] key) {
                throw new DigestPort.Refused("feature-na", method);
            }
        };
    }

    @Test
    @DisplayName("the JVM computes the whole digest catalogue of R3's Core product")
    void computesTheWholeCatalogueOnTheJvm() {
        Encodings encodings = new Encodings(new JvmDigests());

        assertThat(encodings.listChecksumMethods()).containsExactly(
                "adler32", "crc24", "crc32", "md5", "sha1", "sha224", "sha256", "sha384", "sha512",
                "xxh3", "xxh32", "xxh64", "xxh128", "tcp");
    }

    @Test
    @DisplayName("a host with less has less, and its own Java digests always")
    void offersLessOnAHostWithLess() {
        Encodings encodings = new Encodings(makeAHostWithOnly("sha256"));

        assertThat(encodings.canDigest("sha256")).isTrue();
        assertThat(encodings.canDigest("sha1")).isFalse();
        assertThat(encodings.canDigest("md5")).isFalse();
        assertThat(encodings.canDigest("xxh64"))
                .as("JEBOL's own digests are Java and are here whatever the host has")
                .isTrue();
        assertThat(encodings.listChecksumMethods())
                .contains("sha256", "xxh64", "crc32")
                .doesNotContain("sha1", "md5", "sha3-256", "ripemd160");
    }

    @Test
    @DisplayName("a digest the host has not got is refused by name")
    void refusesADigestTheHostHasNotGot() {
        Encodings encodings = new Encodings(makeAHostWithOnly("sha256"));

        Raised refused = catchThrowableOfType(Raised.class,
                () -> encodings.digestOf(readTheBytesOf("abc"), "sha1"));

        assertThat(refused.error().errorId()).isEqualTo("feature-na");
    }
}
