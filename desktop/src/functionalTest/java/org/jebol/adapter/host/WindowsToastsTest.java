package org.jebol.adapter.host;

import org.jebol.domain.host.Notification;
import org.jebol.domain.host.NotificationAnswers;
import org.jebol.domain.host.NotificationPort;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(120)
@RunsOn(value = TestTarget.DESKTOP_WINDOWS, because = "Windows' own toasts, over WinRT and COM")
class WindowsToastsTest {

    private static final String IDENTITY = freshIdentity("shown");
    private static final String REFUSED = freshIdentity("refused");
    private static final String SWITCHES = "HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Notifications\\Settings\\";
    private static final List<WindowsAppRegistration> REGISTRATIONS = List.of(registration(IDENTITY), registration(REFUSED));
    private static WindowsToasts toasts;
    private static final BlockingQueue<String> HEARD = new LinkedBlockingQueue<>();

    private static String freshIdentity(String purpose) {
        return "org.jebol.probe.toasts." + purpose + "." + UUID.randomUUID().toString().substring(0, 8);
    }

    private static WindowsAppRegistration registration(String identity) {
        return WindowsAppRegistration.of(identity, "JEBOL toasts", Path.of("C:\\nowhere\\toasts.exe"), Optional.empty());
    }

    @BeforeAll
    static void registerTheApps() {
        assertThat(REGISTRATIONS).allMatch(WindowsAppRegistration::register);
        toasts = WindowsToasts.startedFor(IDENTITY);
        toasts.hear(new NotificationAnswers() {
            @Override
            public void clicked(String key) {
                HEARD.add("clicked " + key + elsewhereThanTheCallbackThread());
            }

            @Override
            public void dismissed(String key) {
                HEARD.add("dismissed " + key + elsewhereThanTheCallbackThread());
            }
        });
    }

    private static String elsewhereThanTheCallbackThread() {
        return SingleThreadCallback.windows().isCurrent() ? "" : " on " + Thread.currentThread().getName();
    }

    @AfterEach
    void clearTheHistory() throws Exception {
        powershell(loadingWinRt() + "try { [Windows.UI.Notifications.ToastNotificationManager]::History.Clear('"
                + IDENTITY + "') } catch { }; exit 0");
        HEARD.clear();
    }

    @AfterAll
    static void unregisterTheApps() throws Exception {
        REGISTRATIONS.forEach(WindowsAppRegistration::uninstall);
        for (String identity : List.of(IDENTITY, REFUSED)) {
            powershell("Remove-Item -Path '" + SWITCHES + identity + "' -Recurse -Force -ErrorAction SilentlyContinue;"
                    + " exit 0");
        }
    }

    private static String loadingWinRt() {
        return "[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime]"
                + " | Out-Null; ";
    }

    private static List<String> tagsInTheHistory() throws Exception {
        return powershell(loadingWinRt() + "[Windows.UI.Notifications.ToastNotificationManager]::History.GetHistory('"
                + IDENTITY + "') | ForEach-Object { $_.Tag + '|' + $_.Group }").lines().filter(line -> !line.isBlank())
                .toList();
    }

    private static String powershell(String command) throws IOException, InterruptedException {
        String encoded = Base64.getEncoder().encodeToString(command.getBytes(StandardCharsets.UTF_16LE));
        Process running = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded)
                .redirectErrorStream(true).start();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(said).isZero();
        return said;
    }

    private static void clickThroughCom(String launched) throws Exception {
        powershell("""
                Add-Type -TypeDefinition @'
                using System;
                using System.Runtime.InteropServices;
                [ComImport, Guid("53E31837-6600-4A81-9395-75CFFE746F94"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
                public interface INotificationActivationCallback {
                    void Activate([MarshalAs(UnmanagedType.LPWStr)] string app, [MarshalAs(UnmanagedType.LPWStr)] string arguments, IntPtr data, uint count);
                }
                public static class Click {
                    public static void On(string activator, string app, string arguments) {
                        Type type = Type.GetTypeFromCLSID(new Guid(activator));
                        object made = Activator.CreateInstance(type);
                        ((INotificationActivationCallback) made).Activate(app, arguments, IntPtr.Zero, 0);
                    }
                }
                '@
                [Click]::On('%s', '%s', '%s')
                """.formatted(WindowsAppRegistration.activatorFor(IDENTITY), IDENTITY, launched));
    }

    @Test
    @DisplayName("show puts the toast in Windows' history under its key's tag and JEBOL's group, and takeBack takes it out")
    void showsAndTakesBack() throws Exception {
        toasts.show(new Notification("tinbox", "New message", Optional.of("From Ada")));
        toasts.show(new Notification("tother", "Other", Optional.empty()));
        assertThat(tagsInTheHistory()).containsExactlyInAnyOrder("tinbox|jebol", "tother|jebol");

        toasts.takeBack("tinbox");

        assertThat(tagsInTheHistory()).containsExactly("tother|jebol");
    }

    @Test
    @DisplayName("the same key replaces the toast rather than adding one")
    void theSameKeyReplaces() throws Exception {
        toasts.show(new Notification("tinbox", "One", Optional.empty()));
        toasts.show(new Notification("tinbox", "Two", Optional.empty()));

        assertThat(tagsInTheHistory()).containsExactly("tinbox|jebol");
    }

    @Test
    @DisplayName("a click, which Windows makes through the app's COM activator from another process, is heard with the key")
    void aClickThroughComIsHeard() throws Exception {
        toasts.show(new Notification("tinbox", "New message", Optional.empty()));

        clickThroughCom("tinbox");

        assertThat(HEARD.take()).isEqualTo("clicked tinbox");
    }

    @Test
    @DisplayName("an app the user has turned notifications off for is the user's refusal")
    void turnedOffIsTheUsersRefusal() throws Exception {
        powershell("New-Item -Path '" + SWITCHES + REFUSED + "' -Force | Out-Null; New-ItemProperty -Path '"
                + SWITCHES + REFUSED + "' -Name Enabled -Value 0 -PropertyType DWord -Force | Out-Null");
        WindowsToasts turnedOff = WindowsToasts.startedFor(REFUSED);

        assertThatThrownBy(() -> turnedOff.show(new Notification("tinbox", "Backup", Optional.empty())))
                .isInstanceOf(NotificationPort.RefusedByUser.class);
    }

    @Test
    @DisplayName("an app Windows does not know answers Unreachable, saying so")
    void anUnknownAppIsUnreachable() {
        WindowsToasts unknown = WindowsToasts.startedFor("org.jebol.probe.never-registered");

        assertThatThrownBy(() -> unknown.show(new Notification("tinbox", "Backup", Optional.empty())))
                .isInstanceOf(NotificationPort.Unreachable.class);
    }
}
