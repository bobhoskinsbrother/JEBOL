# JEBOL

## Editing files: use Edit and Write, never a script

**No `python3 - <<'PY'` heredocs to rewrite source, and no `sed -i`.** Use the
`Edit` tool for a change and `Write` for a new or fully-replaced file.

I have leaned on python heredocs to batch several edits into one call. It is
faster to type and worse in every other way: the diff is invisible until it has
already happened, an `assert old in t` that fails leaves the earlier edits of the
same script applied, the escaping of the code being edited has to survive two
languages, and nothing checks that the file was read first. `Edit` fails loudly on
a non-unique or absent match and changes nothing.

Batch by making several `Edit` calls, not by writing a program that edits.

Scripts are still right for what they are for: `scripts/c-parity.py` and
`scripts/c-surface.py` are the project's own measures and are run, not written
inline.

## Searching this codebase: use the IntelliJ MCP, not grep

**Every search of code in this repository goes through `mcp__intellij-index__*`.**
Reaching for `grep`, `rg`, `sed` or `awk` on a path under this project is a
mistake, and one I have made repeatedly after being told not to.

Which tool for which question:

| The question | The tool |
| --- | --- |
| Where is this class or file? | `ide_find_class`, `ide_find_file` |
| Where is this defined? | `ide_find_definition` |
| Who calls this? Who reads this field? | `ide_find_references` |
| What implements this interface? | `ide_find_implementations` |
| What does this override? | `ide_find_super_methods` |
| What calls what, transitively? | `ide_call_hierarchy` |
| What is the type tree here? | `ide_type_hierarchy` |
| Text or a pattern, when structure will not do | `ide_search_text` |
| Are there errors in this file? | `ide_diagnostics` |
| Rename a symbol everywhere | `ide_refactor_rename` |
| Delete a symbol and its uses | `ide_refactor_safe_delete` |

`ide_search_text` is the fallback when the question really is textual -- a
comment, a string literal, a REBOL word inside a `.reb` resource. It is still the
MCP and still better than grep, because it knows the project's scope and
exclusions.

**Rebol's own source is in the project too.** `rebol3-source/` is a checked-in copy
of the Oldes/Rebol3 checkout, so the IDE indexes it and the MCP searches it like
anything else. That is where every port is read from:

| Reading | Path |
| --- | --- |
| The datatype table, the 224 declarations, the error catalogue | `rebol3-source/src/boot/` |
| The C itself | `rebol3-source/src/core/` |
| The structs and the lexer's character classes | `rebol3-source/src/include/` |
| Rebol's own library, the files JEBOL borrows | `rebol3-source/src/mezz/` |
| Rebol's own test files -- a third authority | `rebol3-source/src/tests/units/` |

So `ide_search_text` with `filePattern: "*.c"` answers a question about the C, and
there is no reason left to grep it.

**IntelliJ indexes the checked-in copy.** All three file types resolve:
`Skip_Left_Arrow` finds `rebol3-source/src/core/l-scan.c`,
`integer-divide` finds `rebol3-source/src/boot/ops.reb`, and a suite group name
finds `rebol3-source/src/tests/units/lexer-test.r3`. Run `ide_sync_files` if a
search comes back empty for something that is certainly there.

One thing to expect from it: JEBOL vendors copies of the mezz and the suite under
`src/main/resources/dev/jebol/mezz/` and `src/testFixtures/resources/rebol-suite/`, so a
search often returns the same line twice, once from each. The `rebol3-source/` hit
is the authority; the vendored one is what JEBOL currently runs, and where they
differ that difference is itself worth knowing.

**The one place a shell search is still correct** is build output: the test result
XML under `build/` and what the parity scripts print. That is data rather than
code, and it is not indexed.

Everything else -- `src/`, `spec/`, `corpus/`, `docs/`, `rebol3-source/` and the
build files -- is the project, and the MCP is how it gets searched.

**After editing Java, ask `ide_diagnostics` before running the gate.** It answers
in a second where `./gradlew` takes five minutes, and it catches the whole class of
mistakes -- a missing import, an unreachable branch, a dangling doc comment under
`-Werror` -- that have cost several round trips here.

## Two IDE servers, and which one does what

Two MCP servers talk to the same running IntelliJ, and they barely overlap.

**`intellij-index`** (`mcp__intellij-index__*`, the IDE Index MCP Server plugin)
answers questions about the code: every tool in the table above. It is the one
for searching, navigating, diagnostics and refactoring.

