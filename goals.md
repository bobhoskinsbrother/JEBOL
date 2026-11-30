# Goals

What is left to do on this port, in one order. A finished goal, or a finished
part of one, is deleted; what it said is in the git history.

Nothing else goes here. What has been decided is in `docs/decisions.md`, where
the port stands and where it differs on purpose is in `docs/standing.md`, and
how to work on any goal is in `docs/porting-guide.md`.

---

## The goals

Ordered by importance. The two that take JEBOL to Android and iOS come
first, with the defects that would hurt there fixed before each stage.
Agreeing with the C comes before improving on it: a place where JEBOL answers
something a real 3.22.5 does not is a defect.

### 2. Android, with the interpreter running on Android's own Java

What is left, in this order. Each stage gets its own plan commit (spec,
failing tests, code, docs) before work starts. Touch left for later:
long-press selection, pinch to zoom, more than one finger.

#### 2e. The portable Windows app registers itself

A packaged app run unzipped, without installing, writes
`HKEY_CURRENT_USER\Software\Classes\AppUserModelId\<ID>` on first start
(name, icon, COM activator), so a toast click reaches it even when it is not
running, and removes it when the app removes itself (decision 78). The plan
says what a simply deleted app leaves behind.

**The plan (agreed with the owner, 2026-11-28).**

- **Every start of a packaged app on Windows registers it**, installed and
  portable alike (owner, 2026-11-28), as Firefox does for both of its
  builds. Writing the same values
  again changes nothing, and a portable folder that has moved is re-pointed
  at its new place on its next start. A bare `java -jar` never registers.
- **What is written, all under `HKEY_CURRENT_USER\Software\Classes`:**
  - `AppUserModelId\<ID>`: `DisplayName` (the app's `title`), `IconUri`
    (the icon the launcher is given) and `CustomActivator`, the activator's
    CLSID;
  - `CLSID\{<CLSID>}\LocalServer32`: the launcher's `.exe`, quoted, which
    Windows starts when a toast is clicked and the app is not running.
    Whatever Windows adds to that command (Microsoft's toolkit registers
    `-ToastActivated`, and COM appends `-Embedding`) reaches the app as an
    argument it starts normally with. Telling a click's start from any other
    is 2f's, which probes what this Windows passes, through `ci try-windows`,
    and keeps the probe as a test.
  - The CLSID is made from the ID, as the installer's upgrade code is
    (`jebol:<ID>`, name-based), so it is the same on every start and every
    machine, and two apps never share one.
- **Through the registry's own functions, by FFM** (`RegCreateKeyExW`,
  `RegSetValueExW`, `RegDeleteTreeW` in `advapi32`), as `WindowsAppIdentity`
  reaches `shell32`; no `reg.exe`.
- **Hearing the click is 2f's** (owner, 2026-11-28): 2e registers the
  activator, so Windows has somewhere to send a click, and 2f's "a click
  reaches the app even when it is not running" gives every platform the
  receiving end.
- **The app removes itself with `--uninstall`** (owner, 2026-11-28).
  `Notes.exe --uninstall` deletes both keys and exits without opening a
  window. That is the whole of
  a portable app's uninstall, with deleting its folder. The installed app's
  uninstaller removes both keys itself: JEBOL's WiX fragment
  (`devtools/src/templates/windows/os-condition.wxf`, which already sets the
  shortcut's `System.AppUserModel.ID`) gains a `RemoveRegistryKey` for each,
  on uninstall.
- **A simply deleted app leaves both keys behind.** Windows then shows the
  app's name in its notification settings with the default icon, and a
  click on an old toast starts nothing. Nothing else breaks, and running the
  app once more, then `--uninstall`, cleans it up.
- **An ID longer than 129 characters is refused by the packager**, since
  Windows' scheduled toasts break past it.
- **`ci try-windows --app`** sends the working tree and runs
  `scripts\app-on-my-windows.ps1 -Unattended` in the test user's session, so
  the packaged app can be tried on Windows before anything is committed.

**The tests, written first and failing:**

- *Unit, on every desktop:* the keys and values for an ID, a title, a
  launcher and an icon; the CLSID is stable, a valid GUID, and differs
  between two IDs; `--uninstall` is read as the app's own switch, not
  handed to the script; the packager refuses an ID over 129 characters; the
  filled WiX fragment removes both keys on uninstall.
- *Functional, on Windows:* registering an ID made for the test writes
  exactly those values under `HKEY_CURRENT_USER`; registering again changes
  nothing; a moved launcher is re-pointed; unregistering removes both keys
  and nothing else.
- *CI's Windows app stage:* after the portable app has run, its keys are
  there and point at it; a toast the stage raises under its ID, as today's
  probe does under its own until 2f gives the app `notification://`, appears
  in Windows' notification history; `--uninstall` leaves neither key. The same for the
  installed app, and its uninstaller leaves neither.

**Done when** CI's Windows app stage reports the portable app registered and
raising a toast.

#### 2e2. foreground-service, scheduled-job and alarm, on every platform

Part of 2e: 2e is not done until 2e2 is (owner, 2026-11-28). Three things a
script asks for, each with its equivalent on every platform, and on a server
too (owner, 2026-11-28):

- **foreground-service:** the running script keeps running, timers and
  network included, while its app is off screen.
- **scheduled-job:** a script runs every so often, whether the app is running
  or not.
- **alarm:** a script runs at a set time, whether the app is running or not.

**Agreed so far (owner, 2026-11-28):**

| | foreground-service | scheduled-job | alarm |
| --- | --- | --- | --- |
| Android | a `Service` with `startForeground`, a declared type and its ongoing notification | WorkManager periodic work, 15 minutes at least | AlarmManager, exact with `SCHEDULE_EXACT_ALARM`, inexact without; set again at boot |
| iOS (goal 3) | `BGContinuedProcessingTask` for a task the user started; nothing else | `BGTaskScheduler` | a local notification; the script runs when it is tapped |
| Web | none: `no-service` | Periodic Background Sync where the browser has it, `no-service` elsewhere | none: `no-service` (owner: no push server) |
| Linux desktop | keeps running after its last window closes, with a tray icon | a systemd user timer | a systemd user timer, `OnCalendar=` |
| macOS desktop | the same, with a menu-bar item, App Nap held off | a launchd user agent, registered with `SMAppService` | a launchd agent, `StartCalendarInterval` |
| Windows desktop | the same, with a notification-area icon, sleep and EcoQoS held off | a per-user Task Scheduler task, through `ITaskService` | a Task Scheduler time trigger, `WakeToRun` |
| Server, Linux | a systemd system unit, restarted on failure | a systemd timer | a systemd timer, `OnCalendar=` |
| Server, Windows | a Windows Service | a Task Scheduler task that runs with nobody logged in | a Task Scheduler time trigger |
| Server, macOS | a launchd daemon, `KeepAlive` | launchd `StartInterval` | launchd `StartCalendarInterval` |
| In a container | nothing: the runtime keeps it alive | left to the orchestrator (a CronJob) | left to the orchestrator |

- **A server's service is made by a packaging task** in `jebol-devtools`
  (owner, 2026-11-28), from `app.reb` as the desktop packages are: a systemd
  unit, a Windows Service and a launchd plist.
- **The web has no alarm, and scheduled-job only where the browser has
  Periodic Background Sync;** elsewhere both are `no-service` (owner).
- **The notification permission and the foreground-service's own ongoing
  notification are 2e2's;** the rest of notifications stays 2f's.

**The words (draft, for the owner to agree):**

```rebol
foreground-service "Syncing your notes"     ; starts it; the text is its notification's, or the tray's
foreground-service none                     ; stops it

scheduled-job 'sync [every 15 minutes] %sync.reb
alarm 'wake [at 07:00] %morning.reb
alarm 'pills [every day at 08:30] %pills.reb
alarm 'call [in 2 hours] %call-back.reb

cancel 'sync                                ; removes a scheduled-job or an alarm by name
scheduled                                   ; [sync [every 15 minutes] %sync.reb  wake ...]
```

- **The timing block is Rebol's `scheduler` dialect**, the part of it every
  platform can keep: `every n unit` for a scheduled-job; `at time`,
  `at date`, `in n unit` and `every <day or weekday> at time` for an alarm.
  The rest of that dialect (`not`, `from`, `times`, calendar days) is refused
  with the word that is not accepted, so a script never sets a timing one
  platform drops.
- **A scheduled-job is "at least this often", an alarm "at this time".** A
  scheduled-job's interval is a floor the platform may stretch (Android's 15
  minutes, the browser's choice, iOS's); an alarm is exact where the platform
  allows it, and says so: `scheduled` shows `inexact` beside an alarm Android
  was not allowed to set exactly.
- **What runs is a script of the app's, named by file,** never a block or a
  function, because it runs while the app may not be running.
- **The name is required, and setting one again replaces it,** so a script
  that sets its jobs at every start leaves one of each, not one per start.
- **`scheduler` itself is unchanged:** it plans work inside a running script,
  and stops with it.
