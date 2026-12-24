# The scripts

What each script in `scripts/` and `android/` does, how to run it, and why it
does things the way it does. The scripts themselves carry no comments.

## scripts/build-r3.sh

    scripts/build-r3.sh [core|bulk] [output]      default: bulk, ./r3-head

Builds a Rebol binary from the vendored source in `rebol3-source/`.

- **Why it exists.** A downloaded release is always older than the checkout
  beside it. Four places were found where the two disagree, each costing time
  before the cause was known. Building from the checkout makes them the same
  thing, and `./r3-head` is the only Rebol this project consults.
- **No Siskin.** Rebol's own build tool reads `make/rebol3.nest`, runs
  pre-make and calls the compiler; `resolve-nest.r3` does the first.
- **The compiler writes to a temporary file and moves it into place only on
  success,** because `./r3-head` bootstraps its own replacement (pre-make is a
  Rebol script), and a half-written binary would leave nothing able to build
  the next one.
- **With no `./r3-head`, JEBOL's own jar is the bootstrap:** `resolve-nest.r3`
  and `pre-make.r3` run on it and write what `./r3-head` writes, every byte but
  the build's timestamps (`scripts/compare-pre-make.py` checks). Pre-make takes
  about 3 s on the jar and 0.17 s on `./r3-head`.
- **It builds for this machine's system and architecture,** never fixed ones: an
  arm64 binary will not run on an Intel Mac, and the compiler cross-compiles
  without complaint.
- **pre-make runs from `make/`,** because it reaches its own tools by relative
  path. On Linux the flags are `target-linux` and `common` in `rebol3.nest`:
  `TO_LINUX`, `-fPIC`, libm and libdl.

## scripts/r3-stack.gdb

    scripts/build-r3.sh --debug                   ./r3-head-debug, with symbols and no optimisation
    gdb -q -batch -x scripts/r3-stack.gdb --args ./r3-head-debug -q script.r3

Shows what R3's data stack does while a script runs: each `Do_Blk`, `Do_Next` and
`Push_Func` as it is entered and left, with `DSP`, `DSF` and the four cells on top.
Linux alone.

- **It starts where the script says `trace off`,** which changes nothing in a script
  that is not traced, and stops when the script ends. Without that the start of R3
  comes first, tens of thousands of lines.
- **`DSP` and `DSF` are counted from the script's own frame,** so a recording is the
  same whatever ran before it.
- **`scripts/probes/r3-stack-of-a-lone-operator.txt` is one,** of the `.r3` beside it. In
  `do [1 <> 0]` the block's `Do_Next` leaves `DSP` one higher than it found it, the value
  the block will take. In `do next [1 <> 0]` the operator keeps the top cell, DO's own
  last argument, as its left side and its result, so `DSP` is where it was, the block
  takes a cell that is not its own, and `Do_Blk` raises `missing-arg`.
  `AnOperatorWithNothingOnItsLeftFromTheSourceTest` asserts the outcome.

## scripts/resolve-nest.r3

Reads Rebol's `make/rebol3.nest` far enough to answer pre-make's one question:
which source files, mezzanine files and options a product is made of.

- **Three constructs carry all of it:** `name: [...]` defines a block, `:name`
  includes one, and `#if condition [...]` guards a piece. A key that names a
  list appends; every other key is a plain value. `file:` adds one source and
  `files:` several, as `core-files:` does (lz4 and xxhash arrive that way).
- **The platform tests are settled for the target,** the fifth argument, not
  for whatever Rebol runs the script: a word test is one of the nest's
  predicates, and a paren test reads `system/platform` or
  `system/build/arch` against the target.
- **The top-level `config:` is the enabled set, not a menu.** The shipped
  binary has `task!` and INCLUDE_TASK appears nowhere else, and
  `opt-dependencies.h` derives every MBEDTLS option from INCLUDE_MBEDTLS, which
  also appears nowhere else. Leaving it out builds a binary that will not
  compile and then will not link.
- **Every path in the spec is absolute,** because pre-make runs other scripts
  with DO, and DO of a file moves the working directory.

## scripts/app-on-my-windows.ps1

    powershell -ExecutionPolicy Bypass -File scripts\app-on-my-windows.ps1
    powershell -ExecutionPolicy Bypass -File scripts\app-on-my-windows.ps1 -Unattended

