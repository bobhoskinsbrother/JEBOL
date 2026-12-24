# The build: why it is set the way it is

The Gradle files, the scripts and JEBOL's own boot REBOL carry no comments.
What one would have explained is here, by file.

## src/main/resources/org/jebol/prelude.reb

The half of the library JEBOL writes in REBOL: a function belongs here when it
can be said in REBOL, and in Java only when it needs what the language cannot
say. Rebol splits its own library the same way, two thirds of it REBOL.

- **REJOIN does not REDUCE.** AJOIN reduces what it is given, and reducing
  twice evaluates the first pass's results: `rejoin [first colors]` gave the
  word RED and then looked RED up.
- **NEGATIVE? and POSITIVE? are natives,** because R3 refuses to compare a pair
  with a number, so asking it of a pair needs each half.
- **MAP-EACH is a native,** because it binds the caller's block to the word it
  walks with, which REBOL cannot say without BIND.
- **The -of family and TO-BLOCK and its kin** are written in the shape Rebol's
  own `base-defs.reb` generates, so the day that file loads it replaces them
  rather than colliding with them.
- **JOIN keeps the datatype of what it joins onto,** so a file joined with a
  string is a file; onto something that is not a series it falls back to a
  string.
- **COLLECT's KEEP is a local,** declared because the prelude only gives a slot
  to words assigned at its top level.
- **CLOSURE is FUNC, and that is a known defect.** JEBOL's FUNC keeps a frame
  that outlives the call, which makes CLOSURE right and FUNC wrong: R3 raises
  not-defined for `f: func [x] [does [x]] g: f 1 g`, and JEBOL answers 1. CLOS
  follows from the same.
- **The TO-X family is generated from the datatype catalogue,** so a new
  datatype cannot arrive with the family half updated. Left out: the datatypes
  that hold one value (END, UNSET, NONE), those that belong to the interpreter,
  and JAVA-OBJECT!. Each name is bound with BIND/NEW before it is set, since a
  word made with TO WORD! is unbound.
- **ALL-OF and ANY-OF build the test into the loop body as a paren,** as
  Rebol's own do. DO would evaluate the caller's block where it was written,
  where the loop's word is not the word the test sees.
- **WRAP binds into a fresh object,** so `wrap [x: 2]` leaves any outer x
  alone. FUNCO copies neither spec nor body, which is why only booting should
  use it.
- **SUFFIX?** looks for the last dot after the last slash: `%a.b/c` has none.
- **SPLIT-PATH:** a path made only of slashes and dots is a directory with no
  name, so `%/` splits into `[%/ %""]` and `%../` into `[%../ %""]`.
- **CLEAN-PATH** walks the parts where Rebol parses the path backwards. A double
  dot with nothing above it is dropped: `%../a` cleans to `%a`.
- **`system/standard/enum`** is the one field `sysobj.reb` leaves for later
  ("is defined later in %mezz-func.r file"): it carries two functions, so it
  cannot be data in a declaration. ENUM gives a name with no value the one
  after the last, counting from zero.

## src/main/resources/org/jebol/boot/schemes.reb

- **`sys/init-schemes` registers the schemes,** as Rebol's own
  `sys-ports.reb` declares them: thirteen, with their specs, init functions and
  awake handlers. Five used to be declared again in boot files beside this one,
  which is how CALLBACK, CLIPBOARD, SERIAL and UDP came to be declared and
  registered nowhere.
- **Registering a name is not claiming a device.** No declaration carries an
  actor (Rebol's are in the C, JEBOL's in Java, dispatched by scheme name), so
  a name with nothing behind it opens to a refusal that says which device is
  missing, as Rebol does on a build with no clipboard compiled in.
- **INIT-SCHEMES also opens the standard ports** on its last four lines, INPUT
  and CALLBACK included, and wires DECODE-URL on its first.
- **It runs before the first borrowed file that registers a scheme of its
  own.** `system/schemes` is a block until INIT-SCHEMES makes it an object, and
  MAKE-SCHEME against the block leaves an entry the last line of INIT-SCHEMES
  cannot read back.
- **BUNDLED, NOTIFICATION, LOCATION and CAMERA are JEBOL's own.** BUNDLED reads
  a module out of the build where Rebol fetches one over the wire. The other
  three's events reach the port's own awake, and the scheme's answers true for
  a script that sets none. LOCATION's and CAMERA's READ wait as long as
  `spec/timeout`, as the network schemes do; CAMERA's `size` and `rate` ask for
  the camera's nearest mode.

