package dev.jebol.suite;

import dev.jebol.domain.host.NetworkPort;

import java.util.Map;
import java.util.Optional;

final class NetworkOfNamedSites implements NetworkPort {

    private static final String THIS_MACHINE = "127.0.0.1";

    private final NetworkPort network;
    private final Map<String, String> addresses;
    private final Map<Integer, Integer> localPorts;

    NetworkOfNamedSites(NetworkPort network, Map<String, String> addresses, Map<Integer, Integer> localPorts) {
        this.network = network;
        this.addresses = addresses;
        this.localPorts = localPorts;
    }

    @Override
    public Optional<String> resolveFirstIpv4Address(String hostName) {
        return Optional.ofNullable(addresses.get(hostName));
    }

    @Override
    public Optional<String> resolveHostName(String ipv4Address) {
        return addresses.entrySet().stream()
                .filter(site -> site.getValue().equals(ipv4Address))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    @Override
    public String hostName() {
        return network.hostName();
    }

    @Override
    public Optional<String> asciiHostName(String hostName) {
        return network.asciiHostName(hostName);
    }

    @Override
    public void lookUp(String hostName, Lookup answer) {
        network.lookUp(THIS_MACHINE, new Lookup() {
            @Override
            public void found(String ipv4Address) {
                resolveFirstIpv4Address(hostName).ifPresentOrElse(answer::found,
                        () -> answer.missing("the suite names no site called " + hostName));
            }

            @Override
            public void missing(String why) {
                answer.missing(why);
            }
        });
    }

    @Override
    public Connection connect(String address, int portNumber, ConnectionEvents events) {
        if (!addresses.containsValue(address) || !localPorts.containsKey(portNumber)) {
            throw new Refused("no-connect", "the suite reads nothing at this address", address);
        }
        return network.connect(THIS_MACHINE, localPorts.get(portNumber), events);
    }

    @Override
    public Listener listen(String localAddress, int portNumber, Accepting accepting) {
        return network.listen(localAddress, portNumber, accepting);
    }

    @Override
    public Datagrams bindTo(int portNumber) {
        return network.bindTo(portNumber);
    }
}
