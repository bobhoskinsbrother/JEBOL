package dev.jebol.adapter.host;

import dev.jebol.domain.host.ColourScheme;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class TheSystemsColourSchemeIsReadTest {

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"0, DARK", "1, LIGHT", ", LIGHT"})
    @DisplayName("Windows is dark when AppsUseLightTheme is 0, and light when it is 1 or absent")
    void windows(Integer usesLightTheme, ColourScheme expected) {
        assertThat(SystemColourScheme.fromWindows(Optional.ofNullable(usesLightTheme))).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"Dark, DARK", "'', LIGHT", "Light, LIGHT"})
    @DisplayName("a Mac is dark when AppleInterfaceStyle is Dark, and light when it is absent")
    void mac(String interfaceStyle, ColourScheme expected) {
        assertThat(SystemColourScheme.fromMac(interfaceStyle)).isEqualTo(expected);
    }

    @Test
    @DisplayName("a Linux session with no bus is light")
    void linuxWithoutABus() {
        assertThat(SystemColourScheme.read(DesktopSystem.X11, Map.of())).isEqualTo(ColourScheme.LIGHT);
    }

    @Test
    @RunsOn(value = TestTarget.DESKTOP_MAC, because = "it compares with what the Mac's own defaults command prints")
    @DisplayName("on a Mac the setting is what defaults prints for AppleInterfaceStyle")
    void agreesWithTheMac() throws IOException {
        assertThat(SystemColourScheme.read(DesktopSystem.MACOS, Map.of())).isEqualTo(SystemColourScheme.fromMac(
                printedBy("/usr/bin/defaults", "read", "-g", "AppleInterfaceStyle")));
    }

    @Test
    @RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "it compares with what reg.exe prints of the registry")
    @DisplayName("on Windows the setting is what reg prints for AppsUseLightTheme")
    void agreesWithWindows() throws IOException {
        boolean isDark = printedBy("reg", "query", "HKCU\\" + SystemColourScheme.WINDOWS_KEY, "/v",
                SystemColourScheme.WINDOWS_NAME).endsWith("0x0");
        assertThat(SystemColourScheme.read(DesktopSystem.WINDOWS, Map.of()))
                .isEqualTo(ColourScheme.fromDarkness(isDark));
    }

    private static String printedBy(String... command) throws IOException {
        Process running = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        return new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
    }
}
