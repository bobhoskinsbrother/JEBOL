# Nice to have

Work that would be good to have and can wait, split off from `goals.md` by the
owner on 2026-12-24. Nothing here is started unless the owner asks for it, and
a piece of work moves to `goals.md` before it is begun. The numbers are shared
between the two files, so a number means one goal wherever it stands.

A finished goal, or a finished part of one, is deleted; what it said is in the
git history.

---

### 41. Tell the LLM which changed lines have not run

The owner, 2026-12-31: faster compilers solve the wrong problem. The problem is how to get
faster, correct feedback to the LLM, that a person can watch if they need to.

A test says that something is wrong, and the debugger says why. Neither says anything of
code that no test or click has reached. A misspelt word in it is not seen until it runs,
and a misspelt set-word is never an error: `cuont: count + 1` makes a new word, and the
count stays as it was.

After a save, `check_app` says which of the changed lines have not run since, by file and
line, so that the LLM knows what to try next. The dev tools' window marks the same lines.
It is a fact about the run and never a guess.

**First, find out whether it is needed.** Give a small model, such as Haiku, a short brief
for a small app, with no hints about REBOL, and note:

- each wrong turn, what showed it, and how many rounds it took to put right
- the time from a save to the LLM knowing, correctly, whether the change worked
- each fault that nothing showed

**Not a linter.** The owner, 2026-12-31: REBOL is too dynamic for one to give much. Only
running a block says whether it is code, data or a dialect, and a program can make words and
code as it goes. A linter would be sometimes wrong, and the LLM would then change good code.

**Done when** the trial is written up, and `check_app` names the changed lines that have
not run, or the trial has shown that it need not.

### 38. Money in every currency

The owner, 2026-12-28: money that is only ever American is wrong, and it is put right in
the core. `£10.50 + $5.85` calculates, with rates from an extension. Planned, not begun.

R3 reads `£10.50` and `CAD100.00` as words, so this differs from R3 on purpose. Rebol's
suite asserts nothing against it: it refuses a mark after the digit, as in `"1£"`, and that
stays refused.

**What is written**

| Written | Is |
| --- | --- |
| `$10.50`, `£10.50`, `€10.50`, `¥1050` | US dollars, British pounds, euros, Japanese yen |
| `CAD100.00`, `AUD100`, `KRW1000` | any other currency, by its ISO code in capitals |
| `GBP10.50`, `JPY1050` | the same values as `£10.50` and `¥1050`, for a keyboard or terminal that cannot type the mark |
| `TOP10`, `TRY1` | Tongan and Turkish money, which are words in R3 |
| `£`, `£rate`, `top10`, `POP3`, `SHA256` | words, as now |

- **A code needs no decimal point.** The owner, 2026-12-28: yen has no decimal places, so
  `JPY1000.0` is wrong. An amount is molded with the places it has, as `$` is.
- **A quote still makes a word:** `'TOP10` is a word, and so is `'CRC32`. `CRC` is the Costa
  Rican colón, and R3's zip codec says `checksum data 'CRC32`, which this keeps working. No
  code is an exception: `CRC32` without the quote is 32 colones. The owner agreed to it,
  2026-12-28, and a clash found later is handled when it is found. The universal mark, `¤`, is
  no way round one, as no keyboard has it.
- **`TOP10:` is an error,** as `$10:` is. As a set-word it would set a word that no script
  could then read, as `TOP10` alone is money.
- **A mark needs only a number after it,** and then follows the rules `$` has: `-£10.50`,
  `£.50`, and `£10x` is an error.
- **A comma stays R3's decimal point.** `$1,000` is one dollar and `$1,000.50` is an error,
  in R3 and in every currency here. Thousands are written `£1'000.50`.
- **`$` stays the default currency,** as the suite asserts `"$1234" = mold to money! 1234`.
  A setting changes the currency that `to money! 10` gives.

**How it calculates**

- **The left one wins.** `£10.50 + $5.85` is pounds and `$5.85 + £10.50` is dollars. A plain
  number takes the currency it meets.