Packages `examples\an-app-of-ones-own` for Windows with `jebol-devtools`,
installs it, runs the installed and the portable app, reads back what Windows
made of them, and writes it all to `build\windows-app-report.txt`. First it
answers whether a registration under
`HKEY_CURRENT_USER\Software\Classes\AppUserModelId` lets an app no installer
placed raise a toast, asking whether a toast appeared. It installs what it needs
with winget: a JDK 25 (Temurin), the .NET SDK, and the WiX toolset jpackage
uses, as a .NET tool. `-Unattended` is CI's: the tools are already installed,
Windows' notification history answers the toast question, the installer runs
quietly, and any FAIL exits with 1.

`scripts\camera-by-hand.ps1` needs Settings > Privacy & security > Camera to
let desktop apps use the camera.

## scripts/c-surface.py

    python3 scripts/c-surface.py
    python3 scripts/c-surface.py --print

Records Rebol's C surface from Rebol's own source in `rebol3-source/` and writes
`src/testFixtures/resources/r3/c-surface.txt`, checked in so a change shows in a
diff and the audit runs without Rebol's tree. No running binary is involved: a
probe answers what one build does on one machine, and the source says what the
language is. It reads four tables:

- **`src/boot/types.reb`,** the datatype table: each datatype's typeclass
  (which `T_` dispatcher serves it), path handler, MAKE, and typesets. Seven
  datatypes share `T_String`, so an arm in `REBTYPE(String)` serves all seven.
- **`src/boot/actions.reb` and `src/boot/natives.reb`,** the declared specs:
  60 actions and 164 natives.
- **The natives the C declares itself,** 54 more, each with its spec in a
  comment above the function (`// clamp: native [...]`) and named in no boot
  file. `binary` is one, and it was the word `prot-tls.reb` stopped on for
  months while the parity report said MISSING: 0. The C symbol is no guide to
  the name (`REBNATIVE(asciiq)` is `ascii?`), so the comment is read.
- **`src/core/t-*.c`,** the arms: every `case A_XXX:` in a `REBTYPE(Name)`. A
  declaration says APPEND takes a `map!`; only the arm says whether anything
  happens. A run of labels shares one body. A run whose body is
  `Trap_Action(...)` refuses the action, and so does a run that falls into one:
  the arithmetic actions return -1 for a vector and fall into the trap, so a
  string is refused and a block cannot be multiplied.

It also reads which functions Rebol's own REBOL files publish. A file bound into
the base, sys or lib context (`do bind-lib boot-mezz` in `sys-start.reb`)
publishes what it defines at the top level, not inside a block or a
`context [...]`. Everything else is a module and publishes only its header's
`exports:`: protocol files are made modules by `sys-start.reb`, so
`prot-tls.reb` publishes nothing and `prot-http.reb` two of its forty functions.
An export is counted as a function only if its definition is one:
`repl-completion.reb`'s `completion!` is an object. Some of Rebol's C is
Latin-1, not UTF-8.

## scripts/c-parity.py

    ./gradlew unitTests --tests 'org.jebol.suite.SurfaceReportTest' functionalTests --tests 'org.jebol.suite.PortingBacklogTest'
    python3 scripts/c-parity.py            the whole audit
    python3 scripts/c-parity.py --summary  counts only