- **They are core words, in lib, not an extension** (owner, 2026-11-28): every
  platform has them, and only the web lacks some, which `no-service` covers. Each
  platform supplies them through a host port, as files and the clipboard are,
  so an embedded interpreter has none until its host grants them. Something
  only one platform has (Android's widgets, say) is where a platform's own
  dialect starts; this is not that.
- **On a server, `foreground-service` does nothing and answers true:** the
  service manager already keeps it running, from the packaging task.

**App activation, built here and used by 2f** (owner, 2026-11-28). A
scheduled-job or alarm that fires while the app is running runs in that app,
not in a second copy, so two copies never write the same files and the script
has the app's words, window and data. 2f's "a click reaches the app" and
opening a file with the app use the same channel.

| Platform | How a firing reaches the running app |
| --- | --- |
| Android, iOS | already in the app's process, which the system starts without a screen when the app is not running |
| Windows | COM: the running app registers its activator class (`CoRegisterClassObject`), so the call reaches it rather than starting a process |
| macOS | LaunchServices: started with `open`, the firing arrives as an Apple event; a local socket otherwise |
| Linux | D-Bus: the running app owns its identity as a bus name (`org.freedesktop.Application`); a local socket where there is no session bus |
| Server | a local socket to the running service |
| Web | the service worker runs the script and posts an event to any open page, which cannot run it in place |

- **The app running:** the named script runs in its interpreter the next time
  it waits.
- **The app not running:** the app starts with no window, runs the named
  script, and exits, unless the script opens a window.

- **The script hears why it runs as an event** (owner, 2026-11-28), as Back
  and Forward arrive: on `system/ports/event`, of type `job` or `alarm`, with
  the name in `event/data`. A script started cold finds it waiting the first
  time it waits.

**Settled at the start of the build (owner, 2026-11-28):**

- Android's foreground-service is of type `specialUse`, with the sentence
  from `app.reb`'s `uses` entry as its stated purpose.
- `app.reb` declares them in `uses`, as it does notifications:
  `uses: [foreground-service "…" alarm "…"]`. A scheduled-job needs no
  permission and no entry.
- On Linux the foreground-service registers a StatusNotifierItem; where no
  tray shows it (GNOME without the AppIndicator extension) the app still keeps
  running after its last window closes.
- The Android foreground-service test forces Doze (`dumpsys deviceidle
  force-idle`) for that test alone and releases it after, on the emulators and
  on both CI phones.
- The order: the core words and host port; Linux, desktop and server; Android;
  Windows, through `ci try-windows`; the web; macOS last, through a script the
  owner runs until goal 21.

- On Linux, desktop and server, app activation is a Unix-domain socket at
  `$XDG_RUNTIME_DIR/<identity>.socket`, owned by the running app; D-Bus waits
  for 2f's clicks (owner, 2026-11-28).
- A scheduled-job or alarm needs a packaged app's or service's identity: a
  bare `jebol script.reb` is refused with `no-service`, and its
  foreground-service only keeps the process running (owner, 2026-11-28).

**Each platform's stage begins with its tests,** written and failing, before
its code.

**Done when** each of the three works on every platform in the table, proved
by an end-to-end test on each, Android's foreground-service under forced Doze.

**What is left** (2026-11-29; the core, Linux desktop and server, Android,
Windows desktop and service, macOS's code, and the web's, a job with no page
open running in the service worker, are in):

- *macOS:* `scripts/app-on-my-mac.sh`, which checks the packaged app's alarm
  and that `packageService`'s .pkg installs a launchd daemon, run on a Mac by
  the owner (written, not yet run).
- *iOS:* with goal 3.

#### 2f, 2g, 2h. Notifications, location and the camera, on every platform

On the web, Android, and the desktop on Linux, macOS and Windows; iOS with
goal 3 (decision 78). Rebol has none of the three, so the REBOL is JEBOL's
own and goes into `spec/` first.

**Shared by all three:**
- `notification://`, `location://`, `camera://`: each a `HostPorts` port
  behind a `HostService` grant of its own, given to a packaged app only if
  its `app.reb` declares it under `uses`.
- Device callbacks are queued for the interpreter, as screen events are
  (decision 27). Event types come from R3's catalogue: `open`, `read`,
  `active`, `close`, `error`.
- The same refusals everywhere: `access no-service` when not granted, absent,
  or the script is not in a packaged app; `access cannot-open` with "the user
  refused" when the user says no. Permission is asked at first use, by each
  platform's own prompt.
- Desktop machinery written once: a D-Bus client (Linux), an Objective-C
  bridge with blocks over FFM (macOS; 2f's first step proves blocks work),
  and a WinRT/COM bridge over FFM (Windows). No native binary.
- Every platform is faked at its boundary for the functional suite and
  driven for real in the end-to-end suite, as each table says. Clicks and
  prompts on the desktop are `java.awt.Robot` at the system's fixed banner
  place (SikuliX if that proves unreliable), and on Android UI Automator.

**2f. Notifications.**

```rebol
write notification:// [title: "Backup" body: "Finished at 14:02"]

n: open notification://
write n [title: "New message" body: "From Sam" tag: "inbox"]
n/awake: func [event] [
    switch event/type [
        active [print "the user clicked it"]
        close  [print "the user dismissed it"]
    ]
    false
]
wait [n 60]
close n
```

`write` shows one at once; the same `tag` replaces it; `close` takes back what
the port showed. One kind only for now: a title and a body, on one channel
(owner, 2026-11-18).

**A click reaches the app even when it is not running, on every platform**
(owner, 2026-11-28). The click starts the app, and the script hears it as an
`active` event on the `notification://` port it opens as it starts, with the
`tag` the notification was shown with, so it can tell which one was clicked.
The click travels by 2e2's app activation, which reaches a running app or
starts a stopped one. How each platform starts it, for the plan to confirm:

- *The web:* a service worker's `notificationclick` opens the page with
  `clients.openWindow`, or brings forward one already open.
- *Android:* the notification's `PendingIntent` starts the activity, which
  hands the click to the script.
- *Linux:* `ActionInvoked` goes only to a program still on the bus, so a
  stopped app is started through its desktop entry, as a D-Bus activatable
  application (`org.freedesktop.Application.ActivateAction`).
- *macOS:* launching the `.app` delivers the response to the delegate set at
  launch.
- *Windows:* the activator 2e registers: Windows starts the `.exe` named in
  its `LocalServer32`, which registers its COM class at once and receives
  `INotificationActivationCallback::Activate`. What this Windows adds to that
  command is probed first, through `ci try-windows`, and kept as a test.

| Platform | Shown by | Asks the user | Click and dismiss | Faked, in the functional suite | Driven for real, in the end-to-end suite |
| --- | --- | --- | --- | --- | --- |
| The web | the page, `new Notification` | the page, `Notification.requestPermission`. Firefox wants a click or a key first, so the page shows a bar of its own the user clicks. | `onclick`, `onclose` | a preload script replacing `Notification` with a recorder, for click and dismiss; `permissions.setPermission` over BiDi in Firefox and `Browser.grantPermissions` over CDP in Chrome | WebDriver clicks the page's own bar; the browser hands the notification to the system, and it is clicked as that system's row says |
| Android | `NotificationManager`, with a channel made on first use | `POST_NOTIFICATIONS`, API 33 and up, through the activity | a `PendingIntent` to the activity, and a `deleteIntent` | none needed | UI Automator opens the shade and clicks or swipes it; `pm grant` and `pm revoke` for the permission, which `jebol-phone`'s allow-list accepts for `org.jebol.*` alone |
| Linux | `org.freedesktop.Notifications.Notify` on the session bus, with the `desktop-entry` hint | nothing: the desktop shows what it is sent | `ActionInvoked` for the `default` action, and `NotificationClosed` with reason 2 | a fake `Notifications` service on a private `dbus-daemon`, written with JEBOL's own D-Bus code, for click, dismiss and reasons | `java.awt.Robot` clicks GNOME's banner where GNOME puts it, top centre; the CI machine's session stays X11, which the ci role pins |
| macOS | `UNUserNotificationCenter`, from the packaged `.app` | `requestAuthorizationWithOptions:completionHandler:` | a delegate's `didReceiveNotificationResponse:`, and a category with `customDismissAction` for a dismissal | none needed | `Robot` presses Allow or Don't Allow and the banner, top right, or its close button; two fixed bundle IDs, one always allowed and one always refused, so the state holds between runs. Needs Accessibility and Screen Recording given once by hand in goal 21's mac role, which fails the run at once without them |
| Windows | `ToastNotificationManager.CreateToastNotifier`, with the app's AppUserModelID | none, as far as is known; the plan checks | the toast's `Activated` and `Dismissed` events | none needed | `Robot` clicks the toast, bottom right, or its close button; a refusal is the test user's `…\Notifications\Settings\<AUMID>\Enabled=0`; the windows role keeps Focus Assist off |

Steps: the plan; the Mac probe (ask permission with a block over FFM, show
one notification; if blocks fail, back to the owner); `spec/notification.allium`;
failing tests then adapters, one platform at a time; the example app shows a
notification, end to end on every platform; the guide, `docs/index.html`.

**2g. Location.**

The REBOL proposed:

```rebol
here: read location://
here/latitude here/longitude here/accuracy

p: open location://
p/awake: func [event] [
    if event/type = 'read [print [p/data/latitude p/data/longitude]]
    false
]
```

A position is an `object!`: `latitude`, `longitude`, `accuracy`, `altitude`
(or `none`) and `time`. `read` waits for one fix; an open port reports each
move. `location://coarse` and `location://fine`, bare meaning coarse (owner,
2026-11-18); fine asked for and only coarse allowed gives the coarse position,
saying so.

| Platform | Asked by | Asks the user | The test's fake |
| --- | --- | --- | --- |
| The web | the page: `getCurrentPosition` and `watchPosition` | the browser's prompt, which needs no click first | `emulation.setGeolocationOverride` and `permissions.setPermission` over BiDi in Firefox (139 and up); Chrome's CDP `Emulation.setGeolocationOverride`, or BiDi if Chrome has it by then |
| Android | `LocationManager.getCurrentLocation` (API 30 and up) and `requestLocationUpdates`, through AOSP's own providers, never Google Play services | `ACCESS_FINE_LOCATION` or `ACCESS_COARSE_LOCATION` | `adb emu geo fix` on the emulator |
| Linux | GeoClue2 on the system bus: `GetClient`, then `DesktopId` (the packaged app's), `RequestedAccuracyLevel`, `Start`, and the `LocationUpdated` signal | GeoClue's agent (GNOME Shell's), or `geoclue.conf` | a fake `org.freedesktop.GeoClue2` on a private bus, with `DBUS_SYSTEM_BUS_ADDRESS` pointed at it |
| macOS | `CLLocationManager` with a delegate, from the packaged `.app` with `NSLocationUsageDescription` | `requestWhenInUseAuthorization` | CI's Mac: `Robot` answers the prompt; the position from `CLLocationManager`'s own simulation, which the plan checks |
| Windows | `Windows.Devices.Geolocation.Geolocator`, `GetGeopositionAsync` | an unpackaged app shares the one "desktop apps" switch, and 24H2 prompts on first use; `RequestAccessAsync` is for packaged apps and throws outside an app container | CI's Windows machine: `Robot` answers the prompt; the plan finds how the position is faked |

**The plan settles:** what a desktop with no location source answers
(`timeout` or `no-service`), and which thread's run loop `CLLocationManager`
uses on macOS. Steps as 2f's, with `spec/location.allium`.

**2h. The camera.**

The REBOL proposed:

```rebol
shot: read camera://

cam: open camera://
cam/awake: func [event] [
    if event/type = 'read [preview/image: copy cam  show preview]
    false
]
query camera://
```

`read` is one `image!`; an open port reports each frame and `copy` takes the
newest, never queuing them. `query camera://` lists cameras; `camera://2`
picks one.

| Platform | Captured by | Its frames | Asks the user | The test's fake |
| --- | --- | --- | --- | --- |
| The web | the page: `getUserMedia` | the page draws the newest into an `OffscreenCanvas` and hands the worker its pixels when asked | the browser's prompt | Chrome's `--use-fake-device-for-media-stream` and `--use-fake-ui-for-media-stream`; Firefox's `media.navigator.streams.fake` and `media.navigator.permission.disabled` |
| Android | Camera2, with no `androidx.camera` dependency | an `ImageReader` in `YUV_420_888`, turned into RGB | `CAMERA` | the emulator's virtual scene (back) and emulated (front) cameras |
| Linux | V4L2 through FFM: `VIDIOC_QUERYCAP`, `S_FMT`, `REQBUFS`, `mmap`, `QBUF`, `DQBUF`, `STREAMON` | `YUYV` turned into RGB; `MJPEG` through ImageIO, with the standard Huffman tables a camera leaves out put back | nothing: the device file's permissions | a `v4l2loopback` device the test writes frames of a known picture into. `scripts/setup-machine.sh` installs `v4l2loopback-dkms`, which needs `sudo` once. |
| macOS | `AVCaptureSession` and `AVCaptureVideoDataOutput`, with a sample-buffer delegate, from the packaged `.app` with `NSCameraUsageDescription` | `CVPixelBuffer` in BGRA | `AVCaptureDevice requestAccessForMediaType:completionHandler:` | CI's Mac, which has no camera: `Robot` answers the prompt, and the plan finds a virtual camera |
| Windows | Media Foundation: `MFEnumDeviceSources`, `IMFSourceReader` and a synchronous `ReadSample` | RGB32, through the reader's own video processing | the one "desktop apps" camera switch | CI's Windows machine, which has no camera: a virtual camera, such as OBS's, which the windows role installs |

**The plan settles:** how a script asks for a size and a rate; what the fake
pictures are, so tests check pixels; how a frame reaches the page's worker
copied once. Steps as 2f's, with `spec/camera.allium`, the Linux loopback
fixture first.

**Done when**, for each of 2f, 2g and 2h: its rules are in `spec/`; every
platform has an adapter with a unit, a functional and an end-to-end test
driving the packaged example app; the refusals are tested on each; and
the guide, `docs/index.html`, says what a script may reach where. Sources:
`docs/platform-services-research.md`.

#### 2i. A Material 3 look for the GUI, the default on every platform

The GUI's look is the 2010 R3 GUI's own stylesheet in the borrowed
`modules/r3-gui.reb`: a gold backdrop, gradient buttons, bevels and ivory
fields. The GUI's code stays; its look becomes Material 3, Android's own,
by default. The owner, 2026-11-30: the colours are derived from the app's
`colour:` in `app.reb`, with Material's baseline when there is none; light
only for now; Material is the default and the 2010 look stays one switch
away.

1. **The colour scheme from a seed, in Java.** Google's
   `material-color-utilities` is Java under Apache 2.0: bring in the part that
   turns one colour into a light scheme, the HCT colour space (`Hct`,
   `Cam16`, `ViewingConditions`, `HctSolver`) and the tonal palettes, about
   1,500 lines, with Google's headers kept and the licence in `NOTICE`. The
   scheme is Material 3's light one, each role a fixed tone of one of five
   palettes made from the seed (primary tone 40, on-primary 100,
   primary-container 90, and so on). It sits in the core, pure arithmetic,
   so the web and Android carry it. As the porting rules say: Google's own
   source is compiled here as the reference first, a checked-in generator
   records its answers for a set of seeds, and a unit test holds JEBOL's to
   them exactly.
2. **A native that gives REBOL the scheme.** `material-scheme seed` returns an
   object with each role a `tuple!`; with no seed, the baseline `#6750A4`.
3. **The app's colour reaches the script**, as `system/options/app-colour`:
   from the launcher's settings in a packaged desktop app (`-Djebol.colour`),
   from `app.reb` for `jebol my-app/`, from `app.json` on the web, from the
   carried app on Android. A script with no app has none, and gets the
   baseline.
4. **The theme**, `modules/jebol-material.reb`, which `LOAD-GUI` loads after
   `r3-gui.reb` unless the 2010 look is asked for (the switch's form is
   settled against how `LOAD-GUI` is written). It restyles the GUI's styles,
   their facets and `draw` blocks, with Material's roles, shapes, type and
   state layers, and no gradients or bevels: backdrop, panel and group as
   surface and surface-container; button and toggle filled and fully rounded,
   40 high; check and radio; field, area and text-area outlined with 4-pixel
   corners; text, title and label in Material's type scale set in Noto Sans,
   the font JEBOL carries; slider, progress and scroller; text-list, the
   drop-down arrow, head-bar and info. Hover, pressed and focus are state
   layers (8%, 10%, a focus ring) rather than gradients.

   **Spacing is part of the look, not only colour.** The theme sets each
   style's layout facets (`margin`, `padding`, `spacing`, `init-size`,
   `min-size`), so `layout-panel` places faces by Material's rules:
   everything on a 4-point grid, gaps mostly 8 or 16; buttons 40 high with 24
   at each side and 8 between them; text fields 56 high with 16 inside; list
   rows 56 high (72 with two lines) with 16 at each side; panels 16 inside and
   16 or 24 from the window's edge; each type style's size and line height
   (body 14/20, label 14/20, title 22/28) setting how tall a row of text is;
   and on a touch screen every control at least 48 by 48 to tap, though drawn
   smaller. Material's units are density-independent: they are given in the
   units the GUI's sizes already use, which goal 2d scales on a phone.
5. **Tests**: unit tests for the colours; a functional test per style
   asserting its paint list (fills, corner radii and the colours of each
   state) and its size and padding, in both looks; a functional test that
   lays out a panel of mixed faces and asserts the gaps between them, so a
   change of spacing fails a test; the Java2D and browser pixel comparison as
   before; each example looked at on Linux, the web and Android.
6. **The docs**: the guide says the default look, the seed and the switch;
   `ORDER.txt` notes the borrowed GUI is unchanged and restyled; a decision
   records Material as the default.

**Done when** every style in the list paints and is laid out in Material on
the desktop, the web and Android, its colours derived from the app's
`colour:` and its sizes and spacing Material's, with its functional test in
both looks; a laid-out panel's gaps are held by a test; the 2010 look still
answers its switch; and the guide says how to choose.

### 3. iOS, with the interpreter compiled ahead of time by GraalVM

Not a web view: one would pause JEBOL whenever the app is in the background,
keep it out of widgets, the Watch and app extensions, and make every call to
iOS an asynchronous message with its data copied. Compiled to native code,
JEBOL runs under the same rules as any iOS app and calls iOS directly.

1. **A native image on the desktop first.** Build JEBOL with GraalVM Native
   Image on macOS and run the gate's examples. This proves ahead-of-time
   compiling works: the borrowed REBOL library files must be bundled as
   resources, and nothing may depend on code being loaded at run time.
2. **A minimal iOS app.** Gluon's tools for GraalVM on iOS: an app that
   prints `1 + 2` on a simulator, then on a phone. Signing and Xcode are part
   of this step.
3. **The app.** One view draws the domain's surface calls with iOS's own
   drawing; touches, the keyboard, and pausing and resuming are handled as
   on Android, using goal 2d's work in the 2010 GUI. iOS has no system
   back gesture, so the app recognises a swipe from the left edge as back
   and from the right edge as forward, the way a browser on the phone
   does (`spec/nav.allium`).
4. **iOS's adapters.** Files in the app's own sandbox and real sockets. CALL is
   refused: Apple does not allow an app to start another program.
5. **A way to call iOS itself.** JEBOL reaches iOS's own features -- the
   camera, location, notifications, background work -- through GraalVM's
   direct calls into native code, one extension per feature.
   Whether the same compiled JEBOL fits inside a widget or an extension,
   within the memory iOS allows them, is measured here.
6. **A gate on the simulator**, as on Android: the examples driven in the app,
   a gate of its own.
7. **The packager makes an iOS app from the same `app.reb`** (goal 2e). 2e's
   packager is Gradle, as Android's own build is, and iOS is built by Xcode.
   The owner, 2026-11-21: how the one packager reaches Xcode -- a Gradle
   task driving `xcodebuild`, Gluon's tools, or something else -- is asked
   when this goal is planned, not before.

**Where it lives** (2026-11-29). As Android does: an `ios/` build of its own
that takes the core through `includeBuild("..")`, and that the root build
includes only on a Mac with Xcode and GraalVM, as it includes `android/` only
where it finds an SDK (decision 73). It holds iOS's adapters, the Objective-C
bridge, the native image's configuration (the resources, `ServiceLoader`
entries and reflection it must be told of), and iOS's suites, outside
`allTests`. `devtools/` gets only `PackageIos` and a template for the Xcode
project, and carries what `ios/` builds, as it carries Android's runtime.
Extensions are compiled into the app rather than loaded, so the packager
chooses them from `app.reb`'s `requires`.

**Memory** (step 1 and step 5). iOS does not page an app's dirty memory out:
it compresses it, and kills an app over its limit outright (jetsam), with no
exception. The limit depends on the device, and is far lower for widgets and
app extensions. So:

- The Java heap's maximum is set from `os_proc_available_memory()`, below
  the limit, so that running out of memory reaches the script as
  `no-memory` and `withMemoryCeiling` still holds, rather than iOS killing
  the app first.
- A memory warning from iOS starts a collection and drops caches: a
  collector does not hand memory back by itself, and memory the heap has
  grown into still counts.
- Rebol's library is built into the image heap at compile time if it can be.
  Its read-only pages are clean: they do not count against the limit, and it
  takes most of the boot time away (reading the library is most of
  `Interpreter.create()`).
- To find out: how much address space native image reserves for its heap on
  iOS, and whether `extended-virtual-addressing` or
  `increased-memory-limit` is needed; and how long a serial collection
  pauses the screen, as G1 is not available there.

**Objective-C's objects and Java's** (step 3 and step 5). JEBOL's values stay
under native image's garbage collector; iOS's objects are under ARC, which the
Objective-C compiler inserts and which does not reach Java. Neither side holds
the other's objects, only a token for them:

- **A bridge in Objective-C, compiled with ARC**, is the only code that calls
  iOS. Java sees plain C functions (`@CFunction`) and pointers. An object
  handed to Java leaves ARC with `CFBridgingRetain`, and goes back with
  `CFBridgingRelease` in the bridge's `jebol_release`.
- **Each bridge function runs inside `@autoreleasepool`**, so what iOS
  autoreleases during a call is freed when it returns, on the interpreter's
  own thread as well, which has no pool of its own.
- **Java holds an iOS object as a pointer in a wrapper** whose `Cleaner`
  calls `jebol_release` once: when JEBOL closes it, or when the collector
  finds the wrapper unreachable. The clean-up captures the pointer, never the
  wrapper.
- **iOS calls Java back through an `ObjectHandle`**, an integer, never a
  reference: a block holding it makes no ARC cycle, and the collector sees
  nothing from iOS. The callback is a `@CEntryPoint` that enters the isolate,
  looks the handle up, and puts the result in the interpreter's postbox, so
  JEBOL hears it as an event when it next waits. A handle is destroyed when
  its port closes, or after a callback that comes once.
- **Painting passes no iOS objects.** The surface calls go to the bridge as a
  buffer of plain data, read on UIKit's main thread and drawn with Core
  Graphics; a decoded picture is the one iOS object in it, by its pointer.
- To find out: whether `Cleaner` runs under native image's collector as it
  does on HotSpot; what entering the isolate from the main thread costs, as
  every callback does it; and whether the bridge is one static library in
  the Xcode project or one each extension brings.

### 4. A real MIDI device through `javax.sound.midi`

The `midi` scheme is registered and its actor is `MidiSchemeActor`, behind
the `MidiDevices` host port; every interpreter starts with `NoMidiDevices`,
which lists nothing. What is left is an adapter behind `MidiDevices` over
`javax.sound.midi`, wired by the command line as the clipboard is. Input
arrives on another thread and reaches the port's `awake` through the
interpreter's postbox, as a `read` event; the C sends one for each message
that arrives. Opening a port that is already open raises `already-open`
rather than connecting twice (decision 71), and the adapter must keep that.

### 5. The type-major refactor: what is left

Each datatype's behaviour belongs in its own class, not in a switch elsewhere.
What still switches on the datatype, by `scripts/complexity.py`:

- **`Actions.of`** -- a switch over nine datatypes wrapping each value in a
  separate `*Actions` class (`BitsetActions`, `MapActions`, `BinaryActions`,
  `StringActions`, `BlockActions`, `ObjectActions`, `GobActions`,
  `ImageActions`, `VectorActions`). The behaviour moves onto the value classes
  and the switch goes.
- **The rest of the path seam.** `Evaluator.writeThroughTheLastSegment`
  (cc 46) and `Evaluator.selectWith` (cc 41) still chain through time, bitset,
  error, string, gob, struct, image, vector and block, and `BlockPath`,
  `GobPath`, `ImagePath`, `EventPath`, `StructPath` and `VectorPath` are statics
  taking the value as argument one. Each value should answer through
  `PathTarget`, as objects, maps, dates, pairs and tuples already do.
- **`Molder.renderOne`** (cc 47) -- per-datatype writing, which should become
  each value molding itself.

**Tooling to fix on the way:** `PortingBacklogTest` reads R3's function list
from source files and JEBOL's from what is a function at run time, so
`init-schemes` -- which sets its own name to `'done` once run, in both
interpreters -- reads as missing.

### 6. Debugging and tracing

**Before anything in JEBOL: a debugger on the reference.** Goal 1f's stack
drift (decision 66) was found from about forty black-box probes on
`./r3-head` and a reading of `Push_Func`. A watch on `DSP` across `Do_Next`'s
operator case would have shown it in one run. Have `scripts/build-r3.sh`
build a second `./r3-head-debug` with symbols and no optimisation, and check
in a gdb command file under `scripts/` that runs a one-line script and prints
`DSP`, `DSF` and the top cells at each `Do_Next`, `Push_Func` and `Do_Blk`
exit. A probe is never thrown away, so each question it answers is checked in
as a transcript beside the test that uses it.

**Then make `trace` agree with R3.** For `x: 1 + 2` R3 prints the operator
(`+ : op! [value1 value2]`), its call (`--> +`) and its result
(`<-- + == 3`); JEBOL prints none of the three and numbers the lines
differently. `trace/back`, `trace/function` and `stack` with its refinements are
unchecked.

**Then stepping and breakpoints**, which R3 does not have. Three things to
decide first: what drives it (the Debug Adapter Protocol, text here since
the jar takes no dependencies); what a paused script does to the deadline and
grants it runs under; and whether a script may debug itself. The question
moved here from `spec/eval.allium`: evaluation state lives on the heap, so a
running evaluation could be paused, resumed, or moved to another thread --
say which of those JEBOL promises, and at what step a script can be stopped.

**Next, with tracing to see what a boot builds: copy a booted interpreter
rather than boot one per test.** The gate builds about 16,300 interpreters,
and nearly all of each boot is evaluating the borrowed library to define the
same functions and objects every time. Caching the parsed library
(decision 39) and reading each file once only touch the parsing, which is
not where the time goes. Boot one interpreter per test process and hand each
test a deep copy of it. Measure the copy first and stop if it is not clearly
under about 15ms; if it is, every piece of interpreter state -- contexts,
functions, objects, and ports holding host resources -- must copy, proven by
isolation tests of the whole interpreter like `LibrarySourceIsolationTest`.
Compare the gate's time before and after against `test-history/`.

### 7. Dev tools

Two homes: the flag and the example go in JEBOL; the server and its tools are a
second Gradle build in this repo: one executable jar taking JEBOL's jar as its
one dependency, with a gate of its own rather than `allTests`.

1. **`--manual` prints the guide, `docs/index.html`, to standard output as text.** The file is
   copied into the jar's resources at build time. The same pass gives `--help`
   and `-V` their missing output: both are parsed today and neither is read.
2. **One worked dialect with a test**, stating that DELECT matches by type in
   any order where PARSE matches by position, and written so a rule that does
   not match raises rather than answering false and being dropped. This is the
   example an AI author copies.
3. **The dev-tools project.** An executable jar of its own, hand-rolled
   JSON-RPC over stdio, one long-lived interpreter session, so an editor or an
   AI tool starts it once and keeps talking to it.
4. **`run`.** Evaluate a script under a scope the call declares - granted
   services, file root, limits, nothing granted by default - and report every
   service the script asked for, so the caller learns everything it wanted
   rather than where it first failed.
5. **Every dialect's schema, generated from a booted interpreter.**
   `system/dialects` holds draw, effect and text, and each is written out with
   a checked-in file of descriptions beside it. Written for the AI to read: the
   types say what fits, the descriptions say what it does. The generator is a
   test in this project in `SurfaceReportTest`'s shape.
6. **`match`.** Where a block stopped against a dialect's grammar, built on the
   schema.
7. **`word`.** What a word takes and whether it is reliable here, meaning it
   answers as the C does; the declaration parity and the runtime parity's three
   deliberate differences are where reliable comes from.
8. **Hot reload.** The dev server serves and watches a script's files, the
   checksum is the change detector, and a changed file is re-parsed into the
   live session. The same reload serves the session, the browser page and the
   desktop app, since all three run one interpreter; nothing survives a reload
   at first.


### 8. What the command line does differently from r3

1. **`--trace` does not trace the boot.** Do with goal 6, the debugger.
2. **The version and build differ.** `Rebol/core 3.22.5` here against
   `Rebol/Bulk 3.22.5 (...)` and its copyright lines, and `system/build` is none
   in every field. The banner's title line is decided -- it says "(JEBOL
   port)" -- and the rest of what JEBOL claims is still a decision.
3. **A `quit/return 42` typed at the console leaves with nought.** R3 leaves
   with 42, because its console carries what QUIT held out to the process. The
   console loop here returns without it.
4. **`input` in a script run by the command line refuses.** `Repl.portsFor`
   grants CONSOLE and hands no `ConsolePort` over, so a script's read of a
   line meets `ConsolePort.none()`'s "this script was given no console to
   read", where a real r3 reads the terminal. One adapter over the command
   line's own input stream is the fix.

### 9. A drag still lags, and the interpreter has a next tier

The picture reaches the page 10 to 22ms after each pointer move, and a fast
drag settles at about 35 frames a second, which still reads as laggy. The
measurements are decision 36's. Three costs, in the order they bite: the
wait polls every ten milliseconds and that sets the floor; each paint walks
the whole surface and writes its JSON afresh -- 98KB for the two examples --
where only what has changed is ever looked at; and the page clears and
replays the whole canvas for each. The three actions for that, unchanged:
patch the paint list rather than rebuilding it, paint at most once a frame,
and drop a pointer move a later one has superseded.

If the drag still reads slow after the paint work, the interpreter's next
tier, from the profile:

1. **`BlockStorage.at(int)`**, 6 to 8 per cent of some workloads: every value
   read from a block pays bounds arithmetic and an indirection.
2. **The wasm worker's cold start**, about 460ms, which is the JVM's first
   create by another route. Not the parse: decision 39's pre-parsed library
   image left it unchanged, because building the values costs what scanning
   them did. What is left is constructing and evaluating the library on every
   boot, which only a boot image in the strong sense would skip.
3. **Rebol's own pre-make**, 2.98s on the jar against 0.16s on `./r3-head`
   (`scripts/compare-pre-make.py`, 2026-11-14). Three quadratic paths took it
   from 267s to there in goal 1m; no single cause is left. The largest share,
   about 12 per cent of samples, is whole-string copies through
   `AnyStringValue.text()` from PARSE and FIND over long strings, which a
   view onto the code points would avoid.

### 10. WebP as an image format

A real 3.22.5 has no WebP codec, so this goal improves on the C rather than
agreeing with it, and it comes after the agreement work for that reason. Every
browser reads and writes WebP, phones take pictures in it, and a script that
loads a picture from the web meets it often.

What it needs:

1. **The codec.** `codec-image.reb` is borrowed and stays as it is, so the
   `webp` codec -- suffix `.webp`, identified by `RIFF`, four bytes of length
   and `WEBP` -- is registered by a file of JEBOL's own, loaded after the
   borrowed one, decoding and encoding through `lib/image/load/as` and
   `lib/image/save/as` with `'WEBP` like the six beside it.
2. **The page.** Nothing beyond the page's `BrowserImages` (decision 49): `createImageBitmap`
   reads it and `OffscreenCanvas.convertToBlob` writes it.
3. **The desktop.** Java's own image library has no WebP, and the shipped jar
   takes no dependency, so the desktop needs a port: VP8L, the lossless form,
   and VP8, the lossy one, decoding first. It is byte-exact work and the rules
   in `CLAUDE.md` for a codec apply in full -- libwebp compiled into a probe
   before the port, the boundaries read from its C, and libwebp's own test
   images as the corpus. Whether the desktop also encodes, and in which form,
   is to be settled before the spec: the browser's encoder is lossy, and a
   lossless encoder alone is a much smaller port.
4. **Android and iOS**, when they land, use the system's decoder. Android's
   `BitmapFactory` reads it and `Bitmap.compress` writes it; iOS reads it from
   14 and has no encoder.

A host that cannot do one side refuses it the way a page refuses dds: a
catchable error naming the format and the host. The spec first, as everywhere:
the codec and each host's answer go in `spec/web.allium` and its desktop
counterpart before any test.

### 11. A url script's own files come from its url, and it cannot leave its root

A script given by url runs today in the directory the command was given in, so
`do %my-alt-vid.rb` inside `https://raw.github.com/myresources/main.rb` reads
a local `./my-alt-vid.rb` or nothing, and never the file beside the script.
That is the current contract and not an accident: `AScriptMayComeFromAUrl` in
`spec/repl.allium` says relative paths count from the command's directory, and
`do*`'s change-dir guard (`sys-base.reb:117`) fires only for a file.

What it should do instead: a relative path inside the script resolves against
the script's own url. `%my-alt-vid.rb` is
`https://raw.github.com/myresources/my-alt-vid.rb`, and every way a script
reaches another file takes it - `do`, `load`, `read`, `import` and a `needs:`
header naming a file.

**The root is fixed and may not be left.** The directory the first script was
fetched from is the root, and every fetch resolves under it: a relative path
may descend into the root, and one that climbs above it (`%../x.rb`) is
refused with a catchable error naming the url, the way a link leaving a host's
`--root` is refused (`ALinkLeavingTheRootIsRefused`, `spec/embed.allium`). A
script fetched under the root resolves its own relative paths against its own
url, still under the same root, so nothing a run fetches widens what it can
reach. An explicit url - `read https://other/x.r3` - is the script choosing,
as DO of a url is, and is left alone.

The spec changes first: `AScriptMayComeFromAUrl` gains the new answer, with
the root rule beside it.
`AScriptGivenByUrlAtTheCommandLineEndToEndTest` grows two cases through the
local TLS server it already builds: a relative include fetched from the
served tree, and a `%../` refused with nothing requested. `ORDER.txt`'s note
on `sys-start.reb` says a url has no directory to run in, and stops being true
the day this lands.

### 12. PDF as an optional extension

**The borrowed `codec-pdf.reb` stays as it is.** It reads a file into its
objects and writes them back, which is all a real 3.22.5 does, and `load` and
`save` answer the same with or without this goal's jars. What the codec cannot
do is say what a document contains: its text, or what a page looks like.

**An extension jar as SQLite's is (decision 63, `docs/writing-an-extension.md` section 11)**, `jebol-pdf`, built here
over Apache PDFBox, which no script sees by name. JEBOL's own jar never names
PDFBox.

**Without the jar the commands are still there and answer none,** unlike
SQLite's (decision 63). `pdf` in `system/modules` is already the codec's module,
so these commands join that module and the codec stays reachable through it
either way.

R3 has no such extension, so no C decides these answers and this goal does:

| Command                       | What it does                                        |
|-------------------------------|-----------------------------------------------------|
| `version`                     | the implementation's version                        |
| `open` `/password`            | a handle on a document, from a file or a binary     |
| `close`                       | releases the handle                                 |
| `page-count`                  | how many pages                                      |
| `read-text` `/pages`          | the document's text, or that of a range of pages    |
| `render-page` `/dpi`          | one page as an `image!`                             |
| `merge`                       | several documents as one binary                     |
| `extract-pages`               | a range of pages as one binary                      |

Settle this table in `spec/` before building: it is a proposal until then.

**What the tests compare against.** Rebol's own six fixtures, under
`src/tests/units/files/`, each checked by length and digest before it is trusted.
Text is compared with what each file is known to say, read independently of
PDFBox. A rendered page is compared by size and by chosen pixels, not byte for
byte, because PDFBox's output depends on the JVM's rasteriser and fonts. The
boundaries include an empty document, a damaged and a truncated file, a wrong and
a missing password, a page number either side of the range, and a closed handle.

**Done when** every command in the settled table has a standalone test, the
codec's answers are shown not to change, and an end-to-end test runs the command
line with and without the jars on the classpath and gets each answer.

### 13. Postgres as an extension jar

A real 3.22.5 has no Postgres, so like PDF this goal improves on the C rather
than agreeing with it. `jebol-postgres.jar` is built on the pattern `jebol-sqlite.jar` set,
with only a `jvm` setup, over pgjdbc. Decision 63 says why it has no `web` setup
and how its sockets are checked.

1. **Settle the commands in `spec/` first,** shaped like SQLite's (`open`,
   `exec`, `eval`, `prepare`, `step /rows /with`, `columns`, `finalize`,
   `close`, `info`), with a `postgres://` scheme like SQLite's, so that a script
   reads the same against either.
