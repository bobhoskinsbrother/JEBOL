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

What is left is the touch the stages put off: long-press selection, pinch
to zoom, and more than one finger. Desktops have some of these gestures too,
on trackpads, so the work is done once in the core and every platform feeds
it (decision 88). Each stage gets its own plan commit (spec, failing tests, code, docs)
before work starts, and is run on Android, on Chrome on the phone emulator
and on the Mac before `ci push`.

**What is true today.**
- **Android.** `JebolView.onTouchEvent` sends one finger: down, move and up,
  in dp, with the `touch` flag. A second finger is ignored until the first
  lifts (`spec/android.allium`, `ASecondFingerIsIgnored`). Telling a single
  tap from a double tap is Android's own code.
- **The page.** `jebol-input.js` does the same with pointer events, and drops
  every pointer that is not the primary one.
- **The GUI.** A finger past 8 dp scrolls (`scroll-by-finger`). A finger never
  selects text; a mouse drag does, as R3's does. A double tap selects a word
  (`click-text-face`), and cut, copy and paste work on a selection.
- **R3 has no touch or gesture events.** `event-types` ends at `char`; the
  `touch` flag is JEBOL's own (decision 79).
- **The screen draws a window scaled and moved** (`ShownWindow`) and maps a
  press back through it; raising a field above the keyboard uses it.

**How each platform delivers the gestures.**

| Gesture | Android | Page | Mac | Windows | Linux |
| --- | --- | --- | --- | --- | --- |
| Two-finger scroll | stage 2 | trackpad: a wheel already | trackpad: a wheel already | touchpad: a wheel already | touchpad: a wheel already |
| Two-finger tap | none | the OS sends a right click | the OS sends a right click | the OS sends a right click | the OS sends a right click |
| Pinch | two fingers | trackpad: wheel with Ctrl; touch: two pointers | trackpad: magnification events | touchpad: wheel with Ctrl | not delivered to Java |
| Rotate | two fingers | Safari only | trackpad: rotation events | not delivered to Java | not delivered to Java |
| Long press | a held finger | a held touch pointer | none | touchscreen: a right click already | none |
| Swipe back | Back gesture, wired | browser Back, wired | trackpad: swipe events | mouse back button | mouse back button |

The Mac's events are in the JDK's `com.apple.eawt.event`
(`MagnificationListener`, `RotationListener`, `SwipeListener`, through
`GestureUtilities`), present in JDK 25 on the CI Mac. `java.desktop` contains
the package but does not export it, so the Mac app and the Mac test runs need
`--add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED`.

**Stage 0: one recogniser in the core, and every host reports a press as
R3's does.** Three gaps found while planning it are fixed here, since each
later stage stands on them:
- Only Android counts a double press. A double click on the desktop or in the
  page, or a double tap in the page, selects nothing, where R3's host sets
  `double` from Windows' `WM_LBUTTONDBLCLK`.
- No host sends `alt-down`, `alt-up`, `aux-down` or `aux-up`: a right or
  middle press is a plain `down`, where R3's host sends the right button as
  `alt-down` and the middle as `aux-down` (`host-event.c`).
- No pointer event says `control` or `shift`, where R3's `Check_Modifiers`
  adds both, and the GUI's `click-text-face` reads `shift` to extend a
  selection.

