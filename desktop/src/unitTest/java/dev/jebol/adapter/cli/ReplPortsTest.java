package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.DesktopWindows;
import dev.jebol.adapter.host.ProcessEnvironment;
import dev.jebol.adapter.web.PageWindows;
import dev.jebol.adapter.web.PickedFiles;
import dev.jebol.application.Bounds;
import dev.jebol.domain.host.ConsolePort;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.WindowPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ReplPortsTest {

    private static final ConsolePort GIVEN = ConsolePort.none();

    private static HostPorts portsFor(String... arguments) {
        return Repl.portsFor(Bounds.standard(), arguments,
                new PrintStream(OutputStream.nullOutputStream()), false,
                Path.of("/"), new ProcessEnvironment(), GIVEN);
    }

    @Test
    @DisplayName("a script is given the console the command line was started on, with a screen or without")
    void givesTheScriptItsConsole() {
        assertThat(portsFor("script.r3").console()).isSameAs(GIVEN);
        assertThat(portsFor("--screen=web").console()).isSameAs(GIVEN);
    }

    @Test
    @DisplayName("a window screen brings this machine's own dialogs with it")
    void windowScreenBringsTheMachinesDialogs() {
        assertThat(portsFor("--screen=window").windows())
                .isInstanceOf(DesktopWindows.class);
    }

    @Test
    @DisplayName("a page screen brings the page's own dialogs, and files a save through the page can be sent from")
    void pageScreenBringsThePagesDialogs() {
        HostPorts ports = portsFor("--screen=web");

        assertThat(ports.windows()).isInstanceOf(PageWindows.class);
        assertThat(ports.files()).isInstanceOf(PickedFiles.class);
    }

    @Test
    @DisplayName("with no window asked for, the dialogs refuse as they always did")
    void noWindowLeavesTheDialogsRefusing() {
        assertThatExceptionOfType(WindowPort.Denied.class)
                .isThrownBy(() -> portsFor("script.r3").windows().chooseColour(Optional.empty()))
                .withMessageContaining("no screen");
    }
}
