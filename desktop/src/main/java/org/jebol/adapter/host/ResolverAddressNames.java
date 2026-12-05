package org.jebol.adapter.host;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.util.Optional;
import java.util.function.Supplier;

public final class ResolverAddressNames implements AddressNames {

    private final Supplier<Optional<InetAddressResolver>> resolver;

    ResolverAddressNames(Supplier<Optional<InetAddressResolver>> resolver) {
        this.resolver = resolver;
    }

    public static AddressNames builtIn() {
        return new ResolverAddressNames(BuiltInResolver::held);
    }

    @Override
    public Optional<String> nameOf(String ipv4Address) {
        Optional<InetAddressResolver> asked = resolver.get();
        if (asked.isEmpty()) {
            return AddressNames.checkedForward().nameOf(ipv4Address);
        }
        try {
            return Optional.of(asked.get().lookupByAddress(InetAddress.getByName(ipv4Address).getAddress()));
        } catch (UnknownHostException unnamed) {
            return Optional.empty();
        }
    }
}