The work:
- A pointer event's detail is `ScreenEventDetail.Pointer(across, down,
  flags)`, the flags any of `double`, `control`, `shift` and `touch`,
  replacing `Touched` and `PressedTwice`. `At` stays for a plain pointer, a
  size and a place.
- Android and the page report raw pointers to `OneSurfaceScreen`: the
  pointer's id, down, move, up or cancel, its place in dp, the time, its
  button, whether a finger or a pen made it, and control and shift. A core
  class, `PointerPresses`, turns them into events: the first pointer down is
  the pointer until it lifts and every other is ignored, as
  `ASecondFingerIsIgnored` says today; a second press of the same button
  within the window and the slop says `double`, a third does not. Android's
  `DoubleTaps` moves into it, with its test, and Android gives it
  `ViewConfiguration`'s numbers in dp; the page gives it 500 ms, 8 dp slop
  and 100 dp double-tap slop.
- The page sends every pointer with its id, button and keys, and Android
  reads a mouse's buttons and the meta state.
- The desktop sends the right button as `alt-down` and `alt-up` and the
  middle as `aux-down` and `aux-up`, takes `double` from AWT's click count
  (an even count, as Windows sends a double for the second click and a plain
  press for the third), so the system's own double-click time holds as it
  does for R3, and `control` and `shift` from the modifiers. The back and
  forward buttons stay as they are.
- The finger rules move from `spec/android.allium` to `spec/screen.allium`.
- Tests: unit tests on `PointerPresses` at each boundary (the window, the
  slop, a third press, another button between, a second pointer, a cancel);
  functional tests that each detail reaches a script with its flags and
  type, that a double click selects a word and a shift-click extends a
  selection; a desktop window test of a double click and a right click; a
  Chrome test of a double click, a touch double tap and a right click; the
  Android double-tap test stays green.

The long-press timer is stage 1's, where something first reads it.

**Stage 1: long press.**
- In a text face: the word under the finger is selected, with a handle at
  each end; dragging a handle moves that end (`mark-head`, `mark-tail`). A
  menu above the selection offers Cut, Copy, Paste and Select all, and closes
  on a tap elsewhere or after an action. In an empty field it offers Paste.
- Anywhere else: a long press is `alt-down` then `alt-up`, R3's right click,
  which faces already take.
- From a finger on Android and in the page, after 500 ms held within the
  slop. The timer runs on the screen's scheduled events with an injected
  clock, so no test sleeps.
- Tests: functional tests for the selection, the handles and each menu action
  on the clipboard; an end-to-end test on Android and on the phone's Chrome
  that long-presses a word in the example and copies it.

**Stage 2: more than one finger.**
- Android and the page pass every finger to the recogniser. The first finger
  stays the pointer, so no script changes.
- Two fingers moving together scroll what is under them.
- Tests: unit tests on the recogniser; a two-finger scroll on Android, which
  UI Automator can inject.

**Stage 3: zoom and rotate.**
- Two new events, `zoom` and `rotate`: the offset is the gesture's centre,
  `zoom` carries a scale factor and `rotate` an angle. They go in
  `docs/standing.md` beside the `touch` flag, as JEBOL's own.
- The event goes to the face under the centre; a face with an `on-zoom` or
  `on-rotate` actor takes it. The image face and the example's camera preview
  will.
- A finger pinch no face takes zooms the whole window, as a phone browser
  does, from 1x to 5x, and a drag pans it. A desktop Ctrl plus wheel no face
  takes stays an ordinary wheel.
- From two fingers (Android, the page), the Mac's trackpad, and Ctrl plus
  wheel (Windows, the page).
- Tests: unit tests on the scale, the angle and the centre; a functional test
  that a tap after a window zoom lands on the right face; a pinch on Android;
  a Mac window test that drives the magnification listener.

**Stage 4: swipe back on the Mac.** A trackpad swipe goes to the history's
Back, as Android's Back gesture does. Small; it does not hold the goal open.

What is left out, and the choices behind the stages, are decision 88.

Goal 2 leaves this file when stage 3 is green on CI.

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
5. **foreground-service, scheduled-job and alarm on iOS** (decision 81): a
   `BGContinuedProcessingTask` for a task the user started, and nothing more,
   for foreground-service; `BGTaskScheduler` for scheduled-job; a local
   notification for alarm, its script running when it is tapped. A firing
   reaches the app in its own process, which iOS starts with no screen when
   it is not running.
6. **A way to call iOS itself.** JEBOL reaches iOS's own features -- the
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
   `POST_NOTIFICATIONS` from 33 (decision 82 asks for it); predictive
   back, edge-to-edge and the foreground service types decision 81 names change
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
4. *macOS's services.* The camera's, notifications' and location's
   packaged-`.app` tests run here, their prompts pressed through
   accessibility. The steps that need a person to click stay the owner's.
5. *iOS's simulators.* Goal 3's simulator gate runs on this Mac at the start
   of a run, beside the Android stage, and its app is skipped like Android's
   when it is identical to one that passed (goal 20, 4).

**Done when** the Mac's desktop job and app stage are green in every run,
the Apple Silicon `.app` is built and checked unattended, and the external
drive holds the Mac's caches with the internal disk's use flat from run to
run.

### 22. The camera's stream and recording

`camera://` gives a still or a stream of frames (goal 2h, decision 78), and
decision 78 left recording out. Run by hand on Linux on 2026-12-11, a 640x480
stream at 30 a second showed how little of the stream had been looked at:
the window drew one frame, because a camera event is not a GUI event and
nothing called `show-now`; every frame was turned into a picture one pixel at
a time, about 600 MB a second of garbage; and stopping the camera ended the
app, because the frame already queued reached a handler that read the closed
port. Those three are fixed in the example, the guide and `Java2DSurface`.
This goal is the rest, in two parts, each with its own plan commit.