Audits JEBOL's Java against the functions Rebol implements in C: the
declarations in `c-surface.txt` against `build/jebol-surface.txt`
(SurfaceReportTest, JEBOL's native registry) and `build/jebol-library.txt`
(PortingBacklogTest, every name a booted JEBOL answers to). A function Rebol
writes in REBOL is imported from its file instead; one written in Java would be
a fork. It compares against Rebol's source rather than a dump of a running
3.22.1, which skipped silently what that build had not exposed and could not be
checked. Per C function it prints one of five verdicts:

    MISSING      Rebol has it in C and JEBOL does not have it at all.
    WRONG LAYER  Rebol has it in C and JEBOL has it in REBOL: a fork, and a place
                 where Rebol's own file cannot be borrowed over the top.
    REFINEMENTS  JEBOL has the Java, and the set of refinements differs.
    ARGUMENTS    JEBOL has the Java, and the arguments differ in number or name.
    TYPES        JEBOL has the Java, and a parameter accepts a different set of
                 datatypes: narrower is a call Rebol takes and JEBOL refuses,
                 wider one JEBOL takes and should not.

**What it cannot see is a great deal.** It compares two files, and neither says
what a running interpreter answers. It reported 279 of 279 matching while a
booted JEBOL reported `native!` for the 120 words Rebol reports as `action!`,
returned none from `words-of` for 581 of 582 functions, and gave a shorter
`spec-of` for 430. `scripts/runtime-parity.py` asks two running interpreters;
quote the two together or neither.

The rules below were each learnt from a misreading, in this script or in
`c-surface.py`:

- **`types.reb` names a typeset by its bare word,** and the specs with the any-
  prefix: the column says `string`, `append` declares `any-string!`. Six of the
  nine differ that way.
- **Doc strings are stripped first, then comments,** so a semicolon inside a
  doc string is text. Several specs keep a refinement Rebol decided against as a
  comment (PARSE's `/all`, TRACE's `/stack`, READ's and WRITE's `/as` with its
  `encoding`); reading those made the audit demand four refinements and two
  arguments no Rebol has.
- **`return:` names the answer, not an argument,** and the datatype block behind
  it belongs to the answer too. Dropping only the word made
  `factorial value [integer!]` look as though it took a decimal.
- **A dispatcher whose whole body forwards is served by the other one
  entirely** (`REBTYPE(Paren) { return T_Block(ds, action); }`); a forward
  inside a case group serves those labels alone. REBTYPE(Word) sends OPEN, READ,
  WRITE and QUERY to T_Port so that `read 'clipboard` works; reading that as
  every arm gave a word APPEND, FIND, PICK and SELECT.
- **Three dispatchers reach the shared navigation arms through
  `Do_Series_Action`,** not a case of their own; without counting it a block
  looks as though it has no HEAD, NEXT or LENGTH?.
- **`any-type!` is added by hand:** it names every datatype and so is in no
  row's typesets column (`types.reb` builds it from the table's length).
  Without it, 41 arguments read as differences that were none.
- **A typeset may name another,** and a few passes settle every one R3 has.
  Typesets are compared as the datatypes they hold, since Rebol declares
  `value<number!>` where JEBOL's registry lists integer!, decimal! and
  percent!.
- **The two datatype tables differ** (JEBOL has `java-object!`), so an argument
  declared `any-type!` is compared as "takes everything" rather than member by
  member; the difference between the tables is one line, not eighty-two.
- **`end!` is never passed by a script:** it is how the evaluator marks a
  missing argument, so a declaration that omits it still accepts every value.
- **An argument's datatype block holds spaces** (`value<integer! decimal!>`),
  so a shape cannot be split on whitespace; the name pattern excludes `<` and
  `>`, or `value1<scalar!` matched as one argument.
- **`/local` and everything after it is left out:** its words are the
  function's own working names, stack slots the C fills itself (FORSKIP's
  `orig` is `*DS_ARG(4)` in `Loop_All`). Counting them made FORSKIP look short of
  two arguments.

## scripts/runtime-parity.py

    ./gradlew testFixturesClasses
    python3 scripts/runtime-parity.py            a summary and the groups
    python3 scripts/runtime-parity.py --all      every differing function

Asks a running JEBOL and a running Rebol the same three questions about every
function, which only a running interpreter can answer: `type?`, `words-of`
(refinements included) and `spec-of`, text for text. Comparing only the spec's
length let a widened type list and a rewritten doc string read as agreement.
The function list comes from `./r3-head`, so a function JEBOL lacks shows as
ABSENT. Fields are separated by a tab, because `|` is a function name: using it
made the script report `|` absent from JEBOL.

## scripts/error-parity.py

    scripts/error-parity.py            the counts and the missing ids
    scripts/error-parity.py --quiet    the counts alone

Audits the error ids JEBOL can raise against `src/boot/errors.reb`, Rebol's
catalogue and the file JEBOL's was written from. JEBOL spells an id in four
places, and all four are read:

- `SyntaxFailure` and `EvaluationFailure` declare most of them;
- some are written where they are thrown, beside an explicit `ErrorCategory`
  (THROW's four and USER's two);
- Rebol's own library, which JEBOL runs, raises more with `cause-error` or by
  building an error object (a commented line raises nothing);
- `sys-load.reb` returns two, `bad-header` and `bad-checksum`, as words for a
  later `cause-error` to raise ("Syntax errors are returned as words").

