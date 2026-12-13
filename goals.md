# Goals

What is left to do on this port, in one order. A finished goal, or a finished
part of one, is deleted; what it said is in the git history.

Nothing else goes here. What has been decided is in `docs/decisions.md`, where
the port stands and where it differs on purpose is in `docs/standing.md`, and
how to work on any goal is in `docs/porting-guide.md`.

---

## The goals

Ordered by importance. The one that takes JEBOL to iOS comes first, with
the defects that would hurt there fixed before each stage.
Agreeing with the C comes before improving on it: a place where JEBOL answers
something a real 3.22.5 does not is a defect.

### 3. iOS, with the core compiled to C by TeaVM

The core reaches iOS through TeaVM's C backend, with coroutines on, and Xcode
compiles that C (decision 89). The spikes that chose this route, and every
flag and workaround they needed, are in `docs/ios-port.md`.

**How JEBOL lives in an iOS app.** It is the web build's arrangement, with a
thread in place of the browser's worker (decision 28):

- **One thread for JEBOL.** Swift starts a thread that runs `main`. TeaVM's
  runtime lets only that thread run Java, and inside it every
  `java.lang.Thread` is one of TeaVM's green threads. They switch wherever
  one blocks, so the app's interpreter and a headless job's interpreter
  interleave there.
- **Swift never touches a Java object.** Everything from iOS (touches, keys,
  the lifecycle, location fixes, camera frames, a job firing, an answer to a
  question JEBOL asked) arrives as bytes. Swift appends them to a queue in C,
  behind a mutex, and calls `teavm_interrupt()`. On Apple that writes a byte
  to the pipe TeaVM's event loop sleeps on, which is safe from any thread. A
  green thread drains the queue, hands each event to its interpreter's
  postbox and wakes its pause, as `PageListeningPause` does with the page's
  messages.
- **Draw lists go the other way.** JEBOL calls an exported C function, which
  copies the surface calls and hands them to the main thread
  (`DispatchQueue.main`). The view replays them with Core Graphics, as the
  page replays them on a canvas.
- **A question to iOS** (`read location://`, the clipboard, a dialog) is a
  request in the queue's other direction. Its green thread waits for the
  answer, which comes back through the queue, as `WorkerRoundTrip` does on
  the web.
- **Stopping a script from outside** (iOS ending a background task, the user
  tapping stop) has to reach a script that is computing and never waits, so
  no green thread would run to drain the queue. Swift sets a C flag that the
  interpreter reads through `@Import` at the checks it already makes for its
  own deadline.

**Services** (decision 81), as `HeadlessFiring` and `FiringHub` do them on
Android. Both move from `android/runtime` into the core, so that iOS uses
them too:

| A script asks for | Android | iOS |
| --- | --- | --- |
| `scheduled-job` | `JobScheduler` runs `JebolJobService` | `BGTaskScheduler`: an app refresh, about 30 s, when iOS chooses |
| `alarm` | `AlarmManager` sends `JebolAlarmReceiver` | A local notification. Its script runs when it is tapped |
| `foreground-service` | `JebolForegroundService` keeps the process with an ongoing notification | `BGContinuedProcessingTask` for a task the user started, with iOS's own progress display |
| A location watch in the background | A foreground service | Background location updates (the "location" background mode and "Always" permission). iOS keeps the app running while they flow |
| Occasional location without staying awake | A scheduled job | Significant-change location or visit monitoring. iOS wakes or relaunches the app after about 500 m of movement |

A firing goes to the running app's interpreter as an event when there is one.
When there is none, a headless interpreter runs the job's script and posts
"done", and Swift completes the task. When iOS starts the process just for a
firing, it has no screen, and JEBOL boots in about 0.3 s, well inside an
app refresh's budget. A wait that spans a suspension ends late, as on
Android's doze.

**Steps:**

1. **The core builds for TeaVM C on every push, and runs on Linux.** `ios/`
   (below) carries the spike's plugin (clone, entropy), its build-each-file
   script and the flags `docs/ios-port.md` lists. A native Linux binary runs
   Rebol's suite through its own harness, beside the JVM, and the two must
   match. This needs no Mac and catches a TeaVM regression on every push.
   Fixed in the core first:
   - `Encodings.inflate` passes the dummy byte raw inflate needs;
   - `Molder.renderImage` no longer makes TeaVM reuse one variable for an
     integer and a pointer;
   - UTF-16LE does not depend on the JDK's charsets;
   - `protect-test`'s `IllegalStateException` from `Context.contextHolding`,
     which the JVM throws too.
