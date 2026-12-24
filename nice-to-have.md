# Nice to have

Work that would be good to have and can wait, split off from `goals.md` by the
owner on 2026-12-24. Nothing here is started unless the owner asks for it, and
a piece of work moves to `goals.md` before it is begun. The numbers are shared
between the two files, so a number means one goal wherever it stands.

A finished goal, or a finished part of one, is deleted; what it said is in the
git history.

---

### 15. Find where JEBOL's answers differ from R3's by mutating real code

A grid per feature cannot find a difference that only appears when two
features combine, so real code is changed one value at a time and run through
both interpreters. **Stopped on 2026-12-24 at the owner's word, with what had
been found fixed and tested.** It had been started while it stood below the
line, without being asked for.

**What exists** is described in `docs/scripts.md`: `scripts/mutation-sweep.py`
over three sets of seeds (Rebol's suite, `corpus/*.corpus` and the functions of
the library), which shrinks each difference and sets aside what
`mutation-allowlist.txt` names; a build of R3 that records which of its code
ran, read by `scripts/r3-unreached.py`; and `scripts/edge-cases.txt`, 16,523 of
whose cases `EdgeCasesAnswerAsR3DoesTest` holds JEBOL to. What was found is
findings 130, 158, 256 and 267 in `docs/rebol-findings.md`, and what JEBOL
keeps different is in `docs/standing.md`.

**What is left:**

1. **The last large sweep's leftovers.** 88,283 cases at eight changes a seed
   left seven differences, all in how an event's words are broken over lines,
   which has been changed since. At twenty-four a seed these were left and not
   looked into: `none? all [s: "áb" pick s 0]`, `probe <> dates1: query %file`,
   `reduce reduce :self`, `binary/init -2147483649 none`,
   `make img: image! [2x2 [break]]`, `(continue make vector! [i8!]) == "text"`
   and a changed case each of the suite's struct 150 and image 192.
2. **Ten lines of the allowlist** matched nothing at twenty-four a seed. Each is
   either stale or needs a rarer change to show.
3. **The parts of R3 no case reaches.** 16,756 of the 24,021 blocks of its C ran.
   The most left are in `u-zlib.c` (861), `u-lzma.c` (784), `u-jpg.c` (687),
   `f-dtoa.c` (291), `p-crypt.c` (152), `u-png.c` (149), `n-crypt.c` (104),
   `n-image.c` (81), `p-file.c` (80), `s-unicode.c` (80), `f-deci.c` (67),
   `p-net.c` (66), `t-struct.c` (64), `n-io.c` (51), `l-scan.c` (50) and
   `p-checksum.c` (50). No script can reach `a-lib.c`, `f-extension.c`,
   `d-dump.c`, `m-pools.c` or any `Init_` function.
4. **DELECT binds its input.** R3 binds the words of the input block that name
   commands to the dialect, and leaves them so. JEBOL leaves the input as it was.

**Done when** a round over every set of seeds leaves nothing unexplained, and
what of R3 is unreached is in `docs/standing.md` beside the other measures.

### 5. Each value answers its own paths

`Evaluator.writeThroughLastSegment` (cc 48) and `Evaluator.selectWith`
(cc 38) still chain through time, bitset, error, string, gob, handle, event,
struct, image, vector and block, and `BlockPath`, `GobPath`, `HandlePath`,
`ImagePath`, `EventPath`, `StructPath` and `VectorPath` are statics taking the
value as argument one. Each value should answer through `PathTarget`, as
objects, maps, dates, pairs and tuples already do. An event's path reads the
host's ports, which `PathTarget` does not pass, so how it gets them is settled
first.

**Tooling to fix on the way:** `PortingBacklogTest` reads R3's function list
from source files and JEBOL's from what is a function at run time, so
`init-schemes` -- which sets its own name to `'done` once run, in both
interpreters -- reads as missing.

### 4. A real MIDI device through `javax.sound.midi`

The `midi` scheme is registered and its actor is `MidiSchemeActor`, behind
the `MidiDevices` host port. The web and iOS have an adapter; the desktop
starts with `NoMidiDevices`, which lists nothing. What is left is an adapter
behind `MidiDevices` over
`javax.sound.midi`, wired by the command line as the clipboard is. Input
arrives on another thread and reaches the port's `awake` through the
interpreter's postbox, as a `read` event; the C sends one for each message
that arrives. Opening a port that is already open raises `already-open`
rather than connecting twice (decision 71), and the adapter must keep that.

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
4. **Android and iOS** already do their side through the system. Android reads
   and writes it and iOS reads it, through `image/load/as` and
   `image/save/as`; iOS has no encoder. Only the codec of step 1 is missing
   there.