Only those shapes count: a loose scan for quoted lowercase words answers 781.
Reading only the Java undercounts, which is the misleading kind:
`bad-checksum` read as missing while `load {REBOL [checksum: #{00}] 1}` raised
it. It also reports ids JEBOL raises that Rebol has never named (`too-deep` and
`nesting-too-deep` were two; R3 says `stack-overflow`), and ids filed under the
wrong category, which answer the wrong `e/type`. An id JEBOL cannot raise is not
automatically a gap: thirty-two are ports, files, network and security, which
JEBOL reaches through host grants, and eight are memory and stack limits the
JVM does not let a program ask about.

## The sweeps against ./r3-head

Each runs every case on `./r3-head` in a process of its own, because some cases
crash a real Rebol (`make event! [[x] [x]]` is a segmentation fault), and leaves
out any case whose process does not exit cleanly, reporting it on standard
error. Each writes the expected answers a test reads.

- **`scripts/make-to-sweep.py --out src/testFixtures/resources/org/jebol/make-and-to-as-r3-answers.tsv`:**
  every MAKE and TO, every target datatype against every source value, answered
  as `MakeAndToAnswerAsR3DoesTest` runs JEBOL: the id and ARG1 when it raises,
  the molded value otherwise, newlines as spaces, cut to fifty or eighty
  characters. `make port! %f` and `make port! http://x` are left out, since the
  test's interpreter grants no services; `MakingAPortFromTheSourceTest` covers
  the file port.
- **`scripts/near-and-where-sweep.py --out src/testFixtures/resources/org/jebol/near-and-where-as-r3-answers.tsv`:**
  every native, action and infix operator, called once per typed argument: the
  arguments before it given a value their datatype accepts, the chosen one a
  value it refuses, written by hand and again made by a paren. A refusal is
  found before the call, so nothing writes, waits or quits. The answer is what
  `NearAndWhereAnswerAsR3DoesTest` reads: the id, the near molded flat, and the
  where cut at its try. Datatypes no line can name are left out, and a
  parameter that accepts everything is skipped.
- **`scripts/error-arguments-sweep.py --out src/testFixtures/resources/org/jebol/error-arguments-as-r3-answers.tsv`:**
  what every error carries in ARG1 to ARG3: every refusal the near-and-where
  sweep wrote; `RAISED_INSIDE`, one source for each place inside a native's
  body that raises; every parse keyword alone and followed by one rule; and the
  end marker R3 leaves in a few parse errors, followed through the places a
  script can take it. Each answer is the id and `mold/flat` of the three
  arguments; an end marker is written `#(end)`, anything else `mold` refuses
  `<unmoldable>`, and a case that raises nothing `no-error`. The debug build
  asserts on its way out after some cases, so a case is judged by what it
  printed, and one that does not finish in ten seconds is left out.
- **`scripts/operator-none-sweep.py --out src/testFixtures/resources/org/jebol/operator-none-as-r3-answers.tsv`:**
  every infix operator with NONE on its left (`none <op> 1`, `none <op> none`,
  `none <op> {a}`), since an operator further into its series than its head
  takes NONE there. The answer is what
  `OperatorWithNoneOnItsLeftAnswersAsR3DoesTest` reads.
- **`scripts/edge-cases-sweep.py --out src/testFixtures/resources/org/jebol/edge-cases-as-r3-answers.tsv`:**
  the one-line cases in `scripts/edge-cases.txt`, each a title, a tab and the
  source, run in a fresh `./r3-head` apiece. They are the shapes the mutation
  sweep found the two disagreeing on, and their neighbours: for the loops,
  TAKE, TRIM, positions, images and gobs, one case for each pair of a kind of
  value, a refinement, a number and a body. `^M` in a case is a carriage
  return, as it is in a script. A case that means to differ from R3 belongs in
  `docs/standing.md` and not in the file, and one that does not finish in
  twenty seconds is left out.
  An error is written with its arguments, its `near` and its `where`, and the
  frames R3's own DO adds are taken off. `EdgeCasesAnswerAsR3DoesTest` reads
  the answers and checks how many there are, so its count changes with the
  file. `--cases FILE` runs the cases of another file. `--reached FILE` records
  no answers: it runs the cases in the build of R3 that
  `scripts/build-r3.sh --coverage` makes and marks in that file the code they
  enter, for `scripts/r3-unreached.py`.