2. **The same in the simulator, on the CI Mac.** `xcrun simctl spawn` runs
   the binary and the suite inside a simulator this stage creates and
   deletes. The binary lives on the internal disk: on an external volume,
   macOS asks for permission before the simulator's loader may open it.
3. **The bridge and a minimal app.** The JEBOL thread, the C queue, draw
   lists out, the stop flag, and a SwiftUI app whose one view shows
   `1 + 2`. Then the same on a phone, with signing.
4. **The app.** The view replays the surface calls. Touches, the keyboard,
   and pausing and resuming are handled as on Android, using the 2010 GUI's
   touch work (decisions 79 and 88). iOS has no system back gesture, so the
   app recognises a swipe from the left edge as back and from the right edge
   as forward, the way a browser on the phone does (`spec/nav.allium`).
5. **iOS's ports**, the ones in the table below that need nothing from iOS's
   UI or devices: files, digests, ciphers, environment, machine, network,
   TLS, images, console and tasks.
6. **The services** in the table above.
7. **iOS's own features**, the rest of the table below: the screen's input
   and dialogs, clipboard, notifications, location, camera and MIDI. Each
   has a Swift half that talks to JEBOL through the queue.
8. **A gate on the simulator**, as on Android: the examples driven in the
   app, a gate of its own.
9. **The packager makes an iOS app from the same `app.reb`**
   (`jebol-devtools`, decision 78). The packager is a Gradle plugin, as
   Android's own build is Gradle, and iOS is built by Xcode.
   The owner, 2026-11-21: how the one packager reaches Xcode is asked when
   this step is planned, not before.

**The ports.** Every port in `HostPorts`, what Android uses for it, and what
iOS will:

| Port | Android | iOS |
| --- | --- | --- |
| `files` | The app's store folder (`FileSystemPort`) | The app's sandbox, through TeaVM's file classes: the spike's copy of `FileSystemPort`, without `FileChannel` and with its own `relativize` |
| `carriedFiles` | `ClasspathFiles` | `ClasspathFiles`: TeaVM compiles the resources into the binary |
| `digests` | `JvmDigests` | CommonCrypto, with SHA-3 from the core's own `Sha3`. The spike's `probe_digests.h` does all but SHA-3 |
| Ciphers (`javax.crypto`) | The JDK's | CommonCrypto and Security. Today the web's stand-ins refuse, which fails six of Rebol's suite files |
| `environment` | `AndroidEnvironment` | A map. TeaVM has no `System.getenv()` |
| `machine` | `AndroidMachine` | An iOS machine port: the system, its version and the home folder. `PropertiesMachine` reports `TeaVM` |
| `processes` | Refused | Refused: Apple does not allow an app to start another program |
| `network` | `JavaSocket` | Sockets through `@Import`, or Network.framework. TeaVM has no sockets |
| `secureTransport`, `certificateAuthority` | `JavaSecureTransport`, `JavaCertificateAuthority` | Network.framework's TLS, with `SecTrust` as the authority |
| `http` | None: HTTP runs over the sockets | None |
| `images` | `AndroidImage` | ImageIO (`CGImageSource`, `CGImageDestination`) |
| `console` (a line read from the operator) | Not given | None. A script's printing is output, not this port: `LogcatOutput` on Android, the unified log (`os_log`) on iOS |
| `pause` | `WakeablePause` | `WakeablePause` on TeaVM's green threads, wrapped to drain the C queue after each slice |
| `tasks` | `ThreadTasks` | `ThreadTasks` on TeaVM's green threads. To prove in the simulator |
| `screen` | `OneSurfaceScreen`: `AndroidSurface`, `AndroidPointers`, `AndroidKeys`, `KeyboardEdit`, `AndroidHistory`, `Density` | `OneSurfaceScreen`: Core Graphics replays the surface calls, Core Text measures text with the carried font, touches, the soft keyboard (`UITextInput`), and the edge swipes for history |
| `windows` | `AndroidWindows`: dialogs, `PasswordDialog`, `ColourDialog`, `PickedDocuments` | `UIAlertController`, a secure text field, `UIColorPickerViewController`, `UIDocumentPickerViewController`, and `UIApplication.open` for `browse` |
| `clipboard` | `AndroidClipboard` | `UIPasteboard` |
| `background` | `AndroidBackground` | The services table above |
| `notifications` | `AndroidNotifications` | `UNUserNotificationCenter` |
| `location` | `AndroidLocation` | Core Location, as above |
| `camera` | `AndroidCamera`, `Camera2Session` | AVFoundation (`AVCaptureSession`). Frames go through the queue into `NewestFrame` |
| `midiDevices` | None | CoreMIDI |