**The stream.** A live preview at the camera's rate, on every platform,
without stutter, measured rather than watched:

1. *A measure first.* A test that drives a camera at a known rate -- the
   emulated cameras CI already reads -- and counts the frames that reach the
   screen, not the ones that reach the script. Frames drawn a second, and the
   gap between frames, on Linux, Windows, macOS, the web and Android. Each
   fix below is judged by it.
2. *Each frame's cost from camera to screen.* Today a frame is copied from
   the platform into the port, copied again by `copy`, converted again for
   the toolkit, and the whole window repainted with every shape
   antialiased. Find which copies can go, whether the preview can repaint
   only its own gob, and what each platform's renderer costs for a full
   frame (XRender's mask uploads were the hottest call on Linux).
3. *How a script should show a stream.* Whether the image face should take
   a camera port directly and redraw itself on each frame, so a script never
   writes the `awake` handler, `open?` check and `show-now` the example
   needed. The guide teaches whichever is settled.
4. *Streaming out.* Whether "streaming" also means sending the frames
   somewhere -- to a server, or between two apps -- is to be settled with
   the owner before the spec.

**Recording.** Video from a camera into a file, R3 having nothing to follow:

1. *What a script writes.* How a recording starts and stops -- a field in
   `open`'s spec block, a `write` to the open port, or a scheme of its own --
   what it records into (a file, or a binary), and whether sound comes with
   it, which needs the microphone and its own permission on every platform.
   Settled with the owner, then the spec.
2. *The format.* One container and codec every platform can write: MP4 with
   H.264 is what phones and browsers read, though which formats the
   browser's `MediaRecorder` writes differs between browsers and is to be
   checked in each. Whether a script may
   choose, and what a platform that cannot write the choice answers.
3. *Each platform's encoder.* Android's `MediaRecorder` or CameraX's
   `VideoCapture`, macOS's `AVAssetWriter`, Windows' Media Foundation sink
   writer, the browser's `MediaRecorder`. Linux has no encoder of its own;
   GStreamer and FFmpeg are LGPL, so whether calling a system's copy through
   FFM is allowed is a licensing question to settle before anything else
   there, and the shipped jar takes no dependency.
4. *Tests.* A recording read back: its length, size, rate and a frame's
   pixels against what the emulated camera gave, on every platform.

**Done when** the preview keeps the camera's rate on every platform by the
measure in 1, a script can record a clip on every platform that has an
encoder and gets a catchable error where none is, the guide shows both, and
the decision that replaces 78's exclusion is written.
