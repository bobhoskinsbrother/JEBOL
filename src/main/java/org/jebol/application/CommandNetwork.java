package org.jebol.application;

import org.jebol.domain.host.CertificateMistrust;
import org.jebol.domain.host.NetworkPort;

import java.util.List;
import java.util.Optional;

public interface CommandNetwork {

    NetworkPort port();

    Optional<CertificateMistrust> judge(String hostName, List<byte[]> chain);
}
