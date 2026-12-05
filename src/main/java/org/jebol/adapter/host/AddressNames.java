package org.jebol.adapter.host;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Optional;

@FunctionalInterface
public interface AddressNames {

    Optional<String> nameOf(String ipv4Address);

    static AddressNames checkedForward() {
        return ipv4Address -> {
            try {
                String hostName = InetAddress.getByName(ipv4Address).getHostName();
                return hostName.equals(ipv4Address) ? Optional.empty() : Optional.of(hostName);
            } catch (UnknownHostException notAddress) {
                return Optional.empty();
            }
        };
    }
}
