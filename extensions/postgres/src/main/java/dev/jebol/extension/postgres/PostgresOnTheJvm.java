package dev.jebol.extension.postgres;

import dev.jebol.application.Extension;
import dev.jebol.application.ExtensionCommand;
import dev.jebol.application.ExtensionProvider;
import dev.jebol.application.HandleType;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;

public final class PostgresOnTheJvm implements ExtensionProvider {

    static final String NAME = "postgres";

    static final String VERSION = "1.0.0";

    private static final String SCHEME = "postgres-scheme.reb";

    private static final String HEADER = "REBOL [Title: {JEBOL Postgres Extension} Name: postgres Type: module"
            + " Exports: [] Version: 1.0.0 License: Apache-2.0]";

    @Override
    public Extension provide() {
        List<ExtensionCommand> commands = Stream.concat(
                PostgresCommands.commands().stream(), SchemeCommands.commands().stream()).toList();
        Extension extension = new Extension(NAME, VERSION, commands).withHeader(HEADER).withScript(readScheme());
        for (HandleType type : PostgresCommands.handleTypes()) {
            extension = extension.withHandleType(type);
        }
        return extension;
    }

    private static String readScheme() {
        try (InputStream in = PostgresOnTheJvm.class.getResourceAsStream(SCHEME)) {
            if (in == null) {
                throw new IllegalStateException("the extension's jar carries no " + SCHEME);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