- **`scripts/what-bulk-adds.py`:** what R3's Bulk product holds and its Core
  product does not. It runs one probe, `what-a-build-holds.r3`, on `./r3-core`
  and `./r3-head` and writes `what-only-r3-bulk-holds.tsv`, both under
  `src/testFixtures/resources/org/jebol/`. Each line is a kind and a name:
  words, natives, codecs, schemes, modules held rather than named by address,
  ciphers, curves and checksums, with the bases ENBASE takes and whether RC4
  works, which no list of names shows. It stops if Core holds anything Bulk
  does not, since the two are then not builds of one source.
  `WhatTheCoreHoldsOfR3sBulkFromTheSourceTest` runs the probe on JEBOL's core
  and fails if it prints any of those lines. A build on Linux
  has no view, audio or MIDI device, so those are not in the transcript.
- **`scripts/sweep.py image-test.r3`:** turns a suite file into a probe, each
  `--assert X` rewritten as `probe try [X]`, runs it through `./r3-head` and
  JEBOL (`org.jebol.suite.SweepRunner`, after `./gradlew testFixturesClasses`),
  and prints the assertions whose answers differ. Once the probe itself dies,
  everything after the first raise reads as a difference: fix the first and
  sweep again.

## scripts/mutation-sweep.py

    ./gradlew testFixturesClasses :desktop:testFixturesClasses :test-targets:classes \
        $(ls optional | sed 's/.*/:optional:&:classes/')
    python3 scripts/mutation-sweep.py [--seeds suite,corpus,library] [--files a,b]
        [--per-seed 20] [--jobs 3] [--rounds 1] [--shrink 200]

Changes one value at a time in code that is known to work, runs every version in
`./r3-head` and in JEBOL, and reports where the two disagree. The code comes from
Rebol's own suite, from `corpus/`, and from the functions of Rebol's library
(`mutation-library-seeds.r3`), each put in front of a few of the calls the other
two make to it. `mutate.r3` writes the versions and `mutation-harness.r3` runs
them. Each round is a folder in `build/mutation-sweep/`:

- `differences.tsv` has every difference, and `shrunk.tsv` the smallest code that
  still shows it, found by leaving values out (`mutation-shrink.r3`). `--shrink`
  says how many differences are shrunk.
- `answers.tsv` has every case with both answers.
- A difference that is meant to be there is named in
  `src/testFixtures/resources/org/jebol/mutation-allowlist.txt`, with its entry in
  `docs/standing.md`, and is counted rather than reported. An entry nothing
  matched is reported.

`--rounds 4` runs three more rounds whose starting code is the versions that made
R3 enter code of its own nothing before them had. It needs the build of R3 that
`scripts/build-r3.sh --coverage` makes in `build/r3/r3-coverage`, on Linux with
gcc, where `r3-coverage.c` marks each block of code as it is entered. The marks
are left in the round's folder as `reached`.

A round of `--per-seed 8 --rounds 4 --jobs 2` is about 88,000 cases and takes four
minutes. Each interpreter may use 1.5 GB, so do not run it beside a test suite.

## scripts/r3-unreached.py

    python3 scripts/r3-unreached.py build/mutation-sweep/<time>/reached [REACHED ...] [--out FILE]

Reads a round's `reached` and prints, for each file of `rebol3-source/src/core/`,
how many of its blocks of code were entered and which functions never were, then
the total. Given more than one file of marks, such as a sweep's and the one
`edge-cases-sweep.py --reached` writes, a block counts if any of them entered it.
`--out` writes every block that was not entered, with its file, function and
line. The libraries in folders of their own are left out.

## scripts/fuzz-bytes.py

    scripts/fuzz-bytes.py [--cases N] [--from N] [--processes N] [--minutes N] [target ...]

Damages sound files and feeds them to everything of JEBOL's that reads bytes:
the picture and document codecs, the compressors, the certificate and key
readers, `binary/read`, the scanner, PARSE, and the native extensions' readers.
It builds the jars, then runs each target in a JVM of its own
(`org.jebol.suite.ByteFuzzer`), four at a time.

`scripts/fuzz-bytes.txt` lists the targets: a name, the expression that reads
`data`, and the files of Rebol's suite, or the expressions, that make sound input
to start from. A target whose sound input cannot be read stops with an error, so
one that tests nothing is not reported as clean.

A fault is anything but a value or an error a script can catch: a Java exception
that gets out, a case past its five seconds, one that takes more than three, or a
process that ends. The bytes that did it are kept in `build/fuzz/found`, and the
script exits with 1. A case's number always makes the same bytes, so
`--from 4711 --cases 1 png` repeats one, and a larger `--from` runs cases nobody
has. The last full round was 5,000 cases of each of 55 targets on 2026-12-23,
from 10000, with no fault.

