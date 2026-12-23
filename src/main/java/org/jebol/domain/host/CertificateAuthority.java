package org.jebol.domain.host;

import java.util.List;
import java.util.Optional;

/**
 * Who decides whether a server's certificates are to be trusted.
 *
 * <p>Given the chain exactly as the server sent it, its first certificate
 * first, the verdict is either the names that first certificate vouches for
 * or the reason it is not trusted. Whether those names cover the server the
 * script asked for is not the authority's question: the interpreter answers
 * it the same way on every host.
 *
 * <p>Specified in {@code spec/embed.allium}.
 */
public interface CertificateAuthority {

    int MOST_CERTIFICATES_SENT = 10;

    ChainVerdict judge(List<byte[]> chain);

    default Optional<CertificateMistrust> findMistrust(String hostName, List<byte[]> chain) {
        if (chain.isEmpty()) {
            return Optional.of(CertificateMistrust.NO_CERTIFICATE);
        }
        return switch (judge(chain)) {
            case ChainVerdict.Mistrusted(CertificateMistrust mistrust) -> Optional.of(mistrust);
            case ChainVerdict.Trusted trusted when !trusted.names().cover(hostName) ->
                    Optional.of(CertificateMistrust.WRONG_HOST);
            case ChainVerdict.Trusted ignored -> Optional.empty();
        };
    }
}
