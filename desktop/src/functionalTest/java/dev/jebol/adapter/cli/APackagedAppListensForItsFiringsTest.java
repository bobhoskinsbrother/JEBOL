package dev.jebol.adapter.cli;

import dev.jebol.adapter.host.AShortFolderForASocket;
import dev.jebol.domain.host.Fired;
import dev.jebol.domain.host.Firing;
import dev.jebol.testing.RunsOn;
import dev.jebol.testing.TestTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class APackagedAppListensForItsFiringsTest {

    private static final String LAUNCHER = "Notes.exe";

    @TempDir(factory = AShortFolderForASocket.class)
    Path localAppData;

    private LaunchedBackground launchedOnWindows(String identity) {
        PackagedApp app = new PackagedApp(identity, localAppData, Optional.empty(), false, false, false);
        return LaunchedBackground.forLaunch(Optional.of(app), Optional.of(LAUNCHER), false, "Windows 11",
                Map.of("LOCALAPPDATA", localAppData.toString()), localAppData.toString());
    }

    private boolean isReachedByASecondLaunch(String identity) {
        try (LaunchedBackground first = launchedOnWindows(identity)) {
            first.listen();
            return launchedOnWindows(identity).handOverToRunningApp(new Fired(Firing.Kind.ALARM, "wake"));
        }
    }

    @Test
    @DisplayName("an app on Windows that has never run listens, though its folder is not there yet")
    void listensOnItsFirstRun() {
        assertThat(isReachedByASecondLaunch("com.example.notes")).isTrue();
    }

    @Test
    @DisplayName("an app on Windows with a long identity still listens, inside the length a socket's path may be")
    @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC},
            because = "a Windows test's own temporary folder takes the room the long identity is measured in")
    void listensUnderALongIdentity() {
        assertThat(isReachedByASecondLaunch("com.example.company.notes.for.everyone")).isTrue();
    }
}