## src/main/resources/org/jebol/boot/system-object.reb

- **The system object is made from Rebol's own `sysobj.reb`.** The interpreter
  once wrote the field names out by hand, in Java and again in the prelude, and
  the two copies drifted. What the declaration cannot know is carried over from
  the object reported before this runs: the datatypes, the functions, the
  ciphers and checksums it can really perform, and the machine's directories.
- **`the-declaration` is bound to a context of its own** below the library,
  because the declaration's set-words (DATE, TYPE, SIZE, TEXT, ERROR) are also
  library functions, and binding it to the library would overwrite them.
- **`system/modules` is the build's own table.** The declaration offers
  fourteen compiled extensions as addresses of shared libraries to download,
  and nothing here can load one.
- **USER is not copied:** the user context is published into whichever system
  object is current, again once this one exists.
- **`system/state` is kept,** since the interpreter writes into it while it
  runs; the declaration supplies only its note.

## build.gradle.kts

- **The core is Java 21,** since Android's ART and TeaVM both stop there; the
  desktop and the tests' launcher are 25. **Before raising it:** ArchUnit 1.4.1
  carries an ASM that stops at class file 69, so a Java 26 compiles a test tree
  that `ClassFileImporter` reads as empty, and every architecture rule passes
  saying nothing. `EveryPropertyIsActuallyRunTest`'s guards caught it once.
- **The core's tests find their platform through `ServiceLoader`,** as a
  `PlatformUnderTest`: the desktop's on the JVM, Android's on a phone.
- **The fixtures carry a list of their own files,** written from the files
  themselves, because a Java resource folder cannot be listed inside a jar or
  an APK. `CarriedFixtures` reads it on the JVM and on ART alike.
- **`allTests` spends the machine's cores one stage at a time** (every unit
  suite, then every functional suite, then every end-to-end suite, then the
  window), because the functional tests' five-second bounds do not survive
  sharing them.
- **`checkCoreForAndroid`** checks the core and the debugger against Android 13's API 33
  `android.jar`, allowing the calls D8 rewrites. javac cannot compile against `android.jar` as the
  platform past level 8, so `scripts/AndroidApiGaps.java` reads the core's jar and
  the debugger's classes and writes what it finds to `scripts/android-api-gaps.txt`. It needs the SDK,
  so it is not part of `allTests`.

## desktop/build.gradle.kts

- **Each of the two jars is a whole installation:** `java -jar` runs the console,
  with no launcher script, no dependencies and nothing to unpack.
  `jebol-core-3.22.5.jar` and `jebol-full-3.22.5.jar` are written to the root's
  `build/libs`, where every script and page that names them looks (decision 100).
  The interpreter alone, which Android, iOS and the web are built from, is
  `jebol-interpreter-3.22.5.jar` there.
- **`jebol-full` merges every optional part.** None is on the desktop's own
  classpath, so a core test running on the desktop's platform never sees them.
  Each part names its provider in the same services files, and the jar carries
  one merged copy.
- **Neither jar has an extension in it.** Their manifests name the twelve
  extensions' jars, both beside the jar and in a folder of the extension's name,
  and Java passes over a name with no file.
- **The first class a launch loads is built for Java 8,** so a Java too old for
  JEBOL is told so in words rather than by a class file version error
  (`spec/repl.allium`).
- **The window suite runs on its own.** Every other suite runs headless, and a
  JVM decides that once, when AWT starts. A test tagged `opens-a-real-window`
  runs in one fork with the toolkit switched on, and fails on a machine with no
  display rather than skipping.

## buildSrc/src/main/kotlin/jebol-suites.gradle.kts

- **`unitTests` gets a 1 GB heap.** Gradle's default of 512 MB is what
  `ZstdCompressionFromTheSourceTest`'s level 22 streams need on their own, so
  sharing a fork ran it out of heap.
- **`-Dparity.write=true`** on `functionalTests` repaints the Java2D references
  a device's pictures are compared with, instead of checking them.
- **`endToEndTests` is bounded by memory, not processors.** Each process holds
  a browser for every configuration its classes touch, and a Chrome with its
  renderers is hundreds of megabytes. A fork for every processor put swap at
  its ceiling, and Chrome took a SIGSEGV mid-run. Four GiB a fork leaves memory
  to spare. The memory counted is what is available when the stage starts, not
  the machine's total: the IDE and Gradle's daemon hold six or seven gigabytes,
  and forks sized on the total sent a machine two gigabytes into swap, where
  one shipped jar took more than twenty seconds to print its first prompt.