2. **A Postgres for the tests:** installed from apt by
   `scripts/setup-machine.sh` and started by the tests themselves, as Chrome
   is.

**Done when** every command in the settled table has a standalone test, a site
build that names it is refused, and an end-to-end test runs the command line
with and without the jar against a real Postgres.

### 14. The `miniaudio` module, as a port

`import 'miniaudio` answering as Oldes/Rebol-MiniAudio 0.11.23.0 does: its
devices, playback, fades and effect nodes, ported rather than bound to a native
library. Last on purpose. Sound cannot be compared byte for byte the way a codec
can, so working out what its tests compare against is the first step.

### 15. Find where JEBOL's answers differ from R3's by mutating real code

The sweeps so far are a grid per feature, answered by `./r3-head`:
`make-to-sweep.py` (every MAKE and TO), `near-and-where-sweep.py` (every
native refusing every argument), and `sweep.py` (each suite assertion as a
probe). They are boundary analysis feature by feature, and they work. But
they cannot find a difference that only appears when two features combine.
Goal 1f is the proof: `print + 1` raises `cannot-use` in R3 and
`missing-arg` in JEBOL, and no grid over `print` or over `+` would ever
write it. A one-token mutation of `print 1 + 1` does.

So this is differential testing: real Rebol code, mutated a token at a time,
run through both interpreters, with every disagreement made into a test.
The case that matters most is the one where R3 answers a value and JEBOL
raises, or the reverse. That is a difference in logic, not in reporting.

