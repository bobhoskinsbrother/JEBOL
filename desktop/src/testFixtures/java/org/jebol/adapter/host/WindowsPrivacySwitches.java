package org.jebol.adapter.host;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public final class WindowsPrivacySwitches {

    public static final WindowsPrivacySwitches LOCATION = new WindowsPrivacySwitches("location", "Location",
            WindowsLocation.CONSENT, WindowsLocation.DESKTOP_APPS_CONSENT);
    public static final WindowsPrivacySwitches CAMERA = new WindowsPrivacySwitches("webcam", "Camera",
            MediaFoundationCamera.CONSENT, MediaFoundationCamera.DESKTOP_APPS_CONSENT);

    private static final String FLIPPING = """
            Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
            $automation = [System.Windows.Automation.AutomationElement]
            function Wait-For($what, $seconds, $test) {
              $deadline = (Get-Date).AddSeconds($seconds)
              while ((Get-Date) -lt $deadline) { $found = & $test; if ($found) { return $found }; Start-Sleep -Milliseconds 200 }
              throw "no $what in $seconds s"
            }
            function Find-Switches($window) {
              $window.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition) |
                ForEach-Object { $_.Current.AutomationId } | Where-Object { $_ -like '*ToggleSwitch*' }
            }
            Start-Process "ms-settings:privacy-$page"
            $window = Wait-For 'Settings window' 30 { $automation::RootElement.FindFirst([System.Windows.Automation.TreeScope]::Children,
                (New-Object System.Windows.Automation.PropertyCondition($automation::NameProperty, 'Settings'))) }
            try {
              foreach ($wanted in $switches) {
                $id, $state = $wanted.Split('=')
                try {
                  $switch = Wait-For "enabled $id" 15 { $e = $window.FindFirst([System.Windows.Automation.TreeScope]::Descendants,
                      (New-Object System.Windows.Automation.PropertyCondition($automation::AutomationIdProperty, $id))); if ($e -and $e.Current.IsEnabled) { $e } }
                } catch {
                  throw "$_; the page's switches are: $((Find-Switches $window) -join ', ')"
                }
                $toggle = $switch.GetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern)
                if ("$($toggle.Current.ToggleState)" -ne $state) { $toggle.Toggle() }
                $null = Wait-For "$id $state" 10 { "$($toggle.Current.ToggleState)" -eq $state }
                Write-Output "$id $state"
              }
            } finally {
              $window.GetCurrentPattern([System.Windows.Automation.WindowPattern]::Pattern).Close()
            }
            """;

    private final String page;
    private final String user;
    private final String desktopApps;
    private final String consent;
    private final String desktopAppsConsent;

    private WindowsPrivacySwitches(String page, String capability, String consent, String desktopAppsConsent) {
        this.page = page;
        this.user = "SystemSettings_CapabilityAccess_" + capability + "_UserGlobal_ToggleSwitch";
        this.desktopApps = "SystemSettings_CapabilityAccess_" + capability + "_ClassicGlobal_ToggleSwitch";
        this.consent = consent;
        this.desktopAppsConsent = desktopAppsConsent;
    }

    public void switchAppsOn() {
        requireConsent(WindowsRegistry.readMachine(consent, "Value"), "Allow",
                "the device's " + page + " switch, which only an administrator flips,");
        flip(Map.of(user, true, desktopApps, true));
    }

    public void switchAppsOff() {
        flip(Map.of(desktopApps, false, user, false));
    }

    public void switchUserOff() {
        flip(Map.of(user, false));
    }

    public void switchDesktopAppsOff() {
        flip(Map.of(desktopApps, false));
    }

    private void flip(Map<String, Boolean> wanted) {
        Map<String, Boolean> ordered = new LinkedHashMap<>();
        List<String> order = turningOn(wanted) ? List.of(user, desktopApps) : List.of(desktopApps, user);
        for (String id : order) {
            Optional.ofNullable(wanted.get(id)).ifPresent(state -> ordered.put(id, state));
        }
        String switches = ordered.entrySet().stream()
                .map(each -> "'" + each.getKey() + "=" + (each.getValue() ? "On" : "Off") + "'")
                .collect(Collectors.joining(", ", "$switches = @(", ")\n"));
        powershellAloneInSettings("$page = '" + page + "'\n" + switches + FLIPPING);
        ordered.forEach((id, on) -> requireConsent(consentOf(id), on ? "Allow" : "Deny", id));
    }

    private Optional<String> consentOf(String id) {
        return WindowsRegistry.read(id.equals(user) ? consent : desktopAppsConsent, "Value");
    }

    private static boolean turningOn(Map<String, Boolean> wanted) {
        return wanted.values().stream().allMatch(Boolean::booleanValue);
    }

    private static void requireConsent(Optional<String> found, String expected, String what) {
        if (!found.orElse("").equals(expected)) {
            throw new IllegalStateException(what + " reads " + found.orElse("nothing") + " in the registry, not "
                    + expected);
        }
    }

    private static synchronized void powershellAloneInSettings(String command) {
        Path settingsLock = Path.of(System.getenv("TEMP"), "jebol-windows-settings.lock");
        try (FileChannel settingsHeld = FileChannel.open(settingsLock, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE)) {
            settingsHeld.lock();
            powershell(command);
        } catch (IOException unlocked) {
            throw new IllegalStateException(unlocked);
        }
    }

    private static void powershell(String command) {
        String encoded = Base64.getEncoder().encodeToString(command.getBytes(StandardCharsets.UTF_16LE));
        try {
            Process running = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand",
                    encoded).redirectErrorStream(true).start();
            String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (running.waitFor() != 0) {
                throw new IllegalStateException("the Settings switches did not flip: " + said);
            }
        } catch (IOException unstarted) {
            throw new IllegalStateException(unstarted);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
