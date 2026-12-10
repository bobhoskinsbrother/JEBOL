# Packages examples\an-app-of-ones-own for Windows with jebol-devtools, installs
# it, runs the installed and the portable app, reads back what Windows made of
# them, and writes it all to build\windows-app-report.txt, the file to paste
# back. Goal 2e.
#
# First it answers the question 2e left for this machine: does a registration
# under HKEY_CURRENT_USER\Software\Classes\AppUserModelId let an app no
# installer placed raise a toast? It asks you whether a toast appeared.
#
#   powershell -ExecutionPolicy Bypass -File scripts\app-on-my-windows.ps1
#   powershell -ExecutionPolicy Bypass -File scripts\app-on-my-windows.ps1 -Unattended
#
# It installs what it needs with winget: a JDK 25 (Temurin) and the .NET SDK,
# then the WiX toolset jpackage uses, as a .NET tool. -Unattended is the CI's:
# the tools are already installed, Windows' notification history answers the
# toast question, the installer runs quietly, and any FAIL exits with 1.

param([switch]$Unattended)

$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
New-Item -ItemType Directory -Force build | Out-Null
$report = "build\windows-app-report.txt"
Set-Content $report "" -Encoding UTF8
$script:failures = 0
function Say($text) {
    Write-Output $text
    Add-Content -Path $report -Value $text -Encoding UTF8
}
function Fail($text) { $script:failures++; Say "FAIL  $text" }
function Check($what, [scriptblock]$test) {
    try {
        $answer = & $test
        if ($answer) { Say "ok    $what  ($answer)" } else { Fail $what }
    } catch {
        Fail "$what  ($($_.Exception.Message))"
    }
}
function OutputOf([scriptblock]$command) {
    $ErrorActionPreference = "Continue"
    & $command 2>&1 | ForEach-Object { "$_" }
}
function CommitBeingChecked {
    if ($env:JEBOL_COMMIT) { return $env:JEBOL_COMMIT }
    if (Get-Command git -ErrorAction SilentlyContinue) { return (git rev-parse --short HEAD) }
    "unknown"
}
function ProcessShowingWindowFor($launcher) {
    $children = Get-CimInstance Win32_Process -Filter "ParentProcessId=$($launcher.Id)"
    $ids = @($launcher.Id) + @($children | ForEach-Object { [int]$_.ProcessId })
    Get-Process -Id $ids -ErrorAction SilentlyContinue |
        Where-Object { $_.MainWindowHandle -ne [IntPtr]::Zero } |
        Select-Object -First 1
}
function PressToastSaying($text) {
    Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
    if (-not ("JebolPointer" -as [type])) {
        Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class JebolShellWindows {
    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    static extern IntPtr FindWindowEx(IntPtr parent, IntPtr after, string className, string title);
    public static IntPtr[] WithClass(string wanted) {
        var found = new System.Collections.Generic.List<IntPtr>();
        for (IntPtr at = FindWindowEx(IntPtr.Zero, IntPtr.Zero, wanted, null); at != IntPtr.Zero;
             at = FindWindowEx(IntPtr.Zero, at, wanted, null)) {
            found.Add(at);
        }
        return found.ToArray();
    }
}
public static class JebolPointer {
    [DllImport("user32.dll")] static extern bool SetCursorPos(int x, int y);
    [DllImport("user32.dll")] static extern void mouse_event(uint flags, uint dx, uint dy, uint data, UIntPtr extra);
    public static void ClickAt(int x, int y) {
        SetCursorPos(x, y);
        mouse_event(2, 0, 0, 0, UIntPtr.Zero);
        mouse_event(4, 0, 0, 0, UIntPtr.Zero);
    }
}
"@
    }
    $automation = [Windows.Automation.AutomationElement]
    $everything = [Windows.Automation.Condition]::TrueCondition
    $walker = [Windows.Automation.TreeWalker]::ControlViewWalker
    $seen = @()
    $toastHeldBackAfterAPressSeconds = 10
    $giveUpAt = (Get-Date).AddSeconds($toastHeldBackAfterAPressSeconds)
    $said = $null
    while ((Get-Date) -lt $giveUpAt) {
        $onScreen = $false
        foreach ($handle in [JebolShellWindows]::WithClass("Windows.UI.Core.CoreWindow")) {
            $window = $automation::FromHandle($handle)
            $inside = @($window.FindAll([Windows.Automation.TreeScope]::Descendants, $everything))
            $names = @($inside | ForEach-Object { $_.Current.Name } | Where-Object { $_ })
            $seen = $names
            $saying = $inside | Where-Object {
                $_.Current.Name -and $_.Current.Name.Contains($text) -and -not $_.Current.IsOffscreen -and
                    -not [double]::IsNaN($_.Current.BoundingRectangle.Width)
            } | Select-Object -First 1
            if (-not $saying) { continue }
            $onScreen = $true
            if (-not $said) { $said = $names -join " | " }
            PressToastElement $saying $window $walker
            break
        }
        if ($said -and -not $onScreen) { return $said }
        Start-Sleep -Milliseconds 100
    }
    if ($said) { throw "the toast saying '$text' was pressed and was still on screen after $toastHeldBackAfterAPressSeconds seconds" }
    throw "no toast saying '$text' was seen within $toastHeldBackAfterAPressSeconds seconds; the shell's windows said [$($seen -join ' | ')]"
}

