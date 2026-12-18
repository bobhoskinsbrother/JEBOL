package org.jebol.ios;

import org.jebol.domain.eval.crypto.CoreCertificateAuthority;
import org.jebol.domain.host.HostPorts;
import org.jebol.domain.host.WholeConnectionTls;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

final class SecureHost {

    private static final String BEGIN = "-----BEGIN CERTIFICATE-----";
    private static final String END = "-----END CERTIFICATE-----";

    private SecureHost() {
    }

    static HostPorts addTls(HostPorts host, WholeConnectionTls transport, List<byte[]> authorities) {
        if (!NativeTls.isAvailable()) {
            return host;
        }
        return host.withSecureTransport(transport)
                .withCertificateAuthority(new CoreCertificateAuthority(authorities, Instant::now, host.digests(),
                        NativeTls::systemTrusts));
    }

    static List<byte[]> readAuthorities(Path pemFile) throws IOException {
        String text = new String(Files.readAllBytes(pemFile), StandardCharsets.US_ASCII);
        List<byte[]> authorities = new ArrayList<>();
        for (int begin = text.indexOf(BEGIN); begin >= 0; begin = text.indexOf(BEGIN, begin + BEGIN.length())) {
            int end = text.indexOf(END, begin);
            if (end < 0) {
                break;
            }
            String digits = text.substring(begin + BEGIN.length(), end).replaceAll("\\s", "");
            authorities.add(Base64.getDecoder().decode(digits));
        }
        return authorities;
    }
}
