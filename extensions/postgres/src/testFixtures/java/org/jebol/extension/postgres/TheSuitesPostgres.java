package org.jebol.extension.postgres;

import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;

public final class TheSuitesPostgres implements ParameterResolver {

    private static final ExtensionContext.Namespace SERVERS =
            ExtensionContext.Namespace.create(TheSuitesPostgres.class);

    @Override
    public boolean supportsParameter(ParameterContext parameter, ExtensionContext context) {
        return parameter.getParameter().getType() == PostgresServer.class;
    }

    @Override
    public PostgresServer resolveParameter(ParameterContext parameter, ExtensionContext context) {
        return context.getRoot().getStore(SERVERS)
                .getOrComputeIfAbsent(PostgresServer.class, absent -> new PostgresServer(), PostgresServer.class);
    }
}