**The seeds are real code, not invented code:**

- the `--assert` expressions of Rebol's own suite (10,144 of them;
  `sweep.py` already turns each into a probe), read from
  `rebol3-source/src/tests/units/`;
- the `code` entries of `corpus/*.corpus`;
- the top-level expressions of the library JEBOL borrows,
  `rebol3-source/src/mezz/`, run only where they define nothing and have no
  side effects (the filter comes first, see below).

**The mutations work on values, not text.** Rebol code is a block, so a
seed is loaded, one value is changed, and the block is molded back. One
mutation per mutant, so that a difference has one cause. The operators:

- delete a value; duplicate a value (`1 + 1` becomes `1 + + 1`); swap two
  neighbours;
- replace a value with one of a fixed set chosen to sit on boundaries:
  `none`, `true`, `false`, `0`, `-1`, `1`, `""`, `[]`, `#{}`, `0.0`,
  `1x1`, `'a`, `#"a"`, `%f`, and the word of an operator;
- wrap a value in a paren, or in a block; unwrap a paren or block of one
  value;
- turn a word into its set-word, get-word or lit-word, and back;
- insert an operator word before or after a value.

**Each case's outcome is put on a ladder,** and a difference is ranked by
the highest rung where the two disagree:

1. **value against error.** One answers, the other raises. Always a defect
   unless the allowlist names it.
