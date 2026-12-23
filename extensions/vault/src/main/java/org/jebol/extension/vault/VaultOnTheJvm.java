package org.jebol.extension.vault;

import org.jebol.application.Extension;
import org.jebol.application.ExtensionProvider;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class VaultOnTheJvm implements ExtensionProvider {

    private static final String MODULE = "vault.reb";

    private static final String HEADER = "REBOL [Title: {JEBOL Vault Extension} Name: vault Type: module"
            + " Exports: [] Version: 1.0.0 License: Apache-2.0]";

    @Override
    public Extension provide() {
        return new Extension("vault", "1.0.0", List.of()).withHeader(HEADER).withScript(readModule());
    }

    private static String readModule() {
        try (InputStream in = VaultOnTheJvm.class.getResourceAsStream(MODULE)) {
            if (in == null) {
                throw new IllegalStateException("the extension's jar carries no " + MODULE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
