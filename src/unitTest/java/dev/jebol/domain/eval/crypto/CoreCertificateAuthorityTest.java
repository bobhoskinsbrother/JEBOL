package dev.jebol.domain.eval.crypto;

import dev.jebol.domain.host.ACertificateAuthorityJudgesChains;
import dev.jebol.domain.host.CertificateAuthority;
import dev.jebol.domain.host.JvmDigests;

import java.time.Instant;

class CoreCertificateAuthorityTest extends ACertificateAuthorityJudgesChains {

    @Override
    protected CertificateAuthority trusting(Instant now, String... authorities) {
        return new CoreCertificateAuthority(fixtures.readTheDers(authorities), () -> now, new JvmDigests());
    }
}
