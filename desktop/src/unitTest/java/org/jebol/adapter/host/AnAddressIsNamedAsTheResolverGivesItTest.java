package org.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class AnAddressIsNamedAsTheResolverGivesItTest {

    private record ADirectory(Map<String, String> namesByAddress, Map<String, String> addressesByName)
            implements InetAddressResolver {

        @Override
        public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
            String address = addressesByName.get(host);
            if (address == null) {
                throw new UnknownHostException(host);
            }
            return Stream.of(InetAddress.getByName(address));
        }

        @Override
        public String lookupByAddress(byte[] address) throws UnknownHostException {
            String written = InetAddress.getByAddress(address).getHostAddress();
            return Optional.ofNullable(namesByAddress.get(written))
                    .orElseThrow(() -> new UnknownHostException(Arrays.toString(address)));
        }
    }

    @Test
    @DisplayName("an address is given the name the resolver has for it, though that name leads elsewhere, as gethostbyaddr gives it to r3")
    void theNameIsNotCheckedForward() {
        ADirectory directory = new ADirectory(Map.of("127.0.0.1", "server-name"), Map.of("server-name", "192.0.2.60"));

        assertThat(new ResolverAddressNames(() -> Optional.of(directory)).nameOf("127.0.0.1")).contains("server-name");
    }

    @Test
    @DisplayName("an address the resolver has no name for has none")
    void anUnnamedAddressHasNoName() {
        ADirectory directory = new ADirectory(Map.of(), Map.of());

        assertThat(new ResolverAddressNames(() -> Optional.of(directory)).nameOf("192.0.2.7")).isEmpty();
    }

    @Test
    @DisplayName("the JVM's own resolver is the one held, once the JVM has resolved a name")
    void theJvmsResolverIsHeld() {
        assertThat(BuiltInResolver.held()).isPresent();
    }
}
