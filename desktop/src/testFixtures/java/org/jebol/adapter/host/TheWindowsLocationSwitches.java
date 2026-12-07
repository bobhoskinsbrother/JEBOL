package org.jebol.adapter.host;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public final class TheWindowsLocationSwitches {

    private static final String DEVICE = "DialogToggle";
    private static final String USER = "SystemSettings_CapabilityAccess_Location_UserGlobal_ToggleSwitch";
    private static final String DESKTOP_APPS = "SystemSettings_CapabilityAccess_Location_ClassicGlobal_ToggleSwitch";
    private static final String CONSENT = WindowsLocation.CONSENT;

    private static final String FLIPPING = """
            Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
            $automation = [System.Windows.Automation.AutomationElement]
            function Wait-For($what, $seconds, $test) {
              $deadline = (Get-Date).AddSeconds($seconds)
              while ((Get-Date) -lt $deadline) { $found = & $test; if ($found) { return $found }; Start-Sleep -Milliseconds 200 }
              throw "no $what in $seconds s"
            }
            Start-Process 'ms-settings:privacy-location'
            $window = Wait-For 'Settings window' 30 { $automation::RootElement.FindFirst([System.Windows.Automation.TreeScope]::Children,
                (New-Object System.Windows.Automation.PropertyCondition($automation::NameProperty, 'Settings'))) }
            try {
              foreach ($wanted in $switches) {
                $id, $state = $wanted.Split('=')
                $switch = Wait-For "enabled $id" 15 { $e = $window.FindFirst([System.Windows.Automation.TreeScope]::Descendants,
                    (New-Object System.Windows.Automation.PropertyCondition($automation::AutomationIdProperty, $id))); if ($e -and $e.Current.IsEnabled) { $e } }
                $toggle = $switch.GetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern)
                if ("$($toggle.Current.ToggleState)" -ne $state) { $toggle.Toggle() }
                $null = Wait-For "$id $state" 10 { "$($toggle.Current.ToggleState)" -eq $state }
                Write-Output "$id $state"
              }
            } finally {
              $window.GetCurrentPattern([System.Windows.Automation.WindowPattern]::Pattern).Close()
            }
            """;

    private TheWindowsLocationSwitches() {
    }

    public static void switchAppsLocationOn() {
        requireConsent(consentOf(DEVICE), "Allow", "the device's location switch, which only an administrator flips,");
        flip(Map.of(USER, true, DESKTOP_APPS, true));
    }

    public static void switchAppsLocationOff() {
        flip(Map.of(DESKTOP_APPS, false, USER, false));
    }

    public static void switchUserLocationOff() {
        flip(Map.of(USER, false));
    }

    public static void switchDesktopAppsOff() {
        flip(Map.of(DESKTOP_APPS, false));
    }

    private static void flip(Map<String, Boolean> wanted) {
        Map<String, Boolean> ordered = new LinkedHashMap<>();
        for (String id : turningOn(wanted) ? new String[] {USER, DESKTOP_APPS} : new String[] {DESKTOP_APPS, USER}) {
            Optional.ofNullable(wanted.get(id)).ifPresent(state -> ordered.put(id, state));
        }
        String switches = ordered.entrySet().stream()
                .map(each -> "'" + each.getKey() + "=" + (each.getValue() ? "On" : "Off") + "'")
                .collect(Collectors.joining(", ", "$switches = @(", ")\n"));
        powershell(switches + FLIPPING);
        ordered.forEach((id, on) -> requireConsent(consentOf(id), on ? "Allow" : "Deny", id));
    }

    private static Optional<String> consentOf(String id) {
        return switch (id) {
            case DEVICE -> WindowsRegistry.readMachine(CONSENT, "Value");
            case USER -> WindowsRegistry.read(CONSENT, "Value");
            default -> WindowsRegistry.read(WindowsLocation.DESKTOP_APPS_CONSENT, "Value");
        };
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
