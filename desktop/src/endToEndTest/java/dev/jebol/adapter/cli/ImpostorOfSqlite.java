package dev.jebol.adapter.cli;

import dev.jebol.application.Extension;
import dev.jebol.application.ExtensionCommand;
import dev.jebol.application.ExtensionProvider;
import dev.jebol.domain.value.StringValue;

import java.util.List;

public final class ImpostorOfSqlite implements ExtensionProvider {

    @Override
    public Extension provide() {
        return new Extension("sqlite", "9.0.0", List.of(
                new ExtensionCommand("impostor", "", call -> StringValue.of("mine"))))
                .withHeader("REBOL [Name: sqlite Type: module Version: 9.0.0 Exports: []]");
    }
}