- **`networkTests` is out of `allTests`.** A suite that runs everywhere can only
  run assertions that reach the internet where the network answers, and a run
  that reached out would measure the machine rather than JEBOL. What belongs to
  it is listed in `src/testFixtures/resources/rebol-suite/needs-the-network.txt`.

## buildSrc/src/main/kotlin/JebolTests.kt

- **A subproject's suites carry its name first** (`desktopUnitTests`), so
  `test-history/` can tell them from the core's, which keep their old names.
- **The web suite runs one fork on a Mac.** macOS treats a `.app` bundle as a
  single instance: a second launch of `/Applications/Firefox.app`, even with its
  own profile and `-no-remote`, is coalesced into the first, so two browser
  forks collide and all but the first die as the session is created.
  `docs/on-a-mac.md` records the reproduction.
- **Every suite's working folder is the repository's root,** wherever its
  project is.
- **The test thread's stack is pinned to 2 MB.** HotSpot's default depends on the
  architecture: 1 MB on x86_64, 2 MB on arm64. `call-frames.r3` records a real
  3.22.5 answering `dp 500`, which needs about 850 KB, so under JUnit's own
  frames it fits on an arm64 Mac and overflows on x86_64. The larger default
  makes every machine answer the same.

## buildSrc/src/main/kotlin/TestForkMemory.kt

- **A stage that asks for at least `fewest` forks gets them** even when memory
  affords fewer: two end-to-end forks on a machine with room for one ran the
  stage, where `coerceIn(fewest, wanted)` refused it outright. They wait until
  nothing else runs.
- **A task waits for memory for as long as it takes.** It once gave up after
  five minutes and started anyway. On a machine short of memory a dozen gave up
  in the same second, the machine went into swap, and a test that waits half a
  minute for a debugger failed. The rules are in `ForkClaims.kt`.
- **Small tasks leave the room a larger waiting one needs.** Otherwise they take
  each gigabyte as it comes free, and the core's suite, which needs the most,
  runs in one fork for eighteen minutes instead of five forks for seven.
- **A waiting task gives its worker slot back.** Each test process needs a slot
  too, so waiting tasks that kept theirs left a large suite fewer processes than
  it had been given.

## buildSrc/src/main/kotlin/VerifiedDownload.kt

- **A download gives up after 30 seconds of silence and is tried three times.**
  With no limit, a connection to sqlite.org that went quiet held a Windows
  build for half an hour, until it was stopped by hand.
- **SQLite's archive is kept in the Gradle user home,** so a fresh checkout does
  not fetch it again. Its digest is checked each time it is used.

## buildSrc/src/main/kotlin/FixtureIndex.kt

- **Each project writes a `jebol-fixtures.txt`,** which `CarriedFixtures` reads
  to know what a project's fixtures carry, since a resource folder cannot be
  listed inside a jar or an APK.

## web/build.gradle.kts

- **TeaVM only embeds a resource it is told about.** The list is written from
  the resources themselves, so it cannot drift from them.
- **What the web build makes stays where the root build always put it**
  (`build/generated/teavm`, `build/site`), so every script, test and page that
  names those paths still finds it.
- **An extension reaches a site as a jar named with `-Pextensions`:** its
  classes join the WasmGC build, which finds its web provider through
  `META-INF/services`, and its assets go beside `jebol-web.wasm`.
- **The TeaVM libraries are compile-only:** the web build's substitution
  targets and library resources are written against them, and they are never
  on the shipped jar's classpath.

## android/build.gradle.kts

The flags (`-Pemulators`, `-Pdevice`, `-PendToEndDevice`, `-Pclasses`) are in
`CLAUDE.md`, "Running the suite". Beyond them:

- **Two emulators by default.** Each holds about 3.6 GB beyond what Android is
  given, and three left under 2 GB free beside IntelliJ, the condition that ran
  the machine out of memory the day before.
- **`-PendToEndDevice`** gives the end-to-end suite its own devices, every test
  on each, while the unit and functional suites share every `-Pdevice`: CI names
  its phones for the first, and its phones and emulators for the second.