## scripts/compare-pre-make.py

    python3 scripts/compare-pre-make.py [core|bulk]

Runs Rebol's own pre-make with `./r3-head` and with the JEBOL jar, and compares
every file each writes. Each gets a fresh copy of `rebol3-source/` at the same
absolute path, resolves the nest with `resolve-nest.r3` (which must give the
same spec from both), and runs `make/pre-make.r3` from `make/`. Pre-make stamps
the build with `now` in three places (the copyright line of the boot data and
of the host init code, and the version in `gen-bootdefs.h`); the two zlib blobs
are decompressed and compared without their first line, and their sizes set
aside with them. Every other byte must be equal. Needs `./r3-head` and
`build/libs/jebol-full-3.22.5.jar`.

## scripts/terminal-width-table.py

    python3 scripts/terminal-width-table.py

Ports `UTF8_Width`'s four sorted range tables (characters that take no column,
and ones that take two) from `rebol3-source/src/core/s-unicode.c` into
`src/main/java/org/jebol/domain/value/TerminalWidth.java`, which is checked in.
Run it when Rebol's tables change.

## scripts/import-material-colour.py

    scripts/import-material-colour.py

Carries the part of Google's material-color-utilities that makes a light Tonal
Spot scheme by the 2021 rules into the core, at a pinned commit. Every file
keeps Google's licence header and says it was changed; the changes are the same
for each, and the few particular ones are in `PARTICULAR_EDITS`. Run again to
bring in another commit.

## scripts/obligations.py

    python3 scripts/obligations.py

Regenerates `docs/obligations.md` from `allium plan`: one row per test
obligation a spec implies, with a column for the test that discharges it. A row
whose obligation is already in the file keeps its test column; a new one
arrives as `(none)`, so a spec change shows as an undischarged row.

## scripts/allium_report.py

Summarises `allium check` and `allium analyse`. The CLI prints one JSON object
per spec with no separator, so the stream is decoded object by object, and it
exits non-zero on mere warnings, so this judges the diagnostics itself. It fails
on any error, any analysis finding, and any warning whose message is not in
`spec/.allium-warning-allowlist`.

## scripts/complexity.py

    python3 scripts/complexity.py            the twenty worst
    python3 scripts/complexity.py 60         the sixty worst
    python3 scripts/complexity.py --ceilings check nothing has got worse

How much deciding each method does: cyclomatic complexity, one plus every if,
while, for, case, catch, `&&`, `||`, ternary and switch guard. Crude and useful,
because a registration table deciding what an action means for each datatype
is made of exactly those. `scripts/complexity-ceilings.txt` is a ratchet, not a
limit: nothing has to come down, but nothing may go up. A brace inside a
literal or a comment is not a brace: a text block of REBOL source,
`case '{' ->` and `{@code ...}` in javadoc each once made a method look hundreds
of lines long. Three stay high on purpose: `BrotliDictionaryMatches.findAll`,
the compressors such as `LzmaEncoder`, all converted mechanically from the C, and
`SymmetryPartitionSort`, which is Rebol's own sort.

## scripts/gate-bracket.sh

    scripts/gate-bracket.sh                 6, 8 and 12, one run each
    scripts/gate-bracket.sh 4 6 8 12        those caps, one run each
    scripts/gate-bracket.sh -r 3 6 12       three runs of each, median taken

Times `./gradlew allTests` at several of Gradle's worker caps, and records what
the machine was doing meanwhile.

- **`--max-workers` is the one lever that bounds every suite's forks at once:**
  a Test task's `maxParallelForks` is per task, but each fork takes a worker
  lease from this pool. On a machine with little memory it decides whether the
  end-to-end browsers survive the functional suite beside them.
- **Each run's numbers come from its own `test-history/<stamp>/summary.txt`,**
  failing runs included, not from Gradle's output.
- **Each run clears the suites' results first.** Gradle holds a Test task up to
  date when nothing it depends on changed, so a second run would run no tests
  and archive the first run's XML under a new stamp.
- **One run each side cannot see a change smaller than the run's own spread,**
  tens of seconds. Use `-r 2` or more before believing a difference.