- **A converted amount is cut at 10 decimal places,** rounded neither up nor down. Only a
  converted one: `$10 / 3` has 25 places as in R3, and the suite asserts
  `$1e-100 = ($1.00 / 1e100)`. Arithmetic keeps R3's 26 digits.
- **`=` is worth the same and `==` is the same currency and amount,** as `$1 = 1` is true and
  `$1 == 1` is false. `=` converts, and is false when there is no rate. `<`, `max` and `sort`
  convert, and are an error with no rate.
- **FIND, SWITCH and map keys never convert,** so what they find does not move with a rate.
- **No rate is an error** in arithmetic, and that is all the core does without an extension.
- **Every operator converts first.** The owner, 2026-12-28: the right side becomes the left's
  currency, and then it is ordinary arithmetic in one currency. So `£4 * $4` is £4 times what
  $4 is in pounds, as `$4 * $4` is $16.
- **`to binary!` keeps the currency.** R3's 12 bytes hold a sign, an exponent and the digits,
  and nothing says dollars. Dollars stay those 12 bytes. Any other currency has its code in
  three more, so `to binary! £10.50` is 15. R3 reads the first 12 and drops the rest. The
  owner agreed to it, 2026-12-31.

**Open to more, closed to change.** The core knows what a currency is, and is given the rest:

| Given | As | The core's own |
| --- | --- | --- |
| Currencies | code, mark if any, decimal places | the ISO list and the four marks |
| Rates | a function from two currencies to a rate | none |
| Rounding rules | a named function, which a script applies by name | cut at 10 places |

A state's tax rounding is such a rule. The list is fixed at 3.23.1, and a script asks for a
later currency in its header, so that adding one changes no script that did not ask. The
header must then be read before the body, which today is read first: an edit to `sys-load.reb`.

**The exchange extension**

- **It carries a table to begin with.** The owner, 2026-12-31. It is downloaded when the
  extension is built for a release and checked in with its date, so there is always a table,
  with no network too.
- **It fetches a newer one when its table is over a week old,** when it is imported and at the
  first mixed sum after that, and keeps it between runs.
- **When it cannot fetch or cannot read what came, it does its best:** the owner, 2026-12-28 and
  2026-12-31. It keeps the table it has and logs that with `log-error`, saying what failed and
  the date of the table in use. A script can read that date too. The owner chose `log-error`
  over `log-warn`, which prints nothing when `system/options/quiet` is on, as it is for a script
  run from the command line, in R3 too. `log-error` always prints, but among the script's own
  output, so it is logged once for each failed try and not at every sum.
- **A fetched table replaces the old one only when all of it is read and makes sense:** a date,
  every rate a number above zero, and the dollar, euro, pound and yen among them. A changed
  format can still read without an error and give nonsense.
- **After a failure it waits an hour before it tries again,** so that a script with no network
  does not wait at every sum.
- **A script can set its own table in its header,** the owner, 2026-12-31, as the rates or as
  a file of them:

  ```rebol
  REBOL [
      Needs: [exchange]
      Exchange-rates: [date 31-Dec-2026 base USD GBP 0.78225 EUR 0.93509]
  ]
  ```

  That table is used as it is, however old, and nothing is fetched. A currency it does not have is
  an error, and is not looked up elsewhere, so that one sum never mixes two tables.
- **The rates come from Frankfurter,** `https://api.frankfurter.dev/v2/rates`, with the European
  Central Bank's own file when that fails. Tried on 2026-12-28:

  | Source | Currencies | From a page | Terms |
  | --- | --- | --- | --- |
  | Frankfurter v2, a blend of central banks' rates | every ISO code tried but `VED` | yes | free, commercial use too, no key; can be self-hosted |
  | European Central Bank, daily XML | 29 and the euro; no `CRC` or `TOP` | no | free, naming the ECB as the source |
  | ExchangeRate-API's open endpoint | 166 | yes | free, but needs a link to it wherever its rates show, and no redistribution |
  | fawazahmed0's currency-api | those tried, and crypto | yes | its licence and its sources were not confirmed |

