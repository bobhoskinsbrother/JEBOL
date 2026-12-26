package dev.jebol.adapter.host;

import dev.jebol.domain.host.ACertificateAuthorityJudgesChains;
import dev.jebol.domain.host.CertificateAuthority;
import dev.jebol.domain.host.CertificateMistrust;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class JavaCertificateAuthorityTest extends ACertificateAuthorityJudgesChains {

    @Override
    protected CertificateAuthority trusting(Instant now, String... authorities) {
        return new JavaCertificateAuthority(fixtures.trustOnly(authorities), Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("a chain trusted by a different authority than the host's is not trusted, which the JDK's own store shows")
    void failsAgainstTheJdkStore() {
        assertThat(new JavaCertificateAuthority().judge(fixtures.readTheDers("localhost-rsa", "test-intermediate")))
                .isEqualTo(expectMistrust(CertificateMistrust.UNKNOWN_AUTHORITY));
    }
}
