package org.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TheToastActivatorIsMadeFromTheIdentityTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("the installer names the same activator the app registers as it runs, made from the identity alone")
    void theInstallerAndTheAppAgreeOnTheActivator() {
        AppDeclaration declaration = ((AppReb.Declared) AppReb.read(ATestApp.smallestIn(directory).directory())).declaration();

        assertThat(declaration.identity()).isEqualTo("com.example.notes");
        assertThat(Placeholders.of(declaration).fill("${jebol.activator}", Placeholders.Escaping.PLAIN))
                .isEqualTo("{2ABA5B27-1579-3212-8A31-60A7C5F45815}");
    }
}