- **These are reference rates,** not what a bank would charge, nor a tax office's. Whoever needs
  those sets a table.
- **Its tests ask a server of their own,** never the real source.

**The version is 3.23.1,** the owner, 2026-12-28, as scripts written for 3.22.5 still run. The
exceptions are a script that uses as a word `£`, `€` or `¥` and a number, or a currency's code
in capitals and a number, such as `TOP10`. Of the REBOL that JEBOL carries and Rebol's suite,
only `CRC24` and `CRC32` are such words. JEBOL also says which R3 it follows, 3.22.5, since R3
may bring out a 3.23.1 of its own.

**The order**

1. The tests, for everything above, seen to fail.
2. The value: each amount has its currency, and arithmetic, ROUND, ABSOLUTE, comparing and
   an hourly rate keep it. Most of the work is here, and `$` must not change.
3. Reading and molding: marks are more than one byte in the UTF-8 the scanner reads. The
   debugger scans source by itself.
4. The three things given, and the header read before the body.
5. What takes a literal `$` off: the CSV codec and MySQL's `to-sql`. Then Postgres, JSON,
   Java's `BigDecimal` and the editors' grammar.
6. The exchange extension.
7. The version, the specs, the guide, the differences from R3 and a decision.

### 15. Find where JEBOL's answers differ from R3's by mutating real code

A grid per feature cannot find a difference that only appears when two
features combine, so real code is changed one value at a time and run through
both interpreters. **Stopped on 2026-12-24 at the owner's word, with what had
been found fixed and tested.** It had been started while it stood below the
line, without being asked for.

**What exists** is described in `docs/project/build/scripts.html`: `scripts/mutation-sweep.py`
over three sets of seeds (Rebol's suite, `corpus/*.corpus` and the functions of
the library), which shrinks each difference and sets aside what
`mutation-allowlist.txt` names; a build of R3 that records which of its code
ran, read by `scripts/r3-unreached.py`; and `scripts/edge-cases.txt`, 16,523 of
whose cases `EdgeCasesAnswerAsR3DoesTest` holds JEBOL to. What was found is
findings 130, 158, 256 and 267 in `docs/project/findings/`, and what JEBOL
keeps different is in `docs/project/standing.html`.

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
what of R3 is unreached is in `docs/project/standing.html` beside the other measures.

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

**An extension jar as SQLite's is (decision 63, `docs/java/writing-an-extension.html` section 11)**, `jebol-pdf`, built here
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

### 36. Try JEBOL on a page of the guide

A page with an editor on the left and the result on the right: what the script
prints, and any window it opens. It starts with a few examples to choose from. The
owner, 2026-12-26: not yet, and on the site there is, not on another.

**Agreed or proposed:**

- **It runs in the reader's browser,** on the WebAssembly build, and no server runs a
  script. It is downloaded only when Run is pressed: about 4.4 MB.
- **It runs in a frame with `sandbox="allow-scripts"`,** which the browser treats as a
  stranger to the rest of the site: no access to the guide's pages or what they
  store, and no camera, location, clipboard or notifications. Files last until the
  page is closed.
- **Stop ends the worker,** so a script that never finishes cannot hold the page.
- **No links that carry a script** at first. If there are any later, they fill the
  editor and wait for Run.
- **The build is a copy under `docs/`,** renewed at a release and not at every change,
  since GitHub serves that folder and the build is 14 MB before it is compressed.
- **The guide a distribution carries** is opened as files, where this cannot run, so it
  links to the page on the site.

**First, a trial here:** start JEBOL inside such a frame. A frame like that may not
start a worker from an address, so the page probably has to start it another way.
The rest depends on this, and it has not been tried.

**Done when** the page runs an example that prints and one that opens a window, in
Chrome and Firefox, Stop ends a script that loops, and a test shows that a script
cannot read what the guide has stored.

### 20. An architecture review in CI