## android/emulator.sh

    android/emulator.sh start [N]     create the AVD if missing, boot N read-only
                                      instances (one by default) with no window,
                                      and wait until each has finished booting
    android/emulator.sh stop [N]      shut them down
    android/emulator.sh serials [N]   print the instances' serials, one a line

- **A Pixel Tablet** (2560 by 1600 at 320 dpi, so 1280 by 800 dp, the size the
  examples are proved on) on the API 35 Google APIs image, and as the second a
  **Pixel 7** on API 37, whose Chrome is new enough for the web build. x86_64
  under KVM on Linux and on an Intel Mac, arm64-v8a under the Mac's own
  hypervisor on Apple Silicon.
- **The SDK** is `ANDROID_HOME`, else where Android Studio puts it
  (`~/Android/Sdk`, `~/Library/Android/sdk`).
- **The instances take ports from 5584 down, two apart,** so they never take
  over an emulator someone is using from 5554 up, and each adb port stays inside
  the 5555 to 5585 adb watches: a phone at 5586 had its adb connection drop
  mid-run.
- **Read-only** lets one AVD run several times at once.
- **Not Gradle Managed Devices,** which refused the image sdkmanager installs
  and stalled fetching its own.

## scripts/android-on-my-phone.sh

    scripts/android-on-my-phone.sh [--with-tests] [--profile] [serial]

Puts the JEBOL app on a phone plugged in over USB, measures it, and leaves it
installed to be used by hand. Writes what it measured to
`build/phone-timings.txt`, the file to paste back.

- `--with-tests` also runs `androidEndToEndTests` on the phone (`-Pdevice`).
- `--profile` records a ten-second simpleperf profile, after the timings, while
  you drag the slider, into `build/phone-drag.perf.data`.
- `serial` picks the device when more than one is plugged in.

Before running it: on the phone, Settings > About phone > tap Build number seven
times, then Settings > System > Developer options > USB debugging on. Plug it
in and accept "Allow USB debugging?".

## scripts/camera-by-hand.sh and scripts/camera-by-hand.ps1

    scripts/camera-by-hand.sh                    Linux: the .deb, unpacked and run without installing
                                                 macOS: the .app in ~/Applications, where macOS asks for the camera
    scripts/camera-by-hand.sh --web              the web build, served on localhost and opened in the browser
    scripts/camera-by-hand.sh --android [serial] the APK, installed on the phone plugged in and started

Opens the example app, Notes, so its camera can be checked by hand: plug a
camera in, press Cameras to list them, Start or stop the camera to see the live
picture, and Take a photo to save one. It builds the app each time, so it is
always the checkout as it stands. Windows has its own,
`scripts\camera-by-hand.ps1`.

## scripts/check-android-build.sh

    scripts/check-android-build.sh [class]

Checks that the machine builds and runs JEBOL's Android side, and writes what it
found to `build/android-check.txt` to paste back. It installs the Android SDK if
there is none (`scripts/setup-machine.sh`), checks that the root build takes
`android/` in, then runs one device test class on one emulator it boots and
shuts down itself: `TheCoreBootsOnArtTest` unless a class is named. The IDE half
is by hand; the report ends with it.

## scripts/check-vscode-extension.sh

    scripts/check-vscode-extension.sh path-to-vscode/code

Checks that VS Code debugs REBOL with the extension JEBOL's distribution carries.
Download VS Code's archive from code.visualstudio.com, unpack it, and give the
path of the program `code` in the folder it makes. The script installs the
extension with VS Code's own command, then debugs a script with F5, an app from
a `launch.json` and an app that is already running, and prints a line for each
thing it checked. It takes about half a minute, shows no window, and gives VS
Code a profile of its own, so it changes nothing in yours. Port 4711 must be
free. What it runs inside VS Code is `scripts/vscode-check/driver.js`.

## scripts/make-device-host-certificate.sh

Makes the root and the leaf the Android end-to-end suite's TLS server on the
host presents to the app, at whichever address the run gives the device:
`10.0.2.2` from an emulator, localhost through adb reverse from a phone. A set
of its own, so the core's fixtures from `make-test-certificates.sh` stay as they
are. The root is handed to a debug build for one launch only; nothing trusts it
otherwise. The two certificates are checked in. The leaf's private key never
is: it is written to `~/.config/jebol/device-host-key.pem`, goes into
jebol-ci-config's vault as `device_host_private_key`, and the toolchain role
installs it on each machine that runs the device suites.

