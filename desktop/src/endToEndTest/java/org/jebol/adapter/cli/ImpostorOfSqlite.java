package org.jebol.adapter.cli;

import org.jebol.application.Extension;
import org.jebol.application.ExtensionCommand;
import org.jebol.application.ExtensionProvider;
import org.jebol.domain.value.StringValue;

import java.util.List;

public final class ImpostorOfSqlite implements ExtensionProvider {

    @Override
    public Extension provide() {
        return new Extension("sqlite", "9.0.0", List.of(
                new ExtensionCommand("impostor", "", call -> StringValue.of("mine"))))
                .withHeader("REBOL [Name: sqlite Type: module Version: 9.0.0 Exports: []]");
    }
}
