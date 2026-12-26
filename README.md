# JEBOL

REBOL 3 on the JVM.

**[Read the guide](https://bobhoskinsbrother.github.io/JEBOL/)**: the language, running scripts, apps on
every platform, servers, embedding in Java, and the extensions. Its source is
[`docs/index.html`](docs/index.html). **[The REBOL language](https://bobhoskinsbrother.github.io/JEBOL/language/index.html)**
teaches the language and lists where JEBOL differs from Oldes' Rebol, and
**[Jars and builds](https://bobhoskinsbrother.github.io/JEBOL/builds/index.html)** says what each
of the two jars contains, and how to add an extension to either.

REBOL was created by Carl Sassenrath. JEBOL is a port of
[Oldes' Rebol3](https://github.com/Oldes/Rebol3), version 3.22.5, to Java.

## Why port to the JVM?

To run REBOL in an ordinary web production environment, and to get the
operational benefits of the JVM while doing it: a jar on any JDK, deployed
down the pipeline that already exists, watched with the tools the operations
team already has, in the containers everything else already runs in.

It is an incredibly easy language to design dialects with. The idea is to have
a lightweight translation from an Allium spec to a dialect.

**Interoperability is the point.** REBOL with Java's Postgres jar files, and not
having to re-implement everything every time: make good use of the massive JVM
ecosystem.

Oldes' branch rather than REBOL 2 or R3-Alpha, as it is the version with the
most surviving reference material, and it is still active, so there is a
running binary to check answers against.

## What is ported, and what is copied?

The two are kept apart on purpose, and the split is the whole design.

**The C is ported.** Everything in `src/core/*.c` (the evaluator, the reader,
the series operations, the natives, PARSE, the binary dialect, the checksums)
is rewritten in Java against the C as the authority.

**The REBOL is copied.** Everything in `src/mezz/*.reb` is loaded and run as it
stands, from a vendored copy under `src/main/resources/org/jebol/mezz/`:
Rebol's own library, `join`, `collect`, `split`, the codecs, the port schemes,
`sys-load`. `CHANGES.md` there lists the few edits.

**The declarations are copied too.** `actions.reb`, `natives.reb` and the
specs Rebol's build collects out of comments in the C say what every built-in
takes, in what order, with what documentation. SPEC-OF and WORDS-OF read them
rather than rebuilding an answer from JEBOL's own registry. `errors.reb` is
there on the same footing.

## How it is checked

**Rebol's own test suite is the measure.** Every file from `src/tests/units/`
that Rebol's own runner runs is vendored (the few left out are named in
`not-vendored.txt`), and every assertion in them is run.

Beside it, and outliving it:

- **A corpus**: published REBOL examples with their published results, and
  complete real programs that must load and survive a round trip through MOLD.
- **JEBOL's own tests** for every behaviour fixed because of a suite assertion.
  They build an interpreter and read no `.r3` file. The suite is scaffolding
  and will be deleted when it goes green; these are what lasts.
- **`./r3-head`, a real Rebol 3.22.5 compiled from the C**, the reference for
  every answer. Where the suite and the C disagree, the C wins.
- **The measures**, which are run rather than remembered:
  `scripts/c-parity.py` compares declarations, `scripts/runtime-parity.py`
  asks two running interpreters the same questions, `scripts/error-parity.py`
  asks whether every error id can be raised, `scripts/sweep.py` diffs one suite
  file against a real Rebol, and `scripts/timing.py` reports boots and speed.

The counts, the jar's size and what each measure last said are in
[Where the port stands](https://bobhoskinsbrother.github.io/JEBOL/project/standing.html)
(`docs/project/standing.html`) and nowhere else.

## Where it has got to

Rebol's own suite passes. The assertions that do not are a real 3.22.5's
failures too, listed in `fails-on-rebol-too.txt`, each with the `r3-head`
session that settled it.

So what remains is what the suite cannot see: two running interpreters asked
the same question, the C read for a line nobody has reached, the reference
instrumented and watched. The rule above the rest is that agreeing with the C
comes before improving on it: a place where JEBOL answers something a real
3.22.5 does not is a defect.

[`goals.md`](goals.md) holds the work that is to be done next, which today is
none, and [`nice-to-have.md`](nice-to-have.md) the pieces that can wait.
The [porting guide](https://bobhoskinsbrother.github.io/JEBOL/project/porting-guide.html)
is the working method.

## Layout

```
spec/            Allium specifications, checked by the same build as the code
src/main/java/org/jebol/      the core, which every platform carries
  domain/value   the value model: datatypes, series storage, contexts, MOLD
  domain/read    the reader
  domain/eval    the evaluator, the natives, the dialects, the ports
  domain/parse   PARSE, over blocks and over strings
  domain/render  the surface: one walk of the gob tree, calls an adapter draws
  domain/host    the ports a host implements: screen, files, network, digests
  application    Interpreter: one instance, one thread, owns its values
  adapter/host   the adapters every platform shares: files, sockets, TLS, tasks
src/main/resources/org/jebol/mezz/
                 Rebol's own library, vendored and run unchanged
desktop/         the command line, the desktop's window, and what ships
web/             the browser's program, its page and its service worker
android/         the Android runtime and app, a build of its own
ios/             the iOS runtime and app, experimental: Java compiled to C by TeaVM
debugger/        the debugger, and the protocol editors speak to it
publishing/      what JEBOL gives out, written to build/jebol-repo
extensions/      the extension jars: SQLite, Postgres and R3's own
optional/        what only R3's Bulk product has, which the core leaves out
test-targets/    where a test runs, said with @RunsOn
examples/        apps: the 2010 R3 GUI demo, an app of one's own
tools/           the tools for writing apps, a build of its own that uses what JEBOL publishes
  dev            jebol-dev.jar, which runs an app and reloads it as it is written
  devtools       jebol-devtools, the jar that writes, runs and packages an app, and a Gradle plugin that does too
  devtools-app   the dev tools' window, an app written in REBOL, with the debugger in it
  editors        what IntelliJ and VS Code need to debug REBOL, and its colours
corpus/          published REBOL examples with their published results
rebol3-source/   a checked-in copy of Oldes/Rebol3, the authority
src/unitTest/       tests that never build an interpreter
src/functionalTest/ tests that build an interpreter and run REBOL through it
src/endToEndTest/   tests that drive a real interface and real servers
src/networkTest/    the suite assertions that name internet sites
src/testFixtures/   what the suites share, Rebol's own test files included
scripts/         the measures, and the machine setup
docs/            the guide, decisions, where the port stands, findings
goals.md         what is to be done
nice-to-have.md  what can wait
```

The dependency rule points inward and is enforced by `DependencyRuleTest`: the
domain knows nothing of the application or the adapters, and touches no
`java.io`, `java.nio.file` or `java.net`.

**Editors.** `tools/editors/` holds what IntelliJ and VS Code need to debug
REBOL ([the guide's page](https://bobhoskinsbrother.github.io/JEBOL/debugging/index.html) says how), and REBOL's colours,
`Rebol.tmbundle`. In IntelliJ: Settings → Editor → TextMate Bundles, `+`, and
point it at the folder. The VS Code extension carries them:
`./gradlew -p tools vsCodeExtension` makes it, in `tools/build/editors/`.

## Building

A JDK to run Gradle, and nothing else for the jar: the build downloads the two
Javas it uses, 21 and 25 (decisions 76 and 78). Running JEBOL needs Java 25 or
later.

```
./gradlew jar              # build/libs/jebol-core-3.22.5.jar and jebol-full-3.22.5.jar
./gradlew run              # the console, from source
./gradlew publishJebol     # what JEBOL gives out, in build/jebol-repo, which the tools are built from
./gradlew -p tools distZip # tools/build/distributions/jebol-tools-3.22.5.zip: JEBOL and the tools for writing apps
./gradlew -p tools allTests         # the tools' suites, their windows included
./gradlew allTests         # the spec check, then every suite of every project
./gradlew unitTests        # tests that never build an interpreter
./gradlew functionalTests  # tests that run REBOL through an interpreter
./gradlew endToEndTests    # the command line, a real browser, local servers
./gradlew networkTests     # the suite assertions that name internet sites
./gradlew -p android androidTests   # Android's suites, on emulators
./gradlew -p ios nativeSuite        # native C against the JVM, on Linux or macOS
./gradlew -p ios simulatorSuite     # the same in a temporary iOS simulator, on a Mac
./gradlew -p ios nativeRuntimeTests # collector, mailbox and real interpreter bridge checks
./gradlew -p ios simulatorRuntimeTests # those checks alone in an iOS simulator
./gradlew -p ios simulatorAppTests  # the Swift bridge and installed app, on a Mac
./gradlew -p ios iosTests           # every iOS suite, on a Mac
./gradlew -p ios showInSimulator    # JEBOL, in a simulator left open
```

`allTests` needs a screen, since its last tests open real windows, and three more
things, each of which names itself when it is missing:

| What | Wanted by | Where it comes from |
| --- | --- | --- |
| `allium` | `checkSpec`, which validates `spec/` | `cargo install allium-cli --version 3.6.1 --locked`, the version `scripts/allium-version` pins |
| Chrome and Firefox | `endToEndTests` | installed as applications; on Ubuntu, Firefox must be Mozilla's build, not the snap (`CLAUDE.md` says why) |
| Docker, answering `docker version` | the Postgres extension's tests, on Linux, Mac and Windows | on Ubuntu, `docker.io` from apt, running without root; elsewhere any Docker that runs Linux containers |

`scripts/setup-machine.sh` sets up a machine for all of it, the Android SDK
included. Every run archives its results in `test-history/`.

## Reading further

- [`goals.md`](goals.md): what is to be done, in order; start here to pick something up
- [`nice-to-have.md`](nice-to-have.md): what would be good to have and can wait
- [The guide](https://bobhoskinsbrother.github.io/JEBOL/): using JEBOL, with
  [security](https://bobhoskinsbrother.github.io/JEBOL/start/security.html) and
  [writing an extension](https://bobhoskinsbrother.github.io/JEBOL/java/writing-an-extension.html)
- [Working on JEBOL](https://bobhoskinsbrother.github.io/JEBOL/project/index.html): changing JEBOL
  - [Porting from Rebol](https://bobhoskinsbrother.github.io/JEBOL/project/porting-guide.html): how to port a function, and what the authorities are
  - [Where the port stands](https://bobhoskinsbrother.github.io/JEBOL/project/standing.html): the counts and measures, and where JEBOL differs from a real 3.22.5 on purpose
  - [Decisions](https://bobhoskinsbrother.github.io/JEBOL/project/decisions/index.html): what has been decided, and why
  - [What reading Rebol turned up](https://bobhoskinsbrother.github.io/JEBOL/project/findings/index.html): how Rebol behaves where nothing says so
  - [The web](https://bobhoskinsbrother.github.io/JEBOL/project/platforms/web.html), [Android](https://bobhoskinsbrother.github.io/JEBOL/project/platforms/android.html) and [iOS](https://bobhoskinsbrother.github.io/JEBOL/project/platforms/ios.html): how those ports are put together

The pages are in `docs/`, and open in a browser from there too.
