package org.jebol.adapter.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class APackagedAppUninstallsItselfTest {

    private static final String[] STARTED = {"--packaged", "com.example.notes", "--carried", "/opt/notes/jebol-app"};

    private static String[] startedWith(String... more) {
        String[] arguments = new String[STARTED.length + more.length];
        System.arraycopy(STARTED, 0, arguments, 0, STARTED.length);
        System.arraycopy(more, 0, arguments, STARTED.length, more.length);
        return arguments;
    }

    @Test
    @DisplayName("a packaged app started with --uninstall is asked to remove what it registered")
    void isAskedToUninstall() {
        assertThat(PackagedApp.readFrom(startedWith("--uninstall")).orElseThrow().isUninstalling()).isTrue();
    }

    @Test
    @DisplayName("one started without it runs as an app")
    void runsWithoutIt() {
        assertThat(PackagedApp.readFrom(startedWith("main.reb")).orElseThrow().isUninstalling()).isFalse();
    }

    @Test
    @DisplayName("--uninstall is the packager's switch, takes no value, and leaves the argument after it to the script")
    void leavesTheNextArgumentToTheScript() {
        assertThat(Repl.argumentsWithoutJebolOnlySwitches(startedWith("--uninstall", "main.reb")))
                .containsExactly("main.reb");
    }
}