The owner, 2026-11-24: further stages that review a change's design and can
reject a build that every test passed. The rules already exist, in CLAUDE.md
and `docs/project/decisions/`; they move into a skill the stage runs over the
change, and a rejection is a failure like any other.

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
4. **The docs:** `docs/builds/index.html`, decisions 74 and 99, and an entry in
   `docs/project/standing.html` under what differs from R3 on purpose.

What stays is what R3's own borrowed files say: the `swf` endings in its MIME types
and `identify`, and the word in `boot-symbols.txt`.

**Done when** `import 'swf` says there is no such module, as for any other name,
and nothing else names it but those files, the suite's list and the docs.

### 39. Try the dev tools' app on an Intel Mac

The owner, 2026-12-31: not important now. CI builds the Intel app under Rosetta, which
is not an Intel Mac. The owner has one to try a build on, and no good way to make it
part of CI.

One script is run on it by hand. It opens the app, makes an app, runs it, changes it while
it is open, debugs it and packages it, and says what passed. If CI cannot build the Intel
app under Rosetta, the script builds it there too.

**Done when** the download page says which version was tried on an Intel Mac.

### 40. The project's scripts in REBOL

The owner, 2026-12-31: many of the Python and shell scripts could be REBOL scripts, run by
JEBOL itself. There are 27 in Python, about 4,100 lines, and 34 in shell, about 2,200, in
`scripts/`, `ios/` and `android/`. Moving them uses JEBOL on real work every day, which
finds what is missing or slow in it, and leaves Python out of what a machine needs.

**What moves,** one script at a time, the simplest first:

1. **Those that read files and print a report,** such as `c-parity.py`, `c-surface.py`,
   `complexity.py`, `obligations.py` and `runtime-parity.py`.
2. **Those that make a file the project keeps,** such as `make-uts46-tables.py`,
   `terminal-width-table.py` and `import-material-colour.py`.
3. **Those that run programs and compare what they print,** such as the sweeps,
   `timing.py` and `fuzz-bytes.py`. JEBOL and R3 stay processes that the script starts, so
   a fault in the JEBOL that runs the script does not change what is measured.
4. **The shell scripts that do more than call one program after another,** such as those
   that make the test certificates.

**What stays as it is:** `setup-machine.sh`, which runs before there is a Java to run
JEBOL on; `build-r3.sh`, `carry-jebol.sh` and others that only call a compiler or Xcode;
the PowerShell scripts, which call Windows itself; and the JavaScript of the page and of
the VS Code extension.

**To settle first:** which JEBOL runs them. One built from the tree may be broken by the
change that is being checked, so a script the build or CI needs runs on a released one.

A moved script gives the same output as the one it replaces, on the same input, before the
old one is deleted. What JEBOL turns out to lack is fixed in JEBOL, not worked around in
the script.

**Done when** no Python is left in the project, and each shell script left is one of those
that stay.

### 42. Passkeys: logging in with a fingerprint, a face or a PIN

The owner, 2027-01-01, from building WhatsUp, which begins with passwords and does not wait
for this. An app can log somebody in with what unlocks their device, and the service keeps
only a public key, so it has no secret to lose.

**What a script can do:**

1. **Ask whether this device can do it,** so the app offers a password where it cannot.
2. **Make a passkey for an account,** from the service's challenge and who the account is
   for. It gets back what the service has to keep.
3. **Log in with one,** from a challenge. The device asks for the fingerprint, face or PIN,
   and the script gets back a signed answer to send to the service.
4. **Check that answer in the service,** which is a REBOL script too: the signature, the
   challenge, the site it was made for, and that the count of its uses went up.

Somebody who cancels is a clear answer and not an error, so the app can offer the password.

**Where, in this order:** a page in a browser, through WebAuthn, then the desktop, then
Android if it comes as part of it. A platform that cannot do it says so.

**To settle first:**

- How it looks in REBOL.
- Whether it belongs in an extension.
- What each desktop lets an app do with no paid membership and no library JEBOL cannot
  carry. macOS may ask for an entitlement that only a paid Apple account gives, and Linux may
  have nothing that every desktop shares.
- Which site an app that is not on a page belongs to, as a passkey is made for one site.