**Where it lives** (2026-11-29). As Android does: an `ios/` build of its own
that takes the core through `includeBuild("..")`, and that the root build
includes only on a Mac with Xcode, as it includes `android/` only where it
finds an SDK (decision 73). Step 1's Linux build is the exception: it needs
only TeaVM and a C compiler. `ios/` holds the TeaVM plugin, iOS's adapters,
the C queue and the Swift bridge, the Xcode project's template, and iOS's
suites, outside `allTests`. `devtools/` gets only `PackageIos`, and carries
what `ios/` builds, as it carries Android's runtime. Extensions are compiled
into the app rather than loaded, so the packager chooses them from
`app.reb`'s `requires`.

**Memory.** iOS does not page an app's dirty memory out: it compresses it,
and kills an app over its limit outright (jetsam), with no exception. So:

- The heap's maximum sits below the limit `os_proc_available_memory()`
  reports, so that running out reaches the script as `no-memory` and
  `withMemoryCeiling` still holds, rather than iOS killing the app first.
  TeaVM fixes the heap's sizes when it generates the C (`teavm_initHeap` in
  the generated `main`), and a maximum of 2048 MB or more overflows. So the
  maximum is chosen at start-up by an entry point of JEBOL's own.
- A memory warning from iOS runs a full collection
  (`teavm_gc_collectFull`, which TeaVM exports) and drops caches.
- To find out: the footprint on a phone. On Linux it is about 75 MB for
  `1 + 2` and 270 MB for 300,000 objects; the heap starts at 1 MB and grows.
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

**Before anything in JEBOL: a debugger on the reference.** The stack drift
of decision 66 was found from about forty black-box probes on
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
3. **Add to the dev-tools project.** JSON-RPC over stdio, one long-lived interpreter session, so an editor or an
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
   from 267s to there; no single cause is left. The largest share,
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
served tree, and a `%../` refused with nothing requested. `CHANGES.md`'s note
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
The proof: `print + 1` raises `cannot-use` in R3 and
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
platform, as Flutter does layout. The layouts that scale to the screen
(decision 79) are the first piece of that.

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

### 21. The camera's stream and recording

`camera://` already works on every platform (decisions 78 and 85, the rules
in `spec/camera.allium`). `read camera://` starts the camera and returns the
first whole frame after it has settled, as an `image!`. An opened port keeps
only its newest frame: each frame replaces the last, and a `read` event is
queued only when none for the port is already waiting, so frames never pile
up. `copy` takes the newest frame as an `image!` of its own. Recording, and
anything beyond pictures (sound, focus, zoom, the torch), was left out.

Run by hand on Linux on 2026-12-11, a 640x480 stream at 30 a second showed
how little of the stream had been looked at:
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

### 23. The interpreter's hot path, from reading it

Decision 37 named what JFR could see and decision 38 took it out. What follows
came from reading `Evaluator.walkFramesUntilDone` and everything it reaches,
and **none of it is measured**: each item names work the code does on every
call or every value walked, which is a reason to suspect it and not evidence
that it costs anything. The instrument is `scripts/timing.py speed` on a branch
against main, one change at a time, and an item that measures as noise is
deleted from here with the figure that killed it.

**Work done on every call that nothing reads.**

1. **`readNameWrittenAt` runs eagerly** (`Evaluator.java:1108`, from
   `startCall`, `startInfixCallIfOperatorFollows` and
   `startInfixCallWithNoneOnLeft`). It reads the block, type-tests what it
   finds, pulls a `spelling()`, and for a path calls `remaining()` -- a list
   -- and indexes that. The string it builds is read only when an argument
   error or NEAR is raised, so `i + 1` in a loop pays for it every iteration
   and nothing ever looks. `PendingCall` should keep the position and read the
   name when something asks for it.
2. **`built.nativeName().equals("do")`** (`Evaluator.java:1163`) compares a
   string on every native call in the system to find one native, and it is the
   first conjunct so it always runs. A `reEvaluatesWhatItProduces` on
   `NativeValue`, false by default and true on `DoNative`, takes it out.
