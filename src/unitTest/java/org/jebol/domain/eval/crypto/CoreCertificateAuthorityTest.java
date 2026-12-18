package org.jebol.domain.eval.crypto;

import org.jebol.domain.host.ACertificateAuthorityJudgesChains;
import org.jebol.domain.host.CertificateAuthority;
import org.jebol.domain.host.JvmDigests;

import java.time.Instant;

class CoreCertificateAuthorityTest extends ACertificateAuthorityJudgesChains {

    @Override
    protected CertificateAuthority trusting(Instant now, String... authorities) {
        return new CoreCertificateAuthority(fixtures.readTheDers(authorities), () -> now, new JvmDigests());
    }
}