2. **different values.** Compared by `mold/all`, after the normalisation
   below.
3. **different error id.**
4. **same id, different arg1, arg2 or arg3.** The datatype is compared as
   well as the spelling, so `add:` is not `add`.
5. **same id and arguments, different `near`.**

**The allowlist is what keeps the output readable.** It is a checked-in
file under `src/testFixtures/resources/org/jebol/`. Each line pairs a
pattern (an error id, a native's name, or the shape of the source) with
the entry in `docs/standing.md` ("Where JEBOL differs from a real 3.22.5
on purpose") or the decision number it is the consequence of. The four
fixes JEBOL makes to Rebol on purpose (decision 71) are the first entries. A
difference the allowlist names is counted, not reported. A line the
allowlist has that no case matches anymore is reported too, so the list
cannot go stale silently.

**Shrink every difference before reporting it.** Delete values from the
mutant, from the outside in and from both ends, as long as the two
interpreters still disagree on the same rung. Stop when one more deletion
would make them agree. What is reported is that smallest source, its seed
and the mutation applied to it, and both answers. CLAUDE.md asks for this
of a codec ("shrink the input until the smallest failing case is one
line"), and it is what makes a difference fixable rather than just
counted.

**A probe is never thrown away.** Every shrunken difference becomes a row in
a checked-in transcript, the same shape as `make-and-to-as-r3-answers.tsv`:
source, R3's answer, rung. Once it is fixed, the row moves into a
`*FromTheSourceTest`, standing on its own as CLAUDE.md requires, and the
transcript row stays as the regression. The generator script is checked in
under `scripts/` beside the other sweeps and follows their conventions:
find the repository and the JDK from where the script stands, run
`./r3-head` (never a release binary), and write the TSV that the test
reads.

**What has to be settled before the first run:**

- **Answers that change from run to run.** `now`, `random`, `checksum` of
  anything holding a time, `stats`, molded handles, ports and events, and
  anything that prints an address are either normalised (a date becomes
  `<date>`) or excluded by name. A list of excluded natives is checked in,
  and each entry gives its reason.
- **Side effects.** Each batch runs in a fresh, empty working directory
  under `build/`, with a timeout per case. Mutants that would reach `quit`,
  `halt`, `q`, `wait`, `call`, `browse`, `write`, `delete`, `rename`,
  `make-dir`, `secure`, or a network scheme are dropped before they run, by
  checking the mutant's words against that list. Network scheme means
  `read` or `open` of a url other than a `file:` one. Never test against an
  external site (see the memory on this).
- **R3 crashing.** A few cases segfault a real Rebol (`make event! [[x]
  [x]]` is one; `make-to-sweep.py` says so). The existing sweeps run one
  process per case, which is too slow for tens of thousands of mutants.
  Run cases in batches, each case under `try`, with one line of output per
  case. When a process dies, rerun what is left of the batch from the case
  after the last line written, and record the crash itself as a finding
  for `docs/rebol-findings.md`.
- **JEBOL's boot.** At about 54ms an interpreter, give each batch one
  interpreter, as `SweepRunner` does. A case runs inside its own
  `do`-of-a-copy, so a mutant that redefines a word cannot leak into the
  next. Redefining a word from the library (`print: ...`, `+: ...`) is a
  mutation in its own right, but it is excluded at first, because it
  poisons the rest of the batch on both sides.

**Then measure what the cases reach in the C.** Build a second
`./r3-head` with gcov (`--coverage` on the compile; add it as an option of
`scripts/build-r3.sh` rather than a copy of the script), run the seeds and
the mutants through it, and list the branches of
`rebol3-source/src/core/` that nothing reached. Those branches are the
boundaries that per-feature boundary analysis wants, read from the C
instead of guessed. CLAUDE.md says the same for compressors: the
boundaries that matter are where the implementation changes what it does.
Keep any mutant that reaches a branch nothing before it reached as a seed
for the next round. That is coverage-guided fuzzing, the simplest version
of it, and the uncovered list becomes the stopping rule: a round that adds
no new branch and no new difference ends the search for that seed set.

**The order:**

1. The value-against-error rung only. Suite seeds, one mutation each, the
   allowlist, the side-effect filter, batching. That is the cheapest
   stage, and it catches the worst class of difference.
2. Shrinking, and the transcript plus its test.
3. The other four rungs, rung by rung, triaged as they come in. Each new
   kind of difference is either fixed under the zero-bug rule or, if it is
   deliberate, given an allowlist line that names its decision.
4. The corpus and the library as seeds.
5. gcov on `r3-head`, the list of unreached branches, and coverage-guided
   seeding.

**Done when** a full round over every seed set has no unexplained
difference on any rung, every difference found is either fixed with its
test or named in the allowlist with its reason, the transcript is checked
in and read by a test in `allTests`, and the list of unreached C branches
is in `docs/standing.md` beside the other measures.

### 16. The effect dialect, ported from REBOL 2

No Rebol 3 paints an effect. 3.22 builds no DRAW at all, the 2010 builds
compiled DRAW's `effect` out, and the `FX_*` routines `host-effect.c` calls
are not in the tree. The behaviour lived in REBOL 2's View: `box effect
[gradient 0x1 ...]`, which `clock.r`, `diagram.r`, `effect-lab.r` and the
other R2 programs in `corpus/sources/` use. So this is a port from R2, and
it serves both doors in: DRAW's `effect pair pair block`, which runs a chain
over what is already painted in that rectangle, and a gob whose content is an
effect block. Until it lands, DRAW's `effect` refuses, as decision 72 says.

1. **Find the reference before writing anything.** R2 is a closed binary,
   and running a downloaded one is ruled out. Look for the AGG effect sources
   in the later Saphirion and Atronix forks of R3, and check their licence
   against JEBOL's before reading a line. Without them the authority is R2's
   View documentation, and the claim the tests can make is "as R2's docs
   describe", not "as the C computes". Say which, in a decision.
2. **The 31 commands** of `dial-effect.reb`, which `host-effect.c`
   dispatches with its defaults: per-pixel colour (invert, grayscale, luma,
   tint, contrast, colorize, colorify, hsv, key, alphamul), two images
   combined (add, mix, multiply, difference), geometry (flip, crop, extend,
   rotate, reflect, tile, tile-view), the 3x3 kernels (blur, sharpen,
   emboss, convolve), the gradients (gradient, gradcol, gradmul),
   resampling (fit, aspect, with nearest, bilinear, bicubic and gaussian),
   and shadow.
3. **Written once, in the domain.** An effect works on pixels already
   painted, which a paint instruction cannot carry. Each renderer gains two
   primitives, read back a rectangle and put pixels back, and the domain
   runs the chain on the pixel array, so the desktop and the browser still
   decide nothing.

**Done when** all 31 are rules with tests against the reference chosen in
step 1, DRAW's `effect` and an effect gob both paint, and the renderer
comparison covers an effect.

### 17. The system's own settings, on every platform

The owner, 2026-11-17: what a user sets for the whole system is to be
thought about for every platform at once, not for Android alone. Each
applies to at least two of the three.

- *Text size.* Android's font scale, the desktop's scaling, and a
  browser's zoom and minimum font size.
- *Dark mode.* Android's night mode, the desktop's dark theme, and
  `prefers-color-scheme` in a browser.
- *Right-to-left languages.* Android's layout direction, the desktop
  locale's, and a page's `dir`.

The 2010 GUI ignores all three today. This goal decides once what a
script is told and what the GUI does with each:
- how a script reads them, for which Rebol's suite and the C are searched
  first;
- whether the GUI follows them by itself;
- how a change while running reaches a script, as a resize does.

It belongs with the owner's later thought of one layout across every
platform, as Flutter does layout. 2d's layouts that scale to the screen
are the first piece of that.

**Done when** each setting is read on the desktop, on Android and in the
page, a script can ask for it, and the GUI's examples follow text size and
dark mode on all three.
### 19. Android 13 and 14: lowering the floor from API 35 to API 33

The owner, 2026-11-25: a third phone joins CI, an older one whose last
Android is 13, beside the two on Android 17. Decision 73 set API 35
(Android 15) as the floor, knowing it left most phones out, because
Android 15 is the first with `SequencedCollection`:
the core calls `getFirst`, `getLast` and `reversed` about four hundred
times. This goal takes the floor to API 33 (Android 13) and amends
decision 73.

1. *What D8 already does.* Android's compiler backports some newer
   library methods to older API levels. Check, with the AGP the build
   uses, which of `getFirst`, `getLast`, `removeFirst`, `removeLast`,
   `addFirst`, `addLast` and `reversed` it backports on `List`, `Deque`
   and the other sequenced types, by building with `minSdk = 33` and
   reading what D8 reports, not by reading release notes.
2. *What is left.* Every call D8 does not backport, and every other
   API 34 or 35 call in the core, the Android adapters, the app and the
   SQLite extension, listed from `lint`'s `NewApi` check at `minSdk = 33`.
   Each is replaced by one the core already has, or by a small helper of
   the core's own; the core stays at Java 21 for the desktop and TeaVM.
3. *What Android 13 and 14 do differently.* Notifications need
   `POST_NOTIFICATIONS` from 33 (2f already plans for it); predictive
   back, edge-to-edge and the foreground service types 2e2 names change
   at 34 and 35. Each difference gets a test, which the Android 13 phone
   runs on 13 and the others on 17.
4. *CI.* The Android 13 phone joins the CI machine through the phones
   role and `jebol-phone`, with the same rules as the others (testing
   settings only, never wiped), so every run covers Android 13 and 17.
   The device suites shard across the three phones by each test's
   measured time rather than by count: the phones differ in speed, the
   older one most, and a shard sized by count leaves the fastest waiting
   on the slowest. The CI machine has two USB-A ports, so the third phone
   needs a powered hub or another port, which the owner decides.

**Done when** the app, its test APKs and the SQLite extension build at
`minSdk = 33` with no `NewApi` warning, the full `androidTests` passes in
CI on the Android 13 phone beside the two on Android 17, and decision 73
says Android 13.

### 20. What is left of CI

CI runs on a machine of the owner's (decision 81; the machines and their
roles are in the jebol-ci repository): every push runs everything, the full
Android suite on the phones and the Windows job included, untouched code
comes from Gradle's build cache, a push of documents alone runs nothing,
and only a green run reaches GitHub. A red run starts its own Sonnet fixer
in tmux, with the project's memory and rules, a fix that does not fix
alerts the owner, and every agent in JEBOL is told while CI is red (proved
on CI's self-test job, 2026-11-25). What is left of that; the Mac's part is
goal 21:

1. *Platform threads stand in for ART's races.* A functional run with
   platform threads where virtual threads are used, beside the tight-heap
   run that already exists, so a race shows in minutes rather than on a
   phone. It joins every check-in.
2. *The rules follow.* A check-in means the commit passed the smaller set
   and was pushed through `ci push`; nobody waits on CI; a red run is the
   first thing fixed, by its fixer, and a flake is still a fail.
   CLAUDE.md's section on running the suite and the memory on earning a
   check-in change to say so.
3. *The first real fixer is checked.* When JEBOL's CI next goes red, its
   fixer's commit is read against the rules it was given: the failing test
   first, R3's answer where JEBOL and R3 differ, no `Co-Authored-By`
   trailer, no home hardware named. What it gets wrong goes into its first
   prompt.
4. *Nothing runs against an app identical to one that passed* (owner,
   2026-11-27). Each device suite takes the packages it installs, the app
   and its test package, as its inputs, so a run whose packages are byte
   for byte those of a passed run takes that suite from the cache, the
   unit, functional and end-to-end suites alike; iOS's app does the same
   when goal 3 has one. The packages build byte-identical from the same
   sources, which a devtools test holds. Run 22 is the case: one Brotli
   test's time limit changed, and the whole device stage ran again. The
   Android progress line stops counting past its total.
4a. *Emulators beside the phones* (owner, 2026-11-26). `DeviceShards`
   deals batches of top-level classes from one queue to every device it is
   given (`docs/android-port.md`). The CI machine boots two emulators of its
   own under KVM for the Android stage. The Windows machine's three are left
   out from 2026-11-27 (owner: little benefit seen): they were the slowest
   devices in the pool, its processors were full with them, and their
   traffic crossed Wi-Fi. Its role still installs them, and they return
   only if runs prove the device stage the bottleneck and the Windows
   machine's emulators shorten it. Retries stay off, because a flake is a
   fail, and the end-to-end suite still runs every test on each phone,
   because a phone is what it proves.
4b. *Unit suites, then devices, then each system's own suites* (owner,
   2026-11-27). A run goes in three steps. First the unit suites, on Linux
   alone, a minute that fails a broken commit before anything long starts.
   Then the functional and end-to-end suites on every kind of device, side
   by side: the phones and emulators for Android, the Mac's simulators for
   iOS. Last the functional and end-to-end suites of the native desktop
   apps on Linux, Windows and macOS, each on its own machine, with the
   desktop's own unit suite, because it meets the system.
4c. *The suites are named for where they run* (owner, 2026-11-27). Today
   every project has its own `unitTests`, `functionalTests` and
   `endToEndTests`, beside `heapExhaustionTests`, `desktopWindowTests`,
   `windowTests`, `functionalTestsOnAPhonesHeap`, `androidUnitTests`,
   `androidPackagingTests` and the rest, and the Windows job picks three of
   them by hand and runs no end-to-end suite. The names anyone runs become
   these, suite then platform then system, and nothing else is documented
   or called:

   | Target | Where | What |
   | --- | --- | --- |
   | `unitTests` | Linux | every unit suite that touches no system: the core's, the web's, devtools', the extensions' and the optional compressors' |
   | `functionalTestsAndroid` | phones and emulators | the core's functional tests from their jar, Android's own, SQLite's on ART, and Android's adapter tests, today's `androidUnitTests` |
   | `endToEndTestsAndroid` | phones | the installed app driven by UI Automator, and today's `androidPackagingTests` |
   | `functionalTestsIOS`, `endToEndTestsIOS` | the Mac's simulators | the same shape, built with goal 3 |
   | `functionalTestsDesktop<System>` | Linux, Mac, Windows | the core's functional tests, the desktop's functional and unit suites, the extensions' and compressors' functional suites, the heap-exhaustion run |
   | `functionalTestsWeb<System>` | Linux, Mac, Windows | the web's functional suite |
   | `endToEndTestsDesktop<System>` | Linux, Mac, Windows | the command line, the window tests, devtools' and the extensions' end-to-end suites, and that system's app: the `.deb`, `app-on-my-mac.sh`, `app-on-my-windows.ps1` |
   | `endToEndTestsWeb<System>` | Linux, Mac, Windows | the page in Chrome and Firefox, on every system; no Safari (owner) |
   | `functionalTests<System>`, `endToEndTests<System>` | Linux, Mac, Windows | the web and desktop targets of that suite together |
   | `networkTests` | Linux | as now |

   A written test runs in every target that needs it: the core's
   functional tests run in the three desktop targets and on Android. A
   desktop or web target refuses the wrong system with a message naming
   the one it runs on, rather than skipping its tests. Each target
   archives under its own name. `allTests` is what the machine can run:
   `unitTests` and its system's two targets. The per-project tasks stay as
   the parts the targets are built from. `functionalTestsOnAPhonesHeap` is
   dropped: the phones run the functional suite themselves. CI runs the
   targets in `plan.md`'s three steps, and CLAUDE.md's section on running
   the suite names only these. First a test per target that it holds
   exactly the classes it should and refuses the wrong system; then the
   build; then CLAUDE.md and CI.

   *Where a test runs is said one way, on the test* (owner, 2026-11-27):
   `@RunsOn(value = {...}, because = "...")`, with `TestTarget`'s
   constants naming the targets above one for one -- `DESKTOP_LINUX`,
   `DESKTOP_MAC`, `DESKTOP_WINDOWS`, `WEB_LINUX`, `WEB_MAC`, `WEB_WINDOWS`,
   `ANDROID`, `IOS`. A test with none runs in every target its source set
   feeds; `because` is required. On a class, a nested class or a method,
   the innermost wins. A test for another target is left out of the run
   before it starts, by a `PostDiscoveryFilter` on the JVM and on ART, so a
   run's results hold only what that target runs and a skip is a real one.
   Each run names its target (`jebol.target`, which the build sets, and the
   test APK's own); a run naming none, or another system's, is refused.
   It replaces every other way: `@EnabledOnOs`, `@DisabledOnOs`, the
   `assumeTrue` on X11, `@EnabledIf("rebolsOwnSourceIsHere")` (the
   repository checks run on `DESKTOP_LINUX` alone), `NotOnADevice` and both
   `not-on-a-device` lists (Rebol's suite entries become a Java table keyed
   by the same constants). A unit test fails on any of those returning.
   What a device must have is `requires`, a typed `Needs` the platform
   answers; a test expecting each system's own answer uses `expected(...)`.
   Both are built; CLAUDE.md, "Where a test runs".
5. *Later: an architecture review in CI* (owner, 2026-11-24) -- further
   stages that review a change's design and can reject a build that every
   test passed. The rules already exist, in CLAUDE.md and
   `docs/decisions.md`; they move into a skill the stage runs over the
   change, and a rejection is a failure like any other. Not part of this
   goal's done.
6. *CI provisions every environment* (owner, 2026-11-27; next, straight
   after run 24 is green and every combination of tests it should have run
   is checked). Machines change the way code does: jebol-ci and
   jebol-ci-config are pushed to repositories on the CI machine, and a push
   queues an `apply` job there that runs jebol-ci's tests, applies the play
   to the CI machine, the Windows machine and the Mac at the pushed commits,
   and on success mirrors both to GitHub. Coordination lives on CI; the
   owner accepts the permissions that needs, kept narrow:
   - an `apply` user alone holds the Vault password (0400) and the SSH keys
     to the Windows machine and the Mac; `laminar`, `ben` and the red-run
     fixer cannot read them;
   - Laminar reaches it through one sudo rule that runs the apply script as
     `apply`, with no arguments the caller chooses, so a job or the fixer
     can queue an apply but run nothing else as `apply`;
   - only pushed commits are applied, after jebol-ci's tests pass; the job
     is queued in Laminar, so it never overlaps a test run, and runs in a
     systemd scope of its own, so restarting Laminar does not end it;
   - each apply is an archived run naming the commits and machines;
   - the development machine stays the owner's to apply, and coding-one
     keeps the guarded manual apply (`bin/refuse-unrecorded-changes`) for
     bootstrapping and break-glass.
   Its plan says how the job survives a play that breaks Laminar or SSH,
   and how a first apply bootstraps the `apply` user from coding-one.

**Done when** the platform-threads run is part of every check-in,
CLAUDE.md describes the new way, the first real fixer's commit has been
checked, a run whose device packages are unchanged takes its device suites
from the cache, a run that changes the core has its device suites done in
under half an hour across the phones and the CI machine's emulators, a run
goes unit suites, devices, then desktops, and every machine runs the
targets of 4c and nothing else.

### 21. A Mac in CI: the desktop suites, the app and iOS's simulators

The owner, 2026-11-27: an Apple Silicon Mac of the owner's joins CI, due the
week of 2026-11-30, and everything that builds or runs on macOS is this goal;
its specifics are in jebol-ci-config.

How a run is spread across the machines once it is here, devices first
(goal 20, 4b):
- the CI machine: the phones and its own emulators for Android, then
  Linux's suites;
- the Mac: iOS's simulators, beside the Android stage, once goal 3 has a
  gate; then macOS's suites and the app;
- the Windows machine: Windows's suites and its app stage. It lends no
  emulators (goal 20, 4a).

The Mac lends no Android emulators: its device time goes to iOS.

1. *The machine, set up by jebol-ci's roles.* A `mac` role as `windows` is:
   reached by Laminar over SSH, a test user that signs in at boot so the
   window tests have a session, Screen Recording and Accessibility granted
   to the runner once by hand, a JDK, and Xcode's command-line tools (Xcode
   itself with goal 3). It is ready again after a power cycle with nobody at
   it. Its own disk is small, so a 1 TB USB-C drive holds what grows:
   Gradle's caches, Xcode's derived data and simulator runtimes, and the
   run's working folder. The role formats it as APFS, mounts it at a fixed
   path, points those folders at it, and a run that finds it missing fails
   at once saying so, rather than filling the internal disk.
2. *The desktop suites, every push.* `allTests` runs on it as a stage of
   every run, beside the CI machine's. macOS is expected to meet what Linux
   never shows: temporary folders behind the `/var` and `/tmp` links to
   `/private`, a disk that ignores case though JEBOL's file port says it
   minds it, names stored decomposed, Cmd where Linux has Ctrl, and Retina's
   twice-sized pixels in every picture test (`docs/on-a-mac.md` says where
   each is expected and what R3 does).
3. *The app, every push.* The example app's `packageMac` and the checks
   `scripts/app-on-my-mac.sh` makes, unattended: the bundle built for arm64,
   its signature verified, its `Info.plist` and `.icns` (`iconutil`) read
   back, and the app started far enough to make its store. jpackage builds
   for the processor it runs on, so this is the only proof of the Apple
   Silicon `.app`.
4. *macOS's services.* The macOS probes of 2f to 2h -- notifications,
   location and the camera, from the packaged `.app` -- run here. The steps
   that need a person to click stay the owner's.
5. *iOS's simulators.* Goal 3's simulator gate runs on this Mac at the start
   of a run, beside the Android stage, and its app is skipped like Android's
   when it is identical to one that passed (goal 20, 4).

**Done when** the Mac's desktop job and app stage are green in every run,
the Apple Silicon `.app` is built and checked unattended, and the external
drive holds the Mac's caches with the internal disk's use flat from run to
run.