3. **Every `Frame` allocates an `ArrayDeque`** (`Evaluator.java:1873`), whose
   no-argument constructor takes a sixteen-element array at once. That is one
   per function call, per paren and per block pushed, and most frames hold no
   pending call or one. Take it when the first call is pushed, or link the
   calls through a field of their own.

**The lookup done twice.** `deliver` calls `startInfixCallIfOperatorFollows`
(`Evaluator.java:921`), which calls `findOperatorAt` (`:984`), which resolves
the next word through the whole context chain to ask whether it is an `op!`.
When it is not -- which is almost always -- the next `takeOneStep` resolves the
same word again. The frame should keep the position it resolved and the slot
it found, and `resolve` should take them when the position matches: nothing
can change between the two.

**Allocation on the path every value takes.** `deliver` wraps every value
produced in `Optional.of` (`Evaluator.java:909`), `feedWaitingCall` (`:939`)
returns another on each turn of that loop, `findOperatorAt` returns one per
value delivered, `requireParameterAccepts` (`:969`) chains a `filter` and an
`ifPresent` over two capturing lambdas, and `isSwitchedOnFor` (`:976`) builds
an `Optional` and a bound method reference for every argument fed. It is the
shape decision 38 removed when it took the stream pipelines out, one size
down, and `invoke` is far too large to inline, so escape analysis does not
reach the ones that cross it. Null and a boolean say the same thing here.

**A bound word does not carry its slot, and the binding already knows it.**
`Context.findSlotOrNone` (`Context.java:218`) searches by name on every
lookup: it walks the parent chain, and at each level `SlotTable.findPosition`
either scans up to eight names with `String.equals` or, above that, reads a
`HashMap<String, Integer>` and unboxes the answer. The system context holds
hundreds of slots, so every global word takes the map and the boxing, which is
the `HashMap.getNode` and `String.equals` share decision 37 measured at 7 to 17
per cent. The C puts the context and the index in the word's own cell, so a
bound word's lookup is `slots[index]`, and `Context.sharedCanonicalName`
(`:82`) already probes the context's own slots to hand the word its name and
then throws the position away. Two sizes of fix:

1. **The table.** `Map<String, Integer>` becomes an open-addressed `String[]`
   and `int[]`, probed with `==` on the name the binding shared. No boxing, no
   `equals`, and nothing outside `SlotTable` changes.
2. **The word.** The bound word keeps the index. `SlotTable.add` only
   appends, so an index stays good as a context grows; the care is
   `supersededBy` and `giveWayTo`, where a lent frame is built from the same
   list of names and the two sets of indices answer to each other, which is how
   the C gets away with it.

**The block's storage is a `List`.** `BlockStorage.items` is an `ArrayList`
(`BlockStorage.java:15`), so `at` (`:74`) is an interface call, then
ArrayList's own bounds check, then the array read, with a subtraction on each.
It is on every value the interpreter reads, and the profile had it at 6 to 8
per cent. A `Value[]` and a length of its own take out a dispatch and a layer
of checking.

**Two to measure before touching.**

1. **The pattern switch in `takeOneStep`** (`Evaluator.java:888`) compiles to
   `SwitchBootstraps.typeSwitch`, a cascade of type tests rather than a jump
   table. `WordValue` is first, which is right, but a literal integer falls
   through all ten cases into `default` and takes two more `instanceof` there,
   and a literal is the commonest value in a loop body. An int tag feeding a
   `tableswitch` would be one jump -- after reading what the bootstrap really
   emits, which may already be better than it looks.
2. **What a function call allocates**, counted from `startCall` and `push`: a
   `PendingCall`, its argument list and that list's array, the declared-order
   list, a `Frame`, the frame's deque and its array, an `OpenCall`, a locals
   `Context`, its `SlotTable` and that table's two arrays. Eleven or so, where
   the C writes into a stack it already has. Pooling frames and reusing one
   argument buffer per depth is the direction, and the most invasive thing
   here, so it waits for the rest.

**The order.** 1 to 3 first, because they are small, local and cost nothing to
undo. Then the table, which has the best ratio of work to effect of anything
the profile has named. Then the double lookup and the allocation churn. The
word's index and the block's storage are projects and come last.

**Done when** each item above has either landed with the figure it moved
`scripts/timing.py speed` by, or been deleted with the measurement that showed
it was noise; the speed row in `docs/standing.md` says where the interpreter
then stands against a real 3.22.5; and what the hot path turned out to cost is
a decision rather than a goal.
