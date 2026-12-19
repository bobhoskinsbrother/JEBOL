package org.jebol.extension.postgres;

import org.jebol.application.Extension;
import org.jebol.application.ExtensionProvider;
import org.jebol.application.HandleType;

public final class PostgresOnTheJvm implements ExtensionProvider {

    static final String NAME = "postgres";

    static final String VERSION = "1.0.0";

    private static final String HEADER = "REBOL [Title: {JEBOL Postgres Extension} Name: postgres Type: module"
            + " Exports: [] Version: 1.0.0 License: Apache-2.0]";

    @Override
    public Extension provide() {
        Extension extension = new Extension(NAME, VERSION, new PostgresCommands().commands()).withHeader(HEADER);
        for (HandleType type : PostgresCommands.handleTypes()) {
            extension = extension.withHandleType(type);
        }
        return extension;
    }
}
