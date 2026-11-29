package org.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class AMacWithNoWindowServerRunsHeadlessTest {

    @Test
    @DisplayName("on a Mac with no window server, as over SSH or in a launchd daemon, JEBOL runs headless")
    void aMacWithNoWindowServerRunsHeadless() {
        Properties properties = new Properties();

        HeadlessStart.chooseFor("Mac OS X", () -> false, properties);

        assertThat(properties.getProperty("java.awt.headless")).isEqualTo("true");
    }

    @Test
    @DisplayName("on a Mac whose window server answers, nothing is chosen")
    void aMacWithItsWindowServerChoosesNothing() {
        Properties properties = new Properties();

        HeadlessStart.chooseFor("Mac OS X", () -> true, properties);

        assertThat(properties).doesNotContainKey("java.awt.headless");
    }

    @Test
    @DisplayName("elsewhere the window server is never asked, as the JDK already knows when it has no display")
    void elsewhereNothingIsAsked() {
        Properties properties = new Properties();
        AtomicBoolean asked = new AtomicBoolean();

        HeadlessStart.chooseFor("Linux", () -> {
            asked.set(true);
            return false;
        }, properties);

        assertThat(asked).isFalse();
        assertThat(properties).doesNotContainKey("java.awt.headless");
    }

    @Test
    @DisplayName("a headless choice already made, by the command line or a launcher, is kept")
    void aChoiceAlreadyMadeIsKept() {
        Properties properties = new Properties();
        properties.setProperty("java.awt.headless", "false");

        HeadlessStart.chooseFor("Mac OS X", () -> false, properties);

        assertThat(properties.getProperty("java.awt.headless")).isEqualTo("false");
    }
}