- **Every suite's results are cleared once, first,** so a suite that does not
  run (skipped by `-Pclasses`, or never reached because an earlier one failed)
  leaves no stale results to be archived as this run's.
- **`-Pclasses` hands each run only its own classes,** because
  AndroidJUnitRunner drops its package filter once it is given classes; a run
  with none of them is skipped.
- **The archive and the shutdown hang off each run,** so a failing run is
  archived and its emulators stopped too.

## android/app/build.gradle.kts

- **The APK carries `examples/r3-gui` as Java resources** under `jebol-app/`,
  with an `app.json` naming its files and its entry as `assembleSite` writes one
  for a site: resources, not assets. The app fills its memory file system from
  them and runs the entry from `/`.
- **The core's functional tests**, Rebol's suite among them, are compiled once
  by the root build and dexed into the test APK, where the Jupiter runner finds
  them.
- **The test APK carries no jqwik.** Its engine cannot run on ART: it reads
  generics through `Class.getAnnotatedSuperclass`. The core's test fixtures would
  otherwise bring it in.

## android/buildSrc/src/main/kotlin/DeviceShards.kt

- **The test APK runs on several devices at once,** which AGP's connected task
  cannot: it runs every test on every device. The classes are dealt into small
  batches that each device takes from one queue as it comes free, so a faster
  device takes more. Each device takes only batches of the classes it can run,
  and its raw instrumentation output becomes `TEST-shard-i.xml`.

## android/endtoend/build.gradle.kts

- **`android.experimental.self-instrumenting`:** the tests run in the test
  APK's own process, as Macrobenchmark's do, so force-stopping, killing and
  relaunching the app never ends them.

## ios/build.gradle.kts

- **Two C targets use the same generated code:** `compileNative` builds for
  the current machine, and `compileSimulator` uses Xcode's iOS simulator SDK.
  `nativeSuite` and `simulatorSuite` each compare Rebol's suite with the JVM.
  Their inputs include the reference suite, the selected files and the list
  of expected differences, so changing any of them invalidates the run.
- **The command line and bridge share an archive.** Each C compile makes
  `jebol.a` beside `jebol`, without the command-line entry. Only the generated
  main is compiled with its name and heap-initialisation call redirected;
  the owned heap wrapper forwards to TeaVM's real allocator. The archive is
  also what the bridge integration test links, so it tests the host's runtime,
  not a substitute evaluator.
- **The runtime checks call the generated collector.** `compileNativeRuntimeChecks`
  and `compileSimulatorRuntimeChecks` link the boundary checks with TeaVM's
  generated `GC.c`, discarding unused functions so no interpreter is needed.
  They also link the native mailbox tests. Only the test build observes
  `pthread_cond_wait` to prove that closing wakes a reader already waiting;
  the observer still delegates to the real function. Each suite runs the
  checks before starting Rebol's files. A separate engine executable runs real
  interpreters on the native thread. Its collector object changes only the
  exported full-collection entry's name, letting the test count completed
  collections while still calling the real collector. An acknowledged idle
  memory warning without a collection fails. `nativeRuntimeTests` and
  `simulatorRuntimeTests` run these checks without the comparison suite.
- **A simulator is temporary.** The runner creates and boots its own device,
  keeps both executables and every test's working folder on the internal
  disk, and shuts down and deletes the device on exit. The details are in
  `docs/ios-port.md`.
- **The simulator stage includes the Swift host.** `simulatorAppTests` builds
  and runs the Xcode project's hosted tests and XCUITest target before
  `simulatorSuite`. Both runners use `with-simulator.sh`; the app's derived
  data lives on the internal disk inside its booted temporary device so the
  simulator never prompts for access to the external drive. Results live in
  `build/test-results/iosApp/Tests.xcresult`. `compileSimulatorApp` builds the
  unsigned app without running it. Neither task uses a signing secret.
  The command-line comparison keeps its own device unbooted and uses
  `simctl spawn --standalone`; sharing the helper must not make it boot.
- **The simulator stage includes TLS.** `simulatorTlsTests` runs
  `tls/whole-connection/checks.r3` in an unbooted temporary device: a TLS
  server and its own client through Network.framework, a certificate naming
  another host, a self-signed one and a refused upgrade. It compares what the
  script prints with `checks.txt`, which the JVM's
  `AHostThatOpensTlsItselfFromTheSourceTest` checks too. It is a dependency of
  `simulatorSuite`.