## scripts/app-on-my-mac.sh

    scripts/app-on-my-mac.sh

Packages `examples/an-app-of-ones-own` as a macOS `.app` with `jebol-devtools`,
checks it with the Mac's own tools, opens it as Finder would, and writes what it
found to `build/mac-app-report.txt`, the file to paste back. Needs a JDK 21 or
newer on the PATH to run Gradle; Gradle fetches the JDK 25 jpackage comes from.
Xcode's command-line tools give codesign, plutil and iconutil:
`xcode-select --install`.

## scripts/check-spec.sh

Validates every Allium spec: the structural check, then process analysis. It
runs without `pipefail` on purpose: `allium check` exits non-zero on warnings
alone, so the verdict comes from `allium_report.py`, which knows which warnings
are the checker's own blind spots.

## scripts/material-schemes.sh

Writes the colour roles of Google's own Tonal Spot light scheme, from
material-color-utilities' Java compiled at a pinned commit, for the seeds in
`MaterialSchemes.java`. JEBOL's port is held to the table exactly.

## scripts/probes/media-foundation-layout.sh

    scripts/probes/media-foundation-layout.sh > scripts/probes/media-foundation-layout.txt

Prints the Media Foundation GUIDs, constants and COM vtable slots that
`MediaFoundationCamera` uses, read from mingw-w64's copy of the Windows SDK
headers, which apt downloads without installing.

## scripts/setup-machine.sh

    scripts/setup-machine.sh

Installs what `./gradlew allTests` needs on a fresh Ubuntu machine, and on a
Mac the pinned allium (through rustup, into `~/.cargo`) and the Android SDK.
Safe to run again: each step checks before it installs. On Ubuntu it asks for
sudo; on a Mac it needs none.

**Installing the Android SDK accepts Google's Android SDK licence on your
behalf,** as Android Studio asks you to. Read it at
https://developer.android.com/studio/terms before running this.

| What | Why |
| --- | --- |
| Java 21 (`openjdk-21-jdk`) | The core's and Android's toolchain, and Gradle's daemon (`gradle-daemon-jvm.properties`) |
| Java 25 (`openjdk-25-jdk`) | The desktop's toolchain for FFM, the tests' and jpackage's, and the `java` on the PATH |
| fakeroot | jpackage's `.deb` |
| allium | `cargo install allium-cli`, pinned, for `checkSpec` (needs rustup and a C linker); a newer one checks `spec/` by rules the spec was not written to |
| python3 | `scripts/allium_report.py` and the parity scripts |
| Chrome | `endToEndTests`, from Google's apt repository |
| Firefox | `endToEndTests`, from Mozilla's apt repository, never the snap. A Firefox snap is removed, and its profile in `~/snap/firefox` with it |
| zsh, openssl | `scripts/build-r3.sh` and `scripts/make-test-certificates.sh` |
| Android SDK | `android/` and `checkCoreForAndroid`, in `~/Android/Sdk`: the command-line tools, platforms 33 and 35, build tools 37 (d8) and 36 (the Android Gradle Plugin's own), the emulator, and the x86_64 API 35 and 37 images |
| v4l2loopback | `camera://`'s tests on Linux write a known picture into `/dev/video42`, named "JEBOL test camera", which shows its capture side only while a test writes, as a real camera's is there only while plugged in. Ubuntu signs the module for its own kernels, so Secure Boot needs no key of ours. The video group lets a run that is not at the seat, as CI's is, open it |

On macOS the Android SDK goes into `~/Library/Android/sdk`, where Android
Studio puts it: the command-line tools for the Mac's processor, the same
platforms, build tools and emulator, and the API 35 and 37 images the processor
runs (arm64-v8a on Apple Silicon, x86_64 on Intel), then `ANDROID_HOME` in
`~/.zprofile`. Everything else `allTests` needs on a Mac is the README's
Building section.

- The command-line tools are pinned and checked against the digest Google
  publishes in https://dl.google.com/android/repository/repository2-3.xml;
  sdkmanager fetches and checks everything after them itself.
- `yes` is piped into sdkmanager inside `{ yes || true; }`: `yes` dies of
  SIGPIPE when sdkmanager stops reading, which `pipefail` would count as the
  pipeline failing. sdkmanager can stop at a prompt of its own even with every
  licence accepted, and with nothing on its input it waits there for good, so
  the install is fed `yes` too.
