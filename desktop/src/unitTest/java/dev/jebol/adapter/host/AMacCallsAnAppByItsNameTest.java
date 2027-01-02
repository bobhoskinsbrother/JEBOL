package dev.jebol.adapter.host;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AMacCallsAnAppByItsNameTest {

    private static final String NAME = "apple.awt.application.name";

    private String before;

    @BeforeEach
    void forgetTheName() {
        before = System.clearProperty(NAME);
    }

    @AfterEach
    void putTheNameBack() {
        if (before == null) {
            System.clearProperty(NAME);
        } else {
            System.setProperty(NAME, before);
        }
    }

    @Test
    @DisplayName("a script's window belongs to JEBOL")
    void isJebolWithoutAName() {
        DesktopScreen.onThisMachine(new ClasspathFiles());

        assertThat(System.getProperty(NAME)).isEqualTo("JEBOL");
    }

    @Test
    @DisplayName("a packaged app's window belongs to the app, which was named as it started")
    void isTheAppThatWasNamed() {
        System.setProperty(NAME, "Notes");

        DesktopScreen.onThisMachine(new ClasspathFiles());

        assertThat(System.getProperty(NAME)).isEqualTo("Notes");
    }
}