function PressToastElement($saying, $window, $walker) {
    for ($at = $saying; $at -and -not $at.Equals($window); $at = $walker.GetParent($at)) {
        $invoke = $null
        if ($at.TryGetCurrentPattern([Windows.Automation.InvokePattern]::Pattern, [ref]$invoke)) {
            $invoke.Invoke()
            return
        }
    }
    $box = $saying.Current.BoundingRectangle
    [JebolPointer]::ClickAt([int]($box.X + $box.Width / 2), [int]($box.Y + $box.Height / 2))
}

function MeanColourDistance($worn, $expected) {
    $total = 0
    $counted = 0
    for ($across = 0; $across -lt $expected.Width; $across++) {
        for ($down = 0; $down -lt $expected.Height; $down++) {
            $b = $expected.GetPixel($across, $down)
            if ($b.A -ne 255) { continue }
            $a = $worn.GetPixel($across, $down)
            $total += [Math]::Abs($a.R - $b.R) + [Math]::Abs($a.G - $b.G) + [Math]::Abs($a.B - $b.B)
            $counted++
        }
    }
    [int]($total / $counted)
}

function ToastShownUnder($id, $title) {
    [Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] | Out-Null
    [Windows.Data.Xml.Dom.XmlDocument, Windows.Data.Xml.Dom.XmlDocument, ContentType = WindowsRuntime] | Out-Null
    $xml = New-Object Windows.Data.Xml.Dom.XmlDocument
    $xml.LoadXml("<toast><visual><binding template='ToastGeneric'><text>$title</text><text>Registered under HKEY_CURRENT_USER</text></binding></visual></toast>")
    [Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier($id).Show([Windows.UI.Notifications.ToastNotification]::new($xml))
    Start-Sleep 3
    $shown = [Windows.UI.Notifications.ToastNotificationManager]::History.GetHistory($id).Count -gt 0
    [Windows.UI.Notifications.ToastNotificationManager]::History.Clear($id)
    $shown
}
function RegisteredLauncher {
    $app = "HKCU:\Software\Classes\AppUserModelId\$identity"
    if (-not (Test-Path $app)) { throw "there is no $app" }
    $values = Get-ItemProperty $app
    if ($values.DisplayName -ne "Notes") { throw "its DisplayName is '$($values.DisplayName)'" }
    if ($values.CustomActivator -ne $activator) { throw "its CustomActivator is '$($values.CustomActivator)'" }
    (Get-ItemProperty "HKCU:\Software\Classes\CLSID\$activator\LocalServer32").'(default)'
}
function NothingRegistered {
    -not (Test-Path "HKCU:\Software\Classes\AppUserModelId\$identity") -and -not (Test-Path "HKCU:\Software\Classes\CLSID\$activator")
}
function UninstallNotes {
    $installerApi = New-Object -ComObject WindowsInstaller.Installer
    foreach ($product in $installerApi.ProductsEx("", "", 7)) {
        if ($product.InstallProperty("ProductName") -eq "Notes") {
            $code = $product.GetType().InvokeMember("ProductCode", "GetProperty", $null, $product, $null)
            $removing = Start-Process -Wait -PassThru msiexec.exe -ArgumentList "/x $code /quiet"
            Say "removed $code, msiexec answered $($removing.ExitCode)"
        }
    }
}

$identity = "org.jebol.example.notes"
$activator = "{23D03534-D7A4-36E8-A4A0-D957122EDB8F}"
$example = "examples\an-app-of-ones-own"
Say "Windows $([Environment]::OSVersion.Version), $(Get-Date)"
Say "commit $(CommitBeingChecked)"

Say "--- a toast from an app registered under HKEY_CURRENT_USER alone"
$probe = "org.jebol.probe.toast"
$key = "HKCU:\Software\Classes\AppUserModelId\$probe"
New-Item -Path $key -Force | Out-Null
New-ItemProperty -Path $key -Name DisplayName -Value "JEBOL probe" -Force | Out-Null
[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] | Out-Null
[Windows.Data.Xml.Dom.XmlDocument, Windows.Data.Xml.Dom.XmlDocument, ContentType = WindowsRuntime] | Out-Null
$xml = New-Object Windows.Data.Xml.Dom.XmlDocument
$xml.LoadXml("<toast><visual><binding template='ToastGeneric'><text>JEBOL probe</text><text>Registered under HKEY_CURRENT_USER only</text></binding></visual></toast>")
try {
    [Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier($probe).Show([Windows.UI.Notifications.ToastNotification]::new($xml))
    if ($Unattended) {
        Start-Sleep 3
        $history = [Windows.UI.Notifications.ToastNotificationManager]::History.GetHistory($probe)
        Say "toast shown: $(if ($history.Count -gt 0) { 'y, in the notification history' } else { 'n, not in the notification history' })"
        [Windows.UI.Notifications.ToastNotificationManager]::History.Clear($probe)
    } else {
        $seen = Read-Host "Did a toast titled 'JEBOL probe' appear? (y/n)"
        Say "toast shown: $seen"
    }
} catch {
    Fail "showing the toast: $($_.Exception.Message)"
}
Remove-Item -Path $key -Recurse -Force

Say "--- the tools"
if ($Unattended) {
    $extensions = OutputOf { wix extension list -g }
    if (-not ($extensions -match 'WixToolset.Util.wixext') -or -not ($extensions -match 'WixToolset.UI.wixext')) {
        wix extension add -g WixToolset.Util.wixext/5.0.2 WixToolset.UI.wixext/5.0.2
    }
} elseif (-not (Get-Command java -ErrorAction SilentlyContinue) -or -not ((OutputOf { java -version }) -match '"2[5-9]')) {
    winget install --id EclipseAdoptium.Temurin.25.JDK -e --accept-source-agreements --accept-package-agreements
}
if (-not (Get-Command dotnet -ErrorAction SilentlyContinue)) {
    winget install --id Microsoft.DotNet.SDK.8 -e --accept-source-agreements --accept-package-agreements
}
if (-not (Get-Command wix -ErrorAction SilentlyContinue)) {
    dotnet tool install --global wix --version 5.0.2
    wix extension add -g WixToolset.Util.wixext/5.0.2 WixToolset.UI.wixext/5.0.2
}
Say (OutputOf { java -version } | Select-Object -First 1)
Say "wix $(wix --version)"

Say "--- packaging"
.\gradlew.bat :devtools:publishDevtools --console=plain -q
Push-Location $example
OutputOf { ..\..\gradlew.bat packageWindows --console=plain } | ForEach-Object { Write-Output $_; Add-Content -Path "..\..\$report" -Value $_ -Encoding UTF8 }
Pop-Location
$packages = "$example\build\jebol\windows\package"
$installer = Get-ChildItem $packages -Filter *.exe | Select-Object -First 1
Check "an installer was made" { $installer.Name }
Check "a portable app image was made" { (Test-Path "$packages\Notes\Notes.exe") }
Add-Type -AssemblyName System.Drawing
Check ".NET reads the .ico jebol-devtools wrote" {
    $icon = New-Object System.Drawing.Icon("$example\build\jebol\windows\resources\Notes.ico", 256, 256)
    "$($icon.Width)x$($icon.Height)"
}

if ($Unattended) {
    Say "--- removing an earlier install, so the one checked is the one just made"
    UninstallNotes
    Say "--- installing quietly"
    $installing = Start-Process -Wait -PassThru $installer.FullName -ArgumentList "/quiet"
    Say "the installer answered $($installing.ExitCode)"
    Check "the installer finished" { if ($installing.ExitCode -eq 0) { "exit code 0" } else { $null } }
} else {
    Say "--- installing; click through the installer if it asks"
    Start-Process -Wait $installer.FullName
}
$shortcut = Get-ChildItem "$env:APPDATA\Microsoft\Windows\Start Menu\Programs" -Recurse -Filter "Notes.lnk" | Select-Object -First 1
Check "a Start-menu shortcut was made" { $shortcut.FullName }
Check "the shortcut carries the AppUserModelID" {
    $shell = New-Object -ComObject Shell.Application
    $item = $shell.NameSpace($shortcut.DirectoryName).ParseName($shortcut.Name)
    $id = $item.ExtendedProperty("System.AppUserModel.ID")
    if ($id -eq $identity) { $id } else { $null }
}

$store = "$env:APPDATA\$identity"
Remove-Item $store -Recurse -Force -ErrorAction SilentlyContinue
$installed = Get-ChildItem "$env:LOCALAPPDATA" -Recurse -Filter "Notes.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
Check "the installed app is there" { $installed.FullName }
$running = Start-Process $installed.FullName -PassThru
Start-Sleep 20
Check "the installed app is running" { -not $running.HasExited }
Check "it keeps a store under its identity" { Test-Path $store }
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class JebolWindowCheck {
    [DllImport("user32.dll")] static extern IntPtr SendMessage(IntPtr window, uint message, IntPtr wide, IntPtr wordy);
    [DllImport("user32.dll")] static extern IntPtr GetClassLongPtr(IntPtr window, int index);
    [DllImport("shell32.dll")] static extern int SHGetPropertyStoreForWindow(IntPtr window, ref Guid iid, [MarshalAs(UnmanagedType.Interface)] out IPropertyStore store);
    [ComImport, Guid("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IPropertyStore {
        int GetCount(out uint count);
        int GetAt(uint index, out PropertyKey key);
        int GetValue(ref PropertyKey key, out PropVariant value);
        int SetValue(ref PropertyKey key, ref PropVariant value);
        int Commit();
    }
    [StructLayout(LayoutKind.Sequential, Pack = 4)] struct PropertyKey { public Guid FormatId; public uint PropertyId; }
    [StructLayout(LayoutKind.Sequential)] struct PropVariant { public ushort Kind; public ushort Spare1, Spare2, Spare3; public IntPtr Value; public IntPtr More; }
    public static string AppUserModelId(IntPtr window) {
        Guid iid = new Guid("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99");
        IPropertyStore store;
        if (SHGetPropertyStoreForWindow(window, ref iid, out store) != 0) { return null; }
        PropertyKey key = new PropertyKey { FormatId = new Guid("9F4C2855-9F79-4B39-A8D0-E1D42DE1D5F3"), PropertyId = 5 };
        PropVariant value;
        if (store.GetValue(ref key, out value) != 0 || value.Kind != 31) { return null; }
        return Marshal.PtrToStringUni(value.Value);
    }
    public static System.Drawing.Bitmap Icon(IntPtr window) {
        IntPtr icon = SendMessage(window, 0x7F, new IntPtr(1), IntPtr.Zero);
        if (icon == IntPtr.Zero) { icon = GetClassLongPtr(window, -14); }
        return icon == IntPtr.Zero ? null : System.Drawing.Icon.FromHandle(icon).ToBitmap();
    }
}
"@
$shown = ProcessShowingWindowFor $running
Check "the running app shows a window" { if ($shown) { $shown.MainWindowTitle } }
Check "the running app's window carries its AppUserModelID" {
    if (-not $shown) { throw "there is no window to read" }
    $declared = [JebolWindowCheck]::AppUserModelId($shown.MainWindowHandle)
    if ($declared -ne $identity) { throw "the window carries '$declared'" }
    $declared
}
Check "the running app's window wears the app's icon, not JEBOL's" {
    if (-not $shown) { throw "there is no window to read" }
    $worn = [JebolWindowCheck]::Icon($shown.MainWindowHandle)
    if ($worn -eq $null) { throw "the window has no icon" }
    $source = [System.Drawing.Image]::FromFile((Resolve-Path "$example\icon.png").Path)
    $expected = New-Object System.Drawing.Bitmap -ArgumentList $source, $worn.Width, $worn.Height
    $distance = MeanColourDistance $worn $expected
    if ($distance -ge 100) { throw "its colours are $distance from the app's icon.png" }
    "$($worn.Width)x$($worn.Height), colours $distance from the app's icon.png"
}
Add-Type -AssemblyName System.Windows.Forms
$screen = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
$shot = New-Object System.Drawing.Bitmap $screen.Width, $screen.Height
[System.Drawing.Graphics]::FromImage($shot).CopyFromScreen($screen.Location, [System.Drawing.Point]::Empty, $screen.Size)
$shot.Save("build\windows-app.png")
Say "a screenshot is in build\windows-app.png"
Check "the installed app registered itself, its activator starting the installed launcher" {
    $registered = RegisteredLauncher
    if ($registered -ne "`"$($installed.FullName)`"") { throw "its activator starts $registered" }
    $registered
}
Stop-Process -Id $running.Id -Force -ErrorAction SilentlyContinue
if ($Unattended) {
    Say "--- uninstalling quietly"
    UninstallNotes
    Check "the uninstaller left nothing of the app's registration" { NothingRegistered }
}

$portableLauncher = (Resolve-Path "$packages\Notes\Notes.exe").Path
$portable = Start-Process $portableLauncher -PassThru
Start-Sleep 20
Check "the portable app runs from its folder" { -not $portable.HasExited }
Check "the portable app registered itself, its activator starting the portable launcher" {
    $registered = RegisteredLauncher
    if ($registered -ne "`"$portableLauncher`"") { throw "its activator starts $registered" }
    $registered
}
Stop-Process -Id $portable.Id -Force -ErrorAction SilentlyContinue
Check "a toast under the portable app's identity is shown, by its registration alone" {
    if (ToastShownUnder $identity "Notes") { "in the notification history" } else { $null }
}
$uninstalling = Start-Process -Wait -PassThru $portableLauncher -ArgumentList "--uninstall"
Check "the portable app's --uninstall finished" { if ($uninstalling.ExitCode -eq 0) { "exit code 0" } else { $null } }
Check "--uninstall left nothing of the app's registration" { NothingRegistered }

Say "--- an app that shows toasts, packaged"
$toastApp = "examples\an-app-that-shows-a-toast"
if (Test-Path $toastApp) { Remove-Item -Recurse -Force $toastApp }
Copy-Item -Recurse $example $toastApp
Remove-Item -Recurse -Force "$toastApp\build" -ErrorAction SilentlyContinue
Set-Content "$toastApp\main.reb" (@(
    'REBOL []',
    'n: open notification://',
    'if exists? %show.txt [',
    '    body: read/string %show.txt',
    '    delete %show.txt',
    '    write n [title: "Reminder" body: body tag: "clicked"]',
    '    write %shown.txt "shown"',
    '    if not exists? %wait.txt [quit]',
    ']',
    'heard: none',
    'n/awake: func [event] [heard: event true]',
    'wait [n 60]',
    'write %heard.txt mold reduce [heard/type heard/data]',
    'quit'
) -join "`r`n") -Encoding ASCII
Push-Location $toastApp
OutputOf { ..\..\gradlew.bat packageWindows --console=plain -q } | ForEach-Object { Add-Content -Path "..\..\$report" -Value $_ -Encoding UTF8 }
Pop-Location
$toastStore = Join-Path $env:APPDATA $identity
New-Item -ItemType Directory -Force $toastStore | Out-Null
$toastLauncher = (Resolve-Path "$toastApp\build\jebol\windows\package\Notes\Notes.exe").Path
[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] | Out-Null
function ForgetToastMarkers {
    foreach ($marker in "show.txt", "shown.txt", "wait.txt", "heard.txt") {
        Remove-Item "$toastStore\$marker" -ErrorAction SilentlyContinue
    }
}
function WatchForToastMarker($marker) {
    $watcher = New-Object IO.FileSystemWatcher $toastStore, $marker
    $watcher.EnableRaisingEvents = $true
    Register-ObjectEvent $watcher Created -SourceIdentifier "jebol-$marker" | Out-Null
    $watcher
}
function AwaitToastMarker($watcher, $marker) {
    $arrived = Wait-Event -SourceIdentifier "jebol-$marker" -Timeout 90
    Unregister-Event -SourceIdentifier "jebol-$marker"
    Remove-Event -SourceIdentifier "jebol-$marker" -ErrorAction SilentlyContinue
    $watcher.Dispose()
    if (-not $arrived -and -not (Test-Path "$toastStore\$marker")) { throw "the app wrote no $marker within 90 seconds" }
    (Get-Content "$toastStore\$marker" -Raw).Trim()
}
function CheckToastPressed($body) {
    Check "the toast on screen says its title and body, and is pressed" {
        $said = PressToastSaying $body
        if ($said.Contains("Reminder") -and $said.Contains($body)) { $said } else { throw "it said $said" }
    }
}
function CheckClickHeard($heardWatcher) {
    Check "the app heard the press as an active event with the tag" {
        $said = AwaitToastMarker $heardWatcher "heard.txt"
        if ($said -eq '[active "clicked"]') { $said } else { throw "it wrote $said" }
    }
}

Say "--- a toast the packaged app shows while it runs, and a press on it that reaches the running app"
ForgetToastMarkers
$body = "Running $([guid]::NewGuid())"
Set-Content "$toastStore\wait.txt" ""
Set-Content "$toastStore\show.txt" $body -NoNewline
$shownWatcher = WatchForToastMarker "shown.txt"
$heardWatcher = WatchForToastMarker "heard.txt"
Start-Process explorer.exe -ArgumentList "`"$toastLauncher`""
Check "the running app, started from the desktop as the user starts it, showed its toast" { AwaitToastMarker $shownWatcher "shown.txt" }
CheckToastPressed $body
CheckClickHeard $heardWatcher
Check "the running app that heard the press ended" {
    $stillRunning = Get-Process -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $toastLauncher }
    if (-not $stillRunning) { "ended" } else { $stillRunning | Stop-Process -Force; throw "it was still running" }
}
[Windows.UI.Notifications.ToastNotificationManager]::History.Clear($identity)

Say "--- a toast the packaged app shows before it ends, and a press on it that starts the app again"
ForgetToastMarkers
$body = "Stopped $([guid]::NewGuid())"
Set-Content "$toastStore\show.txt" $body -NoNewline
$heardWatcher = WatchForToastMarker "heard.txt"
$showing = Start-Process -Wait -PassThru $toastLauncher
Check "the app showed its toast and ended" { if ($showing.ExitCode -eq 0) { "exit code 0" } else { $null } }
Check "the toast is in Windows' history under the app's identity, with its tag" {
    $tags = @([Windows.UI.Notifications.ToastNotificationManager]::History.GetHistory($identity) | ForEach-Object { $_.Tag })
    if ($tags -contains "tclicked") { "tagged tclicked" } else { throw "the history holds [$($tags -join ', ')]" }
}
CheckToastPressed $body
CheckClickHeard $heardWatcher
[Windows.UI.Notifications.ToastNotificationManager]::History.Clear($identity)
ForgetToastMarkers
Start-Process -Wait $toastLauncher -ArgumentList "--uninstall" | Out-Null
Remove-Item -Recurse -Force $toastApp -ErrorAction SilentlyContinue

Say "--- an alarm the packaged app sets starts it again when it fires"
$alarmApp = "examples\an-app-that-sets-an-alarm"
if (Test-Path $alarmApp) { Remove-Item -Recurse -Force $alarmApp }
Copy-Item -Recurse $example $alarmApp
Remove-Item -Recurse -Force "$alarmApp\build" -ErrorAction SilentlyContinue
Set-Content "$alarmApp\main.reb" "REBOL []`r`nalarm 'note [in 20 s] %note.reb`r`nprint `"set`"`r`nquit`r`n" -Encoding ASCII
Set-Content "$alarmApp\note.reb" "REBOL []`r`nwrite %fired.txt `"note ran`"`r`nquit`r`n" -Encoding ASCII
Push-Location $alarmApp
OutputOf { ..\..\gradlew.bat packageWindows --console=plain -q } | ForEach-Object { Add-Content -Path "..\..\$report" -Value $_ -Encoding UTF8 }
Pop-Location
$alarmStore = Join-Path $env:APPDATA $identity
New-Item -ItemType Directory -Force $alarmStore | Out-Null
Remove-Item "$alarmStore\fired.txt" -ErrorAction SilentlyContinue
$watcher = New-Object IO.FileSystemWatcher $alarmStore, "fired.txt"
$watcher.EnableRaisingEvents = $true
Register-ObjectEvent $watcher Created -SourceIdentifier jebolAlarmFired | Out-Null
$setting = Start-Process -Wait -PassThru (Resolve-Path "$alarmApp\build\jebol\windows\package\Notes\Notes.exe").Path
Check "the app set its alarm and ended" { if ($setting.ExitCode -eq 0) { "exit code 0" } else { $null } }
Check "the alarm's task is in Task Scheduler" {
    OutputOf { schtasks /Query /TN "\JEBOL\$identity\note" } | Out-Null
    if ($LASTEXITCODE -eq 0) { "\JEBOL\$identity\note" } else { $null }
}
$heard = Wait-Event -SourceIdentifier jebolAlarmFired -Timeout 150
Unregister-Event -SourceIdentifier jebolAlarmFired
$watcher.Dispose()
Check "the alarm started the app with no window, which ran the alarm's script" {
    if ($heard -and (Get-Content "$alarmStore\fired.txt" -Raw) -match "note ran") { "fired.txt written" } else { $null }
}
Check "an alarm that fires once is gone from Task Scheduler once it has fired" {
    OutputOf { schtasks /Query /TN "\JEBOL\$identity\note" } | Out-Null
    if ($LASTEXITCODE -ne 0) { "no task left" } else { $null }
}
Remove-Item "$alarmStore\fired.txt" -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force $alarmApp -ErrorAction SilentlyContinue

Say "--- a packaged service runs as a Windows service, and its uninstaller removes it"
$serviceApp = "examples\an-app-that-runs-as-a-service"
if (Test-Path $serviceApp) { Remove-Item -Recurse -Force $serviceApp }
Copy-Item -Recurse $example $serviceApp
Remove-Item -Recurse -Force "$serviceApp\build" -ErrorAction SilentlyContinue
Set-Content "$serviceApp\main.reb" ("REBOL []`r`neither exists? %service-ran.txt [`r`n    write %service-ended.txt `"the service ended`"`r`n][`r`n" +
    "    write %service-ran.txt `"the service ran`"`r`n    forever [wait 60]`r`n]`r`n") -Encoding ASCII
Push-Location $serviceApp
OutputOf { ..\..\gradlew.bat packageService --console=plain -q } | ForEach-Object { Add-Content -Path "..\..\$report" -Value $_ -Encoding UTF8 }
Pop-Location
$serviceStore = "C:\Windows\System32\config\systemprofile\AppData\Roaming\$identity"
New-Item -ItemType Directory -Force $serviceStore | Out-Null
Remove-Item "$serviceStore\service-ran.txt" -ErrorAction SilentlyContinue
$watcher = New-Object IO.FileSystemWatcher $serviceStore, "service-ran.txt"
$watcher.EnableRaisingEvents = $true
Register-ObjectEvent $watcher Created -SourceIdentifier jebolServiceRan | Out-Null
$serviceInstaller = Get-ChildItem "$serviceApp\build\jebol\windows-service\package\*.exe" | Select-Object -First 1
$installingService = Start-Process -Wait -PassThru $serviceInstaller.FullName -ArgumentList "/quiet"
Check "the service's installer finished" { if ($installingService.ExitCode -eq 0) { "exit code 0" } else { $null } }
Check "Windows runs it as a service named for its identity" {
    $service = Get-Service -Name $identity -ErrorAction Stop
    $service.WaitForStatus('Running', [TimeSpan]::FromSeconds(60))
    "$($service.Status)"
}
$ranEvent = Wait-Event -SourceIdentifier jebolServiceRan -Timeout 60
Unregister-Event -SourceIdentifier jebolServiceRan
$watcher.Dispose()
Check "the service's script ran, with no window, in the service's own store" {
    if ($ranEvent -or (Test-Path "$serviceStore\service-ran.txt")) { "service-ran.txt written" } else { $null }
}
Check "the service stops when Windows asks it to" {
    Stop-Service -Name $identity -ErrorAction Stop
    (Get-Service -Name $identity).WaitForStatus('Stopped', [TimeSpan]::FromSeconds(60))
    "Stopped"
}
Check "a service whose script ends stops by itself, and its process ends" {
    Remove-Item "$serviceStore\service-ended.txt" -ErrorAction SilentlyContinue
    $servicePath = (Get-CimInstance Win32_Service -Filter "Name='$identity'").PathName
    $serviceExe = [regex]::Match($servicePath, '^"?([^"]+?\.exe)').Groups[1].Value
    (Get-Service -Name $identity).Start()
    (Get-Service -Name $identity).WaitForStatus('Stopped', [TimeSpan]::FromSeconds(60))
    $left = @(Get-CimInstance Win32_Process | Where-Object { $_.ExecutablePath -eq $serviceExe })
    $left | ForEach-Object { Wait-Process -Id $_.ProcessId -Timeout 30 -ErrorAction SilentlyContinue }
    $stillThere = @(Get-CimInstance Win32_Process | Where-Object { $_.ExecutablePath -eq $serviceExe })
    if ((Test-Path "$serviceStore\service-ended.txt") -and $stillThere.Count -eq 0) { "Stopped, no process left" } else { $null }
}
UninstallNotes
Check "the uninstaller removed the service" {
    if (-not (Get-Service -Name $identity -ErrorAction SilentlyContinue)) { "no service left" } else { $null }
}
Remove-Item -Recurse -Force $serviceApp -ErrorAction SilentlyContinue

Say "--- the packaged app reads where Windows says it is, and is refused when location is switched off"
function SwitchPrivacy($page, $switches) {
    Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
    $automation = [System.Windows.Automation.AutomationElement]
    Start-Process "ms-settings:privacy-$page"
    $window = $null
    $deadline = (Get-Date).AddSeconds(30)
    while (-not $window -and (Get-Date) -lt $deadline) {
        Start-Sleep -Milliseconds 200
        $window = $automation::RootElement.FindFirst([System.Windows.Automation.TreeScope]::Children,
            (New-Object System.Windows.Automation.PropertyCondition($automation::NameProperty, 'Settings')))
    }
    if (-not $window) { throw "Settings did not open its $page page" }
    try {
        foreach ($wanted in $switches) {
            $id, $state = $wanted.Split('=')
            $switch = $null
            $deadline = (Get-Date).AddSeconds(15)
            while ((Get-Date) -lt $deadline) {
                $switch = $window.FindFirst([System.Windows.Automation.TreeScope]::Descendants,
                    (New-Object System.Windows.Automation.PropertyCondition($automation::AutomationIdProperty, $id)))
                if ($switch -and $switch.Current.IsEnabled) { break }
                Start-Sleep -Milliseconds 200
            }
            if (-not $switch) { throw "Settings has no $id" }
            $toggle = $switch.GetCurrentPattern([System.Windows.Automation.TogglePattern]::Pattern)
            if ("$($toggle.Current.ToggleState)" -ne $state) { $toggle.Toggle() }
        }
    } finally {
        $window.GetCurrentPattern([System.Windows.Automation.WindowPattern]::Pattern).Close()
    }
}
$userSwitch = "SystemSettings_CapabilityAccess_Location_UserGlobal_ToggleSwitch"
$desktopAppsSwitch = "SystemSettings_CapabilityAccess_Location_ClassicGlobal_ToggleSwitch"
$locationApp = "examples\an-app-that-reads-location"
if (Test-Path $locationApp) { Remove-Item -Recurse -Force $locationApp }
Copy-Item -Recurse $example $locationApp
Remove-Item -Recurse -Force "$locationApp\build" -ErrorAction SilentlyContinue
Set-Content "$locationApp\main.reb" (@(
    'REBOL []',
    'here: try [read location://]',
    'write %located.txt either error? here [rejoin ["not located " here/id " " here/arg1]] [rejoin ["located " here/precision]]',
    'quit'
) -join "`r`n") -Encoding ASCII
Push-Location $locationApp
OutputOf { ..\..\gradlew.bat packageWindows --console=plain -q } | ForEach-Object { Add-Content -Path "..\..\$report" -Value $_ -Encoding UTF8 }
Pop-Location
$locationStore = Join-Path $env:APPDATA $identity
New-Item -ItemType Directory -Force $locationStore | Out-Null
$locationLauncher = (Resolve-Path "$locationApp\build\jebol\windows\package\Notes\Notes.exe").Path
function ReadLocationThroughTheApp {
    Remove-Item "$locationStore\located.txt" -ErrorAction SilentlyContinue
    Start-Process -Wait $locationLauncher | Out-Null
    (Get-Content "$locationStore\located.txt" -Raw -ErrorAction SilentlyContinue)
}
SwitchPrivacy location @("$userSwitch=On", "$desktopAppsSwitch=On")
Check "with location on, the app reads a position" {
    $said = ReadLocationThroughTheApp
    if ($said -match '^located fine') { $said } else { throw "it wrote '$said'" }
}
SwitchPrivacy location @("$desktopAppsSwitch=Off")
Check "with the desktop apps' switch off, the app is refused, cannot-open" {
    $said = ReadLocationThroughTheApp
    if ($said -eq 'not located cannot-open location://') { $said } else { throw "it wrote '$said'" }
}
SwitchPrivacy location @("$userSwitch=Off")
Check "with location off, the app hears no-service" {
    $said = ReadLocationThroughTheApp
    if ($said -eq 'not located no-service location') { $said } else { throw "it wrote '$said'" }
}
Start-Process -Wait $locationLauncher -ArgumentList "--uninstall" | Out-Null
Remove-Item "$locationStore\located.txt" -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force $locationApp -ErrorAction SilentlyContinue

Say "--- the packaged app takes a still from Windows' camera, and is refused when the camera is switched off"
$cameraUserSwitch = "SystemSettings_CapabilityAccess_Camera_UserGlobal_ToggleSwitch"
$cameraDesktopAppsSwitch = "SystemSettings_CapabilityAccess_Camera_ClassicGlobal_ToggleSwitch"
$onvif = New-Object System.Diagnostics.Process
$onvif.StartInfo.FileName = (Resolve-Path ".\gradlew.bat").Path
$onvif.StartInfo.Arguments = "--no-daemon --console=plain -q :desktop:pairAnOnvifCamera"
$onvif.StartInfo.UseShellExecute = $false
$onvif.StartInfo.RedirectStandardInput = $true
$onvif.StartInfo.RedirectStandardOutput = $true
$null = $onvif.Start()
$pairing = $null
while ($null -ne ($line = $onvif.StandardOutput.ReadLine())) {
    Add-Content -Path $report -Value $line -Encoding UTF8
    if ($line -eq 'paired') { $pairing = $line; break }
}
Check "the tests' ONVIF camera is served and paired" {
    if ($pairing) { $pairing } else { throw "the camera did not pair; its output is in the report" }
}
$cameraApp = "examples\an-app-that-takes-a-photo"
if (Test-Path $cameraApp) { Remove-Item -Recurse -Force $cameraApp }
Copy-Item -Recurse $example $cameraApp
Remove-Item -Recurse -Force "$cameraApp\build" -ErrorAction SilentlyContinue
Set-Content "$cameraApp\main.reb" (@(
    'REBOL []',
    'shot: try [read camera://1]',
    'write %camera.txt either error? shot [rejoin ["no camera " shot/id " " shot/arg1]] [rejoin ["camera " shot/size]]',
    'quit'
) -join "`r`n") -Encoding ASCII
Push-Location $cameraApp
OutputOf { ..\..\gradlew.bat packageWindows --console=plain -q } | ForEach-Object { Add-Content -Path "..\..\$report" -Value $_ -Encoding UTF8 }
Pop-Location
$cameraStore = Join-Path $env:APPDATA $identity
New-Item -ItemType Directory -Force $cameraStore | Out-Null
$cameraLauncher = (Resolve-Path "$cameraApp\build\jebol\windows\package\Notes\Notes.exe").Path
function TakePhotoThroughTheApp {
    Remove-Item "$cameraStore\camera.txt" -ErrorAction SilentlyContinue
    Start-Process -Wait $cameraLauncher | Out-Null
    (Get-Content "$cameraStore\camera.txt" -Raw -ErrorAction SilentlyContinue)
}
try {
    SwitchPrivacy webcam @("$cameraUserSwitch=On", "$cameraDesktopAppsSwitch=On")
    Check "with the camera on, the app takes a still" {
        $said = TakePhotoThroughTheApp
        if ($said -match '^camera \d+x\d+$') { $said } else { throw "it wrote '$said'" }
    }
    SwitchPrivacy webcam @("$cameraDesktopAppsSwitch=Off")
    Check "with the desktop apps' camera switch off, the app is refused, cannot-open" {
        $said = TakePhotoThroughTheApp
        if ($said -eq 'no camera cannot-open camera://1') { $said } else { throw "it wrote '$said'" }
    }
    SwitchPrivacy webcam @("$cameraUserSwitch=Off")
    Check "with the camera off, the app hears no-service" {
        $said = TakePhotoThroughTheApp
        if ($said -eq 'no camera no-service camera') { $said } else { throw "it wrote '$said'" }
    }
} finally {
    SwitchPrivacy webcam @("$cameraUserSwitch=On", "$cameraDesktopAppsSwitch=On")
    $onvif.StandardInput.Close()
    $null = $onvif.WaitForExit(120000)
    Add-Content -Path $report -Value $onvif.StandardOutput.ReadToEnd() -Encoding UTF8
}
Start-Process -Wait $cameraLauncher -ArgumentList "--uninstall" | Out-Null
Remove-Item "$cameraStore\camera.txt" -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force $cameraApp -ErrorAction SilentlyContinue

Say "--- done; paste build\windows-app-report.txt back, and attach build\windows-app.png"
if ($Unattended -and $script:failures -gt 0) { exit 1 }