**Done when** an app on a page makes a passkey and logs in with it, a service on JEBOL
checks the answer and refuses a wrong one, and each platform does it or says that it cannot.

### 43. Links that open an app

Asked for through WhatsUp, 2027-01-01, and ranked with passkeys. A link then shares a group,
a notification leads to the right chat, and a web page leads back to the app.

- **An app that starts can read the link that opened it:** on a page the address's query and
  fragment, and elsewhere the link itself. Today nothing in `system/options` has it.
- **An app that is open is told** when another link arrives.
- **`app.reb` says which links are the app's,** a scheme of its own or https addresses, and
  each platform's package registers them.
- **On a page a used link can be taken out of the address bar,** as it may hold a secret.

What a link says comes from a stranger, so it is data to the app and never code.

**Done when** the same app is opened by its link, and told of a second one while it is open,
in a browser and on each platform it is packaged for.

### 45. Files in the folder that are not the app's

Asked for through WhatsUp, 2027-01-01. Its service, notes and specs are in the app's folder.
With `run --web` saving any of them loads the page again, and a package carries them all,
the service's code included, where anybody can read it. Only `tests` is left out today.

- **`app.reb` names them,** as in `ignore: [%server/ %docs/ %NOTES.md %*.db]`.
- **Saving one starts nothing again, and no package or site carries it.**
- **The guide's page on reloading is corrected.** It says that only files the app has used are
  watched, which is so in a window and not with `run --web`.

**Done when** a saved file that is named starts nothing again, and is in no package, on each
platform.

### 47. Turning a control off

Asked for through WhatsUp, 2027-01-01. Its message box and send button are off until a chat
is open, which it does with styles of its own, as the GUI has no way to say it.

- **A face can be turned off and on again while the app runs,** and a layout can start with it
  off.
- **One that is off is drawn paler, in every look,** and takes no click, no key and no Tab.
  If it has the focus, it loses it.
- **A group or a panel that is off turns off all it holds.**

**Done when** a button, a field and a group are turned off and on in a window, in a browser
and on both phones, and the guide says how.

### 48. Enter in a form presses its main button

Asked for through WhatsUp, 2027-01-01, whose forms do it with a style of their own. A web
form does this. Today Enter goes to the next field, and after the last field nothing has the
focus.

- **A layout names the button,** and Enter in its last field presses it.
- **To be decided:** whether Enter in any other field presses it too, as in a web form, or
  goes to the next field, as now.

**Done when** a sign-in form is sent with Enter in a window, in a browser and on both phones,
and the guide says how.

### 49. A key pressed with Shift in an app's test

Asked for through WhatsUp, 2027-01-02. A test's `press` gives a key alone, so no test of an
app can try Shift+Enter or Shift+Tab, though an app can tell them apart.

- **A test presses a key with Shift, Control or Alt held,** in a window, in a browser and on
  both phones.
- **To be decided:** how it is written, such as `press/shift 'enter`.

**Done when** a test goes back a field with Shift+Tab and starts a line with Shift+Enter on
each of them, and the guide says how.

### 50. A smaller `jebol-devtools.jar`

The owner, 2027-01-02, on seeing that the release's jar is 79 MB. The command and every
app to download carry that jar, so each of them is as much larger.

It holds a built JEBOL for each system that an app is packaged for, so that packaging
neither compiles one nor downloads it:

| What | In the jar |
| --- | --- |
| iOS: full and core, each for an iPhone and for the simulator | 40.2 MB |
| The web: full and core | 14.5 MB |
| The desktop's jars | 9.0 MB |
| The twelve extensions | 5.6 MB |
| Android | 4.5 MB |
| The dev tools, the guide and the fonts | about 4 MB |

Only a Mac with Xcode can use the part for iOS. GitHub takes no file over 100 MB in a
repository, and the package for APT, which is in one, is 83 MB.

- **To be decided: how.** The owner has two or three ways in mind, and says which before
  any of it is planned. Leaving iOS out of the downloads for Linux and Windows is not one.