**`jetbrains`** (`mcp__jetbrains__*`, JetBrains' own MCP Server, port 64342)
does what the index server cannot:

| The job | The tool |
| --- | --- |
| Run a run configuration, or list them | `execute_run_configuration`, `get_run_configurations` |
| Debug: breakpoints, stepping, the stack, evaluating an expression | `xdebug_*` |
| Build in the IDE and get its errors | `build_project` |
| A one-off structural check across files | `run_inspection_kts` |
| The project's modules and dependencies | `get_project_modules`, `get_project_dependencies` |

Where both offer a tool -- text and symbol search, rename, call hierarchy, a
file's problems -- use the index server's, so there is one way to ask each
question. The gate is still `./gradlew allTests` from the shell; a run
configuration is for running one test class while working, not for the gate.

## Names: a method name is a message, not a sentence

**You are sending the receiver a message -- `object.dispatchCommand()` -- and
the name is the message.** A command or a question, not prose about the code:
`a`, `an` and `the` are words a sentence needs and a message does not.
`scanTheItem` is `scanItem`, `copyTheMap` is `copyMap`,
`combineWithANumber` is `combineWithNumber`, `combineFromTheLeft` is
`combineFromLeft`, `asMoneyInTheCurrencyOf` is `asMoneyUsingCurrency`. A
fresh `aBlah` or `theBlah` is the sign that a sentence was written and then
pointed at an object. The same words are furniture in a variable or a type
name.

**A predicate is a question, and there the article is the question.**
`isAFile` keeps its: "is a file" is what is being asked, not furniture
around it.

**And the verb is the operation.** `may` hedges the answer into nothing:
`mayLoseATime` is `willDeductTime`, `mayMeetADate` is
`canBeUsedToCalculateDate`. A metaphor hides the operation (`meet`,
`lose`) -- name the operation. A relative clause is the same failure in a
longer shape: `confineAnyInterpreterThisOneStarts` is `constrainInterpreter`,
`writeWhatConsolePrints` is `responseBasedOnOutcome`.

**And `of` belongs to the static constructor, and almost nowhere else.**
`IntegerValue.of(...)` and `List.of(...)` keep it, because it is the idiom
and it builds the object - sparingly even there. Anywhere else a trailing
`Of` is naming the method's own argument, and it goes: `formThePairsOf` is
`formPairs`, `readTheOctetOf` is `readOctetAt`, `findTheChildOf` is
`childAt`.

**A name flagged for review is read, not stripped.** Look at what the body
does and name that. `hasNoOrderToTakeTheFirstSoManyOf` is
`isObjectErrorModuleOrPort` - the positive question the body answers, never
flipped to `isNot` to make a call site read well. `isTheStarThatMeansKeepIt`
is `isWildcard`, `giveBackWhatTheCollectorTook` is
`removeCollectedReservations`, `furnitureOfAResizableWindow` is
`resizableWindowInsets`. Naming the branches is right when the branches are
the method: `lendTheElementOf` is `convertToCharacterValueOrReturnInput`.

**If the shorter name is lossy, keep the longer one.** `canonFor` was
shorter; `canonicalIndexFor` was the name.

The older names are all over the tree and are renamed as they are touched
(`ide_refactor_rename`, never by hand), with `relatedRenamingStrategy:
"none"`: the default also renames what it judges related, which here has
caught test classes, a tree the rule leaves alone. A rename aimed at an
enum constant's declaration can land on the enum type itself; aim it at a
use site. What this rule is for is the new one.

The test tree is outside the rule: a test class and a test method name what
the test exercises -- a description of behaviour, not a message sent to an
object -- and a sentence belongs there.

## Rebol's own test suite runs fully in JEBOL. JEBOL's own tests are the record

Two different things run here and they have different jobs.

**`RebolSuitePart1Test` to `RebolSuitePart12Test` run Rebol's own `.r3` files**,
each a whole set of files sized by their assertions so a device runner can
spread them, and `RebolSuiteTest` checks that the parts hold every assertion
exactly once. The suite is the authority on what a
real 3.22.1 answers and the measure of how far the port has got, and while JEBOL is
catching up its assertions are what to obey: if it says `e/arg1 = "path"`, that is
the answer, and a disagreement means JEBOL is wrong until the C says otherwise.

**It is scaffolding, though.** It is vendored somebody else's test code, it is
10,144 assertions (10,132 on every build, 12 in `./gradlew
networkTests`) so a failure names a group rather than a behaviour, and it
will be deleted when it goes green. Coverage that lives only there does not survive
that.

**So every behaviour fixed because of a suite assertion gets a JEBOL test too**, in
`src/functionalTest/java`, standing on its own: it builds an interpreter, asserts on JEBOL, and
reads no `.r3` file. Quote the suite in the comments -- "Rebol's own test asserts
this twice" is worth knowing -- but never depend on it.

Which means each piece of porting produces two things, and the second is the one that
lasts:

- the suite assertions go green, and the count in 5c comes down;
- a `*FromTheSourceTest` covers the same behaviour independently, including the cases
  the suite does not check.

That last clause earns its keep. The suite asserts two charsets are equal; a JEBOL
test can also check the range really holds `#"m"` and rejects `#"A"`, because two
equal bitsets could both be empty. The suite checks `img/1` on one image; a JEBOL test
walks all four hash forms. Going past the suite is how a wrong reading gets caught
that the suite would have let through.

## Porting a compressor, a codec, or anything else that must be byte-exact

Four rules, each of which exists because it was broken and cost something.

**Build the canonical reference before the port, not after.** The reference C is right there
under `rebol3-source/`, and a hundred lines of shell will compile the encoder
alone into a program that reads a file and writes its compressed form to stdout.
Then any input can be diffed against the truth in a second. On the Brotli
encoder that harness found two defects within minutes of existing, and one of
them -- a hash table cleared at every block instead of once -- was invisible in
every test written before it, because it needed more than one block of input to
show. Building it first also means the port can be bisected: shrink the input
until the smallest failing case is one line.

Instrumenting the reference is fair game and often the fastest answer. Copy the
tree into the scratchpad, add a `fprintf`, recompile. That is how the Brotli
port learned that the encoder is told the input length even though Rebol never
sets it -- which changes which of four hashers runs -- after reading the code
had concluded the opposite twice.

**Coverage is a list of boundaries, not a count of samples.** The Brotli decoder
was reported as checked against a hundred and thirty two real streams at all
twelve levels, and could not read a fifty kilobyte one. All hundred and thirty
two were short. A number sounds like evidence and is not; what is evidence is a
written list of the boundaries -- nothing, one, two, three bytes, one under and
one over each block size, either side of the megabyte where the code changes --
with the test that covers each one beside it, or the word `(none)`.

For a compressor the boundaries that matter are almost never the ones in the
public interface. They are the sizes at which the implementation changes what it
does: the block it reads at once, the window, the point where a table is swapped
for a wider one, the length at which it stops bothering to compress at all. Read
the C for those numbers and test either side of every one.

**Use the reference project's own test corpus, not one you invented.** Brotli's
top two levels passed every input this project could think of -- English text,
noise, long repetitions, mixtures of all three, three thousand generated cases
-- with a constant wrong that makes one of them divide its blocks three times
where the C divides them ten. Three files in Brotli's own corpus catch it
immediately, and its twelve megabyte file then caught two more faults that
nothing smaller reached. The corpus is a release asset rather than part of the
repository: fetch `testdata.txz` from the `dev/null` release at
https://github.com/google/brotli/releases. Where a slice of it is the only thing
that pins a behaviour, check the slice in with its licence and say why.

**Check that a fixture is what it says it is.** A test that builds a binary in
REBOL with `to char!` gets two bytes for every value above 127, so
`counting 16384` is forty-eight thousand bytes and a test named for a block
boundary sits nowhere near one. Assert the input's length and checksum, not only
the output's. A fixture that lies makes a green test that measures nothing, and
nothing else in the build will ever notice.

## Porting an extension R3 names

**JEBOL never fetches an extension** (decision 58). One R3 names in
`system/modules` is ported to Java and served from inside the build, or carried
in an extension jar (decision 63).

**What it exports is read from its source, never from running it.** The
repository's `src/*-rebol-extension.r3`, at the tag R3's address names,
declares the commands: read it as text. Reference answers come from its C
compiled here from source and loaded into `./r3-head`, never from a release
binary.

**A probe is never thrown away.** Whatever is compiled or scripted to learn an
answer is checked in as a generator with the tables or transcripts it writes, or
becomes a test, and that test is what stays.

## Find the cause before clearing the symptom

**Nothing that blocks or fails a run is dismissed, closed, killed, deleted,
silenced or retried until its cause has been investigated.** That covers a
dialog on a machine's screen, a crash report, a hung job, a held lock and a
test that passes the second time. Clearing it destroys the evidence, and it
comes back.

Before touching it:

- **Read what it says.** A dialog's text, not its size or its owner's name; a
  crash report's stack, not its file name.
- **Find what raised it,** from the logs, reports and times on that machine.
- **Say what JEBOL did to provoke it,** even when the failing process is not
  JEBOL's: what JEBOL starts, creates or deletes can set off another program's
  fault.
- **Look for earlier occurrences,** and check whether they share the cause.

Report what was proven apart from what is inferred. If the cause cannot be
found, say so and keep the evidence; turning off the message is not a fix, and
is the owner's to choose.

## Running the suite

**`./gradlew allTests` is the gate.** Four projects hold code and each keeps
the tests of its own: the root is the core every platform
carries, `desktop/` the command line, the window and the JVM's own machine,
`web/` the page and the browser's program, and `debugger/` the debugger and the
protocol editors speak to it, which needs the core alone (decision 103).
Each has the same four source sets,
`src/unitTest`, `src/functionalTest`, `src/endToEndTest` and `src/networkTest`,
built by the `jebol-suites` convention in `buildSrc`. The gate runs the spec
check, then every project's unit suite, then every functional suite, then every
end-to-end suite, then the desktop's window, one stage at a time:

| Task | Source set | What is in it |
| --- | --- | --- |
| `unitTests` | `src/unitTest` | Tests that never build an interpreter: values, codecs, the reader, the domain on its own |
| `functionalTests` | `src/functionalTest` | Tests that build an interpreter and run REBOL through it, Rebol's own suite included |
| `heapExhaustionTests` | `src/functionalTest` | The core's functional tests tagged `exhausts-the-heap`, which run the JVM out of memory on purpose, in one fork of their own |
| `endToEndTests` | `src/endToEndTest` | Tests that drive a real interface: the command line, a real Chrome, servers the tests spin up themselves |
| `:desktop:desktopWindowTests` | `desktop/src/endToEndTest` | The end-to-end tests tagged `opens-a-real-window`, in one fork that is not headless; they need a display and fail without one (decision 72) |
| `:extensions:<name>:unitTests`, `:functionalTests`, `:endToEndTests` | `extensions/<name>/src/...` | Each extension jar's own tests, archived as `<name>UnitTests`, `<name>FunctionalTests` and `<name>EndToEndTests`; `docs/java/writing-an-extension.html` section 11. Twelve extensions: SQLite, Postgres, whose database tests need Docker, Vault, one of whose tests does, and the nine of R3's, which the site carries and either desktop jar finds beside it (decisions 58 and 100) |
| `:optional:<name>:unitTests`, `:functionalTests` | `optional/<name>/src/...` | What only R3's Bulk product has, which the core leaves out as R3's Core product does (decisions 74 and 99): six compressors, twelve modules, the whois and MIDI schemes, the named colours, the image codecs, fourteen natives, six checksums, two bases, thirty-six ciphers with RC4, six curves, and the window functions with the GUI. Each part's own tests, those of the GUI in `view`'s, and the assertions of Rebol's suite that need it, with the part present. Archived as `optional<Name>UnitTests` and `optional<Name>FunctionalTests` |

`./gradlew unitTests` runs every project's unit suite, and so on for each
name; `./gradlew :desktop:unitTests` runs one.
`./gradlew optionalPartsFunctionalTests` runs every optional part's functional
suite and `./gradlew extensionsFunctionalTests` every extension's, which CI does
on Windows, where it does not run `allTests`. Results go to
`build/test-results/<suite>` in the root: the core's under the names above,
a subproject's with its name first (`desktopUnitTests`, `webEndToEndTests`).
Every suite runs from the root, so a path in a test is the same wherever the
test lives.

**A test lives in the project whose code it exercises**, and the core's tests
name nothing of the desktop's or the web's: they compile without either.
They build their interpreters on `PlatformUnderTest`, which `AnInterpreter`
and `SuiteHost` find through `ServiceLoader`; on the JVM it is the desktop's
`TheJvmDesktop`, a runtime-only dependency, and on a phone it will be
Android's. A core test that needs a platform's processes, pictures or
machine asks `PlatformUnderTest.current()` for them.

Every test fork leaves a GC log in `build/test-results/<suite>/jvm/`, and an
`hs_err` file if the JVM dies. Outside `heapExhaustionTests` it also leaves a
heap dump if it runs out of memory, so a dump there always means something:
tag a test `exhausts-the-heap` if it runs the heap out on purpose. The archive
copies the folder with the results, and `summary.txt` names any dump or crash
log it finds.

**The dev tools are a build of their own, `tools/`** (decision 109), and nothing
of JEBOL's build names them. `./gradlew publishJebol` writes what JEBOL gives out
into `build/jebol-repo`, and `./gradlew -p tools allTests` builds the tools from
that and runs their suites, so publish again after a change to JEBOL. `tools/dev`
is `jebol-dev.jar`, which carries the debugger and reloads an app while it is
written (decision 101), `tools/devtools` is `jebol-devtools`, the jar that writes,
runs and packages an app of one's own (decision 105), and a Gradle plugin over
the same code (decision 78), and `tools/devtools-app` is that jar's window, whose
REBOL is in `tools/devtools-app/app` (decision 106). Each has the first three
source sets, and `windowTests`. Their tests read no path of JEBOL's: what one
needs is a system property its build file sets, or a published fixture. Results
go to `tools/build/test-results`, and to `test-history/<timestamp>-tools/`.

**Android has a gate of its own, `./gradlew -p android androidTests`**, outside
`allTests` because it needs the Android SDK (`scripts/setup-machine.sh`
installs it, on Ubuntu or a Mac). It runs the core's `checkCoreForAndroid`
first, then boots two emulators with `android/emulator.sh`, a Pixel Tablet
on API 35 (1280 by 800 dp) and a Pixel 7 phone on API 37 (412 by 915 dp,
whose Chrome is new enough for the web build), and runs Android's three
suites: `androidUnitTests` (Android's adapters alone, package
`dev.jebol.android.unit`) and `androidFunctionalTests` (an interpreter on
ART, Rebol's suite included), each split across the emulators in shards,
then `androidEndToEndTests` (the installed app driven by UI Automator from
`android/endtoend`), sharded the same way. It shuts them down and archives the results into
`test-history/<timestamp>-android/`, one folder a suite; about an hour and a
quarter. `-Pemulators=N` sets how many (each holds about 3.6 GB; three leave
under 2 GB beside IntelliJ), `-Pclasses=a.B,c.D` runs only those classes, each
in the suite whose package it is in, which is how to try a fix on the device
in a couple of minutes, and
`-Pdevice=<serial>,<serial>` runs on the phones
plugged in over USB instead of starting emulators, sharded across them, the
end-to-end suite included. The tests that drive an app the dev tools packaged are
left out, and `packagedAppTests -PpackagedApp=its.apk` runs those alone; `run
--android` is tested by `./gradlew -p tools :devtools:androidPhoneTests
-Pphone=<serial>`, on a device that is already up. Run it at the close of every Android
stage and after any change to the core. `android/` is a build of its own that
takes the core through `includeBuild("..")`, and the root build takes
`android/` in -- so the IDE sees its modules -- when it finds an SDK in
`ANDROID_HOME`, `ANDROID_SDK_ROOT`, `android/local.properties`,
`~/Android/Sdk` or `~/Library/Android/sdk` (decision 73); IntelliJ needs
JetBrains' Android plugin to read them. A Mac gets its SDK from
`scripts/setup-machine.sh` too, and `scripts/check-android-build.sh` proves a
machine with one class on one emulator. The app on a phone of one's own is
`scripts/android-on-my-phone.sh` (decision 75). A test that cannot run on a
device says so with `@RunsOn`, below, and Rebol's suite entries a device
withholds are in `WhereRebolsSuiteEntriesRun`, each with why.

**Where a test runs is said one way: `@RunsOn` on the test.**
`@RunsOn(value = {DESKTOP_LINUX, DESKTOP_MAC}, because = "...")` names the
targets that run it, from `TestTarget`: `DESKTOP_LINUX`, `DESKTOP_MAC`,
`DESKTOP_WINDOWS`, `WEB_LINUX`, `WEB_MAC`, `WEB_WINDOWS`, `ANDROID`, `IOS`. A test with none runs wherever its
source set runs. It goes on a class, a nested class or a method, and the
innermost wins; `because` is required. A test for another target is left
out of the run before it starts, by `RunsOnFilter`, so it is not reported
as skipped. Each run names its target: the build sets `jebol.target`
(`WEB_<system>` for `web/`, `DESKTOP_<system>` for everything else), and the
test APK carries `ANDROID`; a run naming none, or another system's, is
refused. They live in `test-targets/`, a jar with nothing of JEBOL's in it,
which the core's test fixtures and Android's end-to-end APK both carry.

**What a device must have is `requires`, typed.**
`@RunsOn(value = ANDROID, requires = Needs.CHROME_WITH_EXNREF, because = "...")`
names a `Needs` constant, which carries its own reason, and the platform's
`RequirementCheck` answers it (on a device, `WhatThisDeviceHas`). A device that
falls short leaves the test out, saying what it needs and what it has; a run
given `-PrequirementsMustBeMet=true`, as CI's is, stops instead. A requirement
nothing answers stops the run.

**A test that runs on several systems and expects each one's own answer says
so with `expected(...)`**, never with a branch:
`assertThat(pid).isEqualTo(expected(on(DESKTOP_WINDOWS, "4"), elsewhere("1")))`.
It picks the answer for this run's target, and fails if no answer covers it or
a target is given two.

Never use `@EnabledOnOs`, `@DisabledOnOs`, `@EnabledIf`, any `assume…`, a
branch on the system (`File.separatorChar ==`, `os.name`, `Build.HARDWARE`) in
a test, or a list in a file: `WhereATestRunsIsSaidOneWayTest` fails on any of
them. A check of the repository itself runs on `DESKTOP_LINUX` alone.

A fourth source set, `src/networkTest`, holds the assertions that name sites on
the internet: `./gradlew networkTests` runs the twelve in
`needs-the-network.txt` against `SitesTheSuiteReads`, a server on this machine
that answers for those sites. No test asks a real site. It is not part of
`allTests`. The
default suite does not run those steps at all rather than skipping the
assertions conditionally.

Where a test lives says what it is: put a new one in the project and the
source set that match. Helpers and every resource the suites share are in the
core's `src/testFixtures`; the browser fixtures every page test drives
(`AnOperatorAtThePage`, `PageBrowsers`, `ShippedRunner`) are `web/`'s
`src/testFixtures`, and the desktop's own (`TheJvmDesktop`, `TheCarriedFace`)
are `desktop/`'s.
`./gradlew test` and `./gradlew check` both run `allTests`, so no name runs
less than it sounds like.

Every `allTests` run, failing ones included, ends with `archiveTestResults`,
which copies the three suites' result XML into `test-history/<timestamp>/`
with a `summary.txt`: the commit, each suite's counts and wall time, and the
time from the first test class starting to the last finishing. Compare runs
there rather than against `build/test-results`, which the next run overwrites.
The gate's wall time varies by tens of seconds between runs, so one run each
side does not measure a change.

The end-to-end suite runs classes in `@Order`, unannotated last: the longest
classes carry `@Order(1)`, `@Order(2)` so they start first in their test
process rather than holding the run open at the end. Give a new class that
takes most of a minute an `@Order` too; `test-history/` shows which those are.

`endToEndTests` needs Chrome and Firefox installed, and Selenium fetches both
browser drivers the first time it runs. After that `PageBrowsers` starts a
browser with the driver that is here, without asking the internet. Selenium
fetches one again only when there is none, which is seen to before the first
test's time limit starts, or when the browser refuses it because it has been
updated since.

**Firefox must be Mozilla's own build, not the snap Ubuntu installs by
default.** On Ubuntu `/usr/bin/firefox` is a shell script that launches the
snap, and the Firefox driver refuses it ("binary is not a Firefox
executable"), so no Firefox test starts. Pointing the driver past the script
at the snap's real binary does not rescue it: the snap has a private `/tmp`,
so the file choosers cannot see the files a test offers and the downloads a
test waits for never arrive. Remove the snap (`sudo snap remove firefox`) and
install Firefox from Mozilla's apt repository at packages.mozilla.org, pinned
above Ubuntu's archive -- Ubuntu's `firefox` package is a placeholder that
reinstalls the snap. Pin Ubuntu's `firefox*` at -1 as well
(`/etc/apt/preferences.d/no-ubuntu-firefox`, which `scripts/setup-machine.sh`
writes): unattended-upgrades only installs from origins it allows, so it ignores the
Mozilla pin and installs the placeholder, whose epoch makes it look newer. It did
this twice in November 2026. `file -L $(command -v firefox)` should say ELF, not
shell script. Removing the snap also removes its `geckodriver`, and Selenium
fetches a matching one itself.

A machine that keeps its snap -- a desktop someone else uses -- can run the
Firefox tests on a Mozilla Firefox unpacked anywhere else, named in
`JEBOL_FIREFOX`: `PageBrowsers` starts that binary. Putting it first on the
PATH is not enough, because Selenium Manager looks for Firefox in fixed places
and not on the PATH.

The page's services -- navigation, the
dialogs, the clipboard, pictures, MIDI, POST and the console's line -- are driven
in Chrome, and in Firefox only where the two browsers really differ: leaving the
page and coming back to it, the colour and file choosers, BROWSE's popups,
decoding and encoding pictures, and the clipboard. Where the behaviour is JEBOL's
own -- its form, its addresses, its history -- a Firefox run tests the same
JavaScript twice and costs a browser start, so it is not added.

**A browser is started once per suite, never per class or per test.** A page
test class is `@ExtendWith(TheSuitesPageBrowsers.class)` and takes a
`PageBrowsers` in its constructor; that one object lives in JUnit's root store,
so every class in a test process shares it and JUnit quits the browsers when
the run ends. It starts one browser per configuration (the browser, whether
popups are blocked, whether leave prompts are watched), only when a test first
asks, maximises it, and replaces one that has died. Nothing else in the suite
starts a browser: a test that drives the page itself takes `operator.browser()`
from an `AnOperatorAtThePage` opened on its own server. A test reads the
window's size from the page (`window.innerWidth`) rather than assuming one, and
a test that resizes the window has it maximised again on close. Gradle runs end-to-end tests in several
processes, and each starts its own -- except on a Mac, where macOS coalesces a
second launch of `Firefox.app` into the first, so `:web:endToEndTests` runs a
single fork there (`browsersCollideOn` in `buildSrc`, docs/project/build/on-a-mac.html). Each test works in a fresh WebDriver BiDi
user context, which `AnOperatorAtThePage` removes on close, even when opening
failed partway: its tabs, storage, cookies, permissions and history go with it,
and the shared downloads folder is emptied. A browser serves one test at a
time. `ABrowserSharedByTheSuiteStartsEachTestCleanEndToEndTest` proves the next
test finds none of what the last left -- keep it passing, and keep any new
per-test state inside the user context or torn down beside it. Never close a
`PageBrowsers` from a test class. Firefox runs with its own testing preferences
for the clipboard and for Web MIDI's test devices, set in `PageBrowsers`. Its TLS and http checks put the command line to servers
it spins itself up: a local server whose chain the test root vouches for is
read, and local servers that are self-signed, expired, wrongly named or chained
to a stranger are refused. It builds the core for the web
with TeaVM, drives a real Chrome through WebDriver, compares the same paint list
rendered in Java2D and in the browser pixel for pixel, and puts the command
line's TLS to hosts a browser trusts and hosts it refuses. Run it after any
change to the core, to `PaintList`, to either renderer, to the page, to
`prot-tls.reb`, the certificate natives or `JavaCertificateAuthority`.

Two files name hosts on the internet: `thru-cache-test.r3` (github and httpbin)
and `module-test.r3` (one github import). Their twelve assertions run in
`./gradlew networkTests`, not in `allTests`; `needs-the-network.txt` lists them
and decision 46 says why. The command line trusts the machine's
authorities, and the borrowed DER/CRT codecs decode the GeneralizedTime
validity certificates a TLS inspector presents. `--cafile file.pem` adds
authorities to the machine's. A script may be given by https url and runs
through the same path as a file; `sys-start.reb` is edited for that, and
`mezz/CHANGES.md` lists the edit beside the other borrowed-file changes.
`mezz/ORDER.txt` is the load order alone.

The functional tests take about five minutes, and their floor is
`Interpreter.create()`: about 23ms warm, 29ms with every optional part. Ask `scripts/timing.py boot` for the current
boot figures, `scripts/timing.py speed` for the interpreter's own speed against
a real 3.22.5, and `docs/project/standing.html` for both. It used to be 86ms and twenty-two
minutes, and where that went is worth knowing before trying to speed anything
else up -- reading Rebol's library was most of it, and `LibrarySource` now
reads each file once for the whole process and hands out a copy. Where the
remaining time goes, and what is slow in the interpreter itself, is decisions
22, 37 and 38.

Do not `rm -rf build/test-results` to force a re-run -- it makes Gradle fail with
`NoSuchFileException` on its own binary results directory. Use `./gradlew
cleanFunctionalTests` (or `cleanUnitTests`, `cleanEndToEndTests`) instead.

Selenium is a test dependency and nothing else. **Neither shipped jar,
`jebol-core` or `jebol-full`, has dependencies and this does not change that** --
about 3,930 KB and 4,840 KB (decision 100). In the full one
1,055 KB, before compression, is the two carried fonts, 228 KB the borrowed REBOL library, and about 190 KB
Brotli's static dictionary and the three tables that index it, all carried in
the source because the domain may not read a file. The dictionary is
`optional/brotli`'s, which `jebol-full` merges and `jebol-core` leaves out
(decision 74). The size is in `docs/project/standing.html` too and that is the copy to
correct when it moves.

## Code comments: never. Javadoc: only on the contract

**Never write a code comment. Make the variable, method and type names carry the
explanation instead.** This is absolute and it supersedes the global rule's
allowance for short "why" comments: the itch to write one is the signal to
extract a method, rename a variable, or introduce a named constant whose name
says what the comment would have said. What cannot be said in a name goes in the
design notes (`docs/project/`), not beside the code.

**Javadoc is the same itch wearing a jacket, and the same rule applies to it with
one exception.** The exception is a contract a caller outside the package reaches
for: a public type, a public or protected member of one, an interface, an enum.
There the documentation is the contract and a name cannot carry it.

**An `@Override` is not that exception.** The contract lives on the interface or
the superclass, and the implementation restating it puts the same promise in two
places that can drift apart. A javadoc on an override earns its place only where
the implementation genuinely promises something the contract does not, and then
it says the difference and nothing else.

Everything else goes, and there are only three kinds:

- **Naming the thing again in a sentence.** Delete it. The name already said it.
- **Explaining a step inside the body.** Extract that step into a method whose
  name is the sentence, and the javadoc disappears with it.
- **Carrying a fact about the C.** That one is real and still does not belong
  beside the code. It belongs in `spec/` under the rule it is evidence for, or
  in `docs/project/findings/` where no rule owns it -- a reader who needs to
  know why `Form_Hex_Pad` pads from the left is not reading a private helper to
  find out.

**One more thing may stay, and only in `src/main`: a one-line signpost where
tidying the code would break it.** `BrotliDictionaryMatches` keeps the C's shape and indentation on
purpose, and `BrotliLog2` computes a logarithm the long way for a measured
reason. A line saying "see `docs/project/ports/brotli.html`, and do not tidy this" is not
restating a name -- it is the only thing standing between the file and a
well-meant cleanup. Nothing longer, and only where the danger is real.

**Tests carry no comment and no javadoc at all, class level included.** The
`@DisplayName` beside each test says what it asserts, and the class name says
what the file is about; a paragraph above either one is the same sentence a
third time. This rule once carved out the class doc on a `*FromTheSourceTest`
on the grounds that it named the C function each expectation was read from --
and that carve-out kept three hundred and sixty essays in the test tree. The
evidence is worth having and it belongs in `docs/project/`, where the next reader looks
for it, rather than above a class they have to open the file to find.

## Documents: HTML, in the folder of their subject

**Every document in `docs/` is an HTML page; there is no Markdown there.**
`docs/index.html` is the front page. The guide for people who use JEBOL is in
`start/`, `language/`, `apps/`, `debugging/`, `java/`, `builds/` and
`extensions/`, and a distribution carries it. What is for people who change
JEBOL is in `docs/project/`: the porting guide and where JEBOL stands, then
`build/`, `specs/`, `decisions/`, `findings/`, `platforms/` and `ports/`.

- **The guide is for people who use JEBOL,** and nearly everyone who looks at
  JEBOL is one. The README and the guide do not link to `docs/project/`, which is
  for those who change it, and do not send a reader to build JEBOL from source to
  get started.
- **A new page is a copy of the frame of the page beside it,** with its own
  `<main>`, and a line in `docs/assets/guide-menu.js` or `project-menu.js`,
  where the order of the menu is the order to read in.
- **A decision or a finding goes in the page of its subject,** under the next
  free number, as `<h2 id="decision-105">105. …</h2>`, and in the list of that
  folder's `index.html`. Numbers never change.
- **The look is Material 3:** the colours are roles in `material.css`, and
  `pages.css` uses only those.

`TheDocumentsAreHtmlInOrderTest` checks the links, the menus and the lists.
Only `README.md`, this file, `goals.md`, `nice-to-have.md` and the READMEs
beside what they describe are Markdown.

## Goals and decisions stay in their own files

**What is to be done is in `goals.md`; what can wait is in `nice-to-have.md`,
and nothing there is started unless the owner asks for it.** A piece of work
moves to `goals.md` before it is begun. The two share one set of numbers.

**Nothing outside those two, `docs/`, `README.md` and this file names a goal
or a decision.** No
"goal 3", "decision 78", "stage 2" or "2e" in code, comments, build files,
scripts, specs, carried REBOL files, test fixtures or their READMEs.

A goal is deleted when it is done, and its stage numbers with it, so every
mention of one left elsewhere becomes a dangling pointer. A decision number
is not a reason either: the file should say what it does and why in its own
words, or say nothing.

`goals.md`, `nice-to-have.md` and `docs/project/decisions/` may point at each other, and the other
notes in `docs/`, `README.md` and this file may point at a decision. Nothing
else may. A test's display name and its `@RunsOn` reason are code too.

## Writing tests that carry REBOL source

**Use a text block, always - one-liners included.** A backslash-escaped quote
(`\"`) must not appear in REBOL source inside a Java test. REBOL source inside a
Java string literal needs its quotes, braces and carets escaped, the escaping is
too confusing to read, and it has hidden real defects here more than once: two
wrong expectations in the file-literal work came from miscounting carets through
`\\`. Where a text block is heavy - a varargs list of short session lines - write
the REBOL string with braces (`{...}`) inside an ordinary Java string instead, so
nothing needs escaping either way.

```java
assertThat(errorIdFromLoading("""
        {%a^^b}""")).isEqualTo("invalid");
```

The text block still escapes a `"` at the very end of the block, so prefer braces
for REBOL strings where the source allows it -- `{...}` reads as itself.

## Java strings: text blocks, and never an escaped closing quote

**Use a text block for anything with a quote in it, and never write `\"""`.**
The rule above is about REBOL; this one is about every Java string in the
project, test or production.

A text block whose last character is a `"` has to escape it, and the result --
`fill\"""` -- is the single most misread piece of punctuation in the language.
It is three quotes closing the block, one quote of content, and a backslash,
and nobody reads it correctly at a glance. If a block would end with a quote,
change the block rather than escape it: put a trailing comma or newline inside
it, or move the final quote into the assertion.

Where a string is short and interleaved with expressions, a text block does not
help, and the answer is not a pile of `\"` either -- it is a name. Building
JSON as `"\"kind\":\"" + kind + "\""` is punctuation pretending to be code;
extract a `field(name, value)` and the escaping disappears along with the
question of whether it is right.

```java
// no
assertThat(json).contains("\"kind\":\"fill\"");

// yes -- the block ends on a comma, so nothing is escaped
assertThat(json).contains("""
        "kind":"fill",""");
```
