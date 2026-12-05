package org.jebol.adapter.host;

import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

public final class BuiltInResolver extends InetAddressResolverProvider {

    private static final AtomicReference<InetAddressResolver> HELD = new AtomicReference<>();
    private static final String LOOPBACK = "127.0.0.1";

    @Override
    public InetAddressResolver get(Configuration configuration) {
        HELD.set(configuration.builtinResolver());
        return configuration.builtinResolver();
    }

    @Override
    public String name() {
        return "the JVM's built-in resolver, held by JEBOL";
    }

    static Optional<InetAddressResolver> held() {
        if (HELD.get() == null) {
            loadJvmsResolver();
        }
        return Optional.ofNullable(HELD.get());
    }

    private static void loadJvmsResolver() {
        AddressNames.checkedForward().nameOf(LOOPBACK);
    }
}