A host that cannot do one side refuses it the way a page refuses dds: a
catchable error naming the format and the host. The spec first, as everywhere:
the codec and each host's answer go in `spec/web.allium` and its desktop
counterpart before any test.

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

### 21. The camera's live preview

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
This goal is the rest of it: a live preview at the camera's rate, on every
platform, without stutter, measured rather than watched. Recording is goal 26.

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

**Done when** the preview keeps the camera's rate on every platform by the
measure in 1, and the guide shows how a script shows a stream.

### 7. Dev tools

JEBOL's side is 1 and 2. The rest is one executable jar taking JEBOL's jar as
its one dependency, in a project of its own beside `devtools/`, which is the
Gradle plugin that packages apps (decision 78). That jar is `jebol-dev.jar`,
which has the dev server (decision 101). Goal 24 comes first and adds the
debugger to it.

**The manual and an example**

1. **`--manual` prints the guide, `docs/index.html`, to standard output as text.** The file is
   copied into the jar's resources at build time. Today it prints the usage
   that `--help` prints.
2. **One worked dialect with a test**, stating that DELECT matches by type in
   any order where PARSE matches by position, and written so a rule that does
   not match raises rather than answering false and being dropped. This is the
   example an AI author copies.

**The server an editor or an AI tool talks to**

3. **The session.** JSON-RPC over stdio, one long-lived interpreter session, so
   an editor or an AI tool starts it once and keeps talking to it.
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

### 26. Recording from a camera

Video from a camera into a file, R3 having nothing to follow:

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

**Done when** a script can record a clip on every platform that has an
encoder and gets a catchable error where none is, the guide shows it, and
the decision that replaces 78's exclusion is written.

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

### 20. An architecture review in CI

The owner, 2026-11-24: further stages that review a change's design and can
reject a build that every test passed. The rules already exist, in CLAUDE.md
and `docs/decisions.md`; they move into a skill the stage runs over the
change, and a rejection is a failure like any other.

### 32. Start as fast with the optional parts as without them

The owner noticed on 2026-12-24 that CI's runs had gone from 68 minutes to 90. It
began at run 132, which first carried the optional parts on Android: the phone
stage went from 36 minutes to 54. A third of that is their own tests. The rest is
that every interpreter now runs their REBOL files when it starts.

| Start | Core | With every optional part |
| --- | --- | --- |
| The dev machine, warm | 31 ms | 42 ms |
| The dev machine, the first in a process | 681 ms | 838 ms |
| A CI phone or emulator, the median test | 216 to 624 ms | 347 to 887 ms |

The largest are `prot-mysql.reb` (3.7 ms warm), `codec-swf.reb`,
`codec-bbcode.reb` and `codec-pdf.reb` (1.3 to 1.5 ms each).

1. **Run a part's file when it is first used.** An app starts faster everywhere.
   What a script can see before that has to stay as R3 has it: the names in
   `system/codecs`, `system/schemes` and `system/modules`.
2. **Let the largest tables of cases share an interpreter.**
   `ErrorArgumentsAnswerAsR3DoesTest` starts 1,127 and takes sixteen minutes of the
   phones' time. This speeds up CI alone.

### 31. Remove SWF completely

The owner, 2026-12-24: nobody uses Flash movies any more. R3's Bulk product has
the codec, so this is a difference on purpose.

What goes:

1. **The part itself:** `optional/swf`, and its name in `settings.gradle.kts` and
   `buildSrc/src/main/kotlin/OptionalParts.kt`, which takes it out of
   `jebol-full`, the phones, the site and the build tools' `requires`.
2. **What tests it:** its movies in `src/testFixtures/resources/archives/`, the
   LZMA movie in `ArchivesWithLzmaFromTheSourceTest`, its lines in
   `scripts/fuzz-bytes.txt` and `mutation-allowlist.txt`, and its name in
   `TheShippedJarCarriesTheOptionalModulesEndToEndTest`,
   `AModuleInAnAbsentOptionalPartFromTheSourceTest` and `SuiteSelectionTest`.
3. **The SWF assertions of Rebol's suite** in `codecs-test.r3`, listed as not run,
   with why, as `needs-an-optional-part.txt` lists them now.
4. **The docs:** `docs/builds.html`, decisions 74 and 99, and an entry in
   `docs/standing.md` under what differs from R3 on purpose.

What stays is what R3's own borrowed files say: the `swf` endings in its MIME types
and `identify`, and the word in `boot-symbols.txt`.

**Done when** `import 'swf` says there is no such module, as for any other name,
and nothing else names it but those files, the suite's list and the docs.
