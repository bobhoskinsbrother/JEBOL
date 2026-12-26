package dev.jebol.application;

import dev.jebol.domain.host.CertificateMistrust;
import dev.jebol.domain.host.NetworkPort;

import java.util.List;
import java.util.Optional;

public interface CommandNetwork {

    NetworkPort port();

    Optional<CertificateMistrust> judge(String hostName, List<byte[]> chain);
}
