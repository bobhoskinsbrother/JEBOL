# iOS: compiling the core to native code

iOS forbids JIT compilation, so JEBOL has to arrive on iOS as machine code built
ahead of time. This page records what each route was found to cost. The first
spike, on 2026-12-13, took TeaVM's C backend all the way to the iOS simulator.

iOS is the most experimental of JEBOL's platforms (decision 93): it has run
only in the simulator, and it is done for now.

`./gradlew -p ios showInSimulator` installs JEBOL and the packaged example in
a simulator it leaves open, `jebol-look-kept`, and opens DeviceHub, Xcode
27's place for simulators, which no longer has a Simulator app. With
DeviceHub open, both password dialog tests failed on 2026-12-19 every time:
the dialog was answered and the script never heard it. They passed once it
was quit, and passed on the same commit in CI before it was ever opened. So
the app tests refuse to start while DeviceHub is open, saying to quit it:
quitting it from the tests, once a simulator was booted, cut CoreSimulator's
connection and the next `simctl` failed. Why DeviceHub stops the answer is
not known.

## How JEBOL lives in an iOS app

It is the web build's arrangement, with a thread in place of the browser's
worker (decision 28), and it is validated in the simulator alone (decision
90):

- **One thread for JEBOL, one interpreter at a time.** Swift starts a
  thread that runs `main`. TeaVM's runtime lets only that thread run Java,
  and without coroutines there are no other Java threads. A headless job
  still running when the user opens the app is stopped through the stop
  flag, as an escape halts a script; Swift tells iOS the task did not
  finish, and the app's script starts. The interrupted job's interpreter is
  discarded, not its external effects (decision 89).
- **Swift never touches a Java object.** Everything from iOS (touches, keys,
  the lifecycle, location fixes, camera frames, a job firing, an answer to a
  question JEBOL asked) arrives as bytes in a queue in C, behind a mutex.
  The interpreter's pause sleeps in short slices and drains the queue
  between them, handing each event to the interpreter's postbox, as
  `PageListeningPause` does with the page's messages.
- **Draw lists go the other way**, copied by an exported C function and
  handed to the main thread, where the view replays them with Core Graphics.
- **A question to iOS** (`read location://`, the clipboard, a dialog) is a
  request in the queue's other direction; the interpreter pauses until the
  answer comes back, as `WorkerRoundTrip` does on the web.
- **Stopping a script from outside** sets a C flag that the interpreter
  reads at the checks it already makes for its own deadline.

The services, through the core's `Firings`, which hands a firing to the
running app or runs its script headless, as Android does (decision 81). A
firing goes to the running app's interpreter as an event when there is one;
when there is none, a headless interpreter runs the job's script and posts
"done", and Swift completes the task. A wait that spans a suspension ends
late, as on Android's doze. Unverified, since the simulator has no
`BGTaskScheduler` (decision 90): iOS running a `scheduled-job`'s
`BGAppRefreshTask` and a `foreground-service`'s `BGContinuedProcessingTask`.

| A script asks for | Android | iOS |
| --- | --- | --- |
| `scheduled-job` | `JobScheduler` runs `JebolJobService` | `BGTaskScheduler`: an app refresh, about 30 s, when iOS chooses |
| `alarm` | `AlarmManager` sends `JebolAlarmReceiver` | A local notification. Its script runs when it is tapped |
| `foreground-service` | `JebolForegroundService` keeps the process with an ongoing notification | `BGContinuedProcessingTask` for a task the user started, with iOS's own progress display |
| A location watch in the background | A foreground service | Background location updates (the "location" background mode and "Always" permission) |

The ports, as `RunScript` and `RunResources` give them:

| Port | Android | iOS |
| --- | --- | --- |
| `files` | The app's store folder (`FileSystemPort`) | The app's folder in Application Support (`FileSystemPort`), under the picks (`MountedFiles`); a packaged app's carried files beneath its store (`LayeredFiles`) |
| `carriedFiles` | `ClasspathFiles` | `ClasspathFiles`: TeaVM compiles the resources into the binary |
| `digests` | `JvmDigests` | `NativeDigests`: CommonCrypto, with SHA-3 from the core's own `Sha3` |
| `characterSets` | `JvmCharacterSets` | `NativeCharacterSets`, over `iconv(3)` |
| `environment` | `AndroidEnvironment` | None |
| `machine` | `AndroidMachine` | `NativeMachine` |
| `processes` | Refused | None: Apple does not allow an app to start another program |
| `network` | `JavaSocket` | `NativeSockets`, BSD sockets through `@Import` |
| `secureTransport`, `certificateAuthority` | `JavaSecureTransport`, `JavaCertificateAuthority` | `WholeConnectionTls` over Network.framework; `CoreCertificateAuthority` (decision 91) |
| `images` | `AndroidImage` | `NativeImages`: ImageIO through the bridge |
| `pause` | `WakeablePause` | `NativePause`, which drains the C queue between slices; `SlicedPause` for a script run without the app |
| `screen` | `OneSurfaceScreen` over Android's views | `OneSurfaceScreen` over the bridge: Core Graphics replays the surface calls, touches, the soft keyboard and the edge swipes for history |
| `windows` | `AndroidWindows` | `IosWindows`: `UIAlertController`, `UIColorPickerViewController`, `UIDocumentPickerViewController`, and Safari or a preview for `browse` |
| `clipboard` | `AndroidClipboard` | `IosClipboard`: `UIPasteboard` |
| `notifications` | `AndroidNotifications` | `IosNotifications`: `UNUserNotificationCenter` |
| `location` | `AndroidLocation` | `IosLocation`: Core Location |
| `camera` | `AndroidCamera` | `IosCamera`: `AVCaptureSession` |
| `midiDevices` | None | `IosMidiDevices`: CoreMIDI |

A script's printing goes to the unified log, under the app's identity and
the category `script`, and so does the error that ends one, as an error.

When a script ends its interpreter is closed, as Android's is, so a port whose
scheme is written in REBOL is closed by its own actor before the next starts.

**Reloading while an app is written** (decision 101) is `DevServer.swift`, in the
simulator's build alone. `runApp --ios` opens the app with the dev server's port
in `JEBOL_DEV_SERVER`. The app fetches what a package would carry into
`Library/Caches/jebol-dev-server`, by checksum, and takes that folder for the one
in its bundle. It listens to `jebol-dev/changes` as a page does. Told to start
again, it fetches the new files beside the old, ends the script, closes any
dialog it left open, puts the new files in place and runs the entry.

**Debugging it** (decision 103) is `EditorsPage.swift` in the same build, and
`RunDebugger` in the engine. Before it runs the entry the app asks the dev server
for `jebol-dev/debugged`, which is there only when `runApp` was given a debug port:
the name of this run's page and the app's folder as the computer names it. The app
passes both to the engine with `jebol_engine_debug_next`, then gives it each message
from the server's event stream with `jebol_engine_tell_debugger`. The script's own
thread takes them from the mailbox: while it is held, while it waits, and between two
values when one has come. Its answers leave as `JEBOL_BRIDGE_TO_EDITOR` messages,
which the app posts in order. If the server is lost, the app sends a `disconnect` of
its own, so a script that was held goes on.

TeaVM makes C without `Object.wait` when coroutines are off, so the wait between two
threads that the desktop and Android use is in a class of its own,
`MessagesFromAnotherThread`, which the engine never reaches.

## Memory

On a memory warning the app drops the carried font's faces, the renderer's
only native cache, and asks the engine for a full collection; pictures are
decoded at each draw and held nowhere. `RenderingTests` checks that the
faces made again write a label pixel for pixel as before, and records the
footprint while each parity scene is drawn twenty times at scale 2. On
2026-12-19, in the simulator on the CI Mac, that footprint was 111.8 MB
before drawing, 112.2 MB at most while drawing, and 112.2 MB after a memory
warning. It is the simulator's figure, not a phone's: a device's footprint
and when iOS would end the app for memory are unmeasured (decision 90).

## Routes ruled out

- **GraalVM Native Image.** It reaches iOS only through Gluon's builds of
  GraalVM 23, which have been frozen since about 2024. Gluon says the approach
  does not scale.
- **OpenJDK Mobile.** It runs HelloWorld at most, its simulator support is
  broken, and it would put an interpreter under JEBOL's own interpreter. Its iOS
  tools are AGPL.
- **A web view.** It would pause JEBOL whenever the app is in the background,
  and every call to iOS would become an asynchronous message.

The routes left are TeaVM's C backend (this page) and J2ObjC (next).

## TeaVM's C backend

TeaVM 0.17.1 translates the core's bytecode to C. Xcode's clang then compiles
that C for iOS, and the result runs as an ordinary iOS executable. TeaVM is
Apache 2.0 and carries no OpenJDK code. It does not accept pull requests
written by Claude, so a defect in it is worked around from outside: through
its plugin interface, through C that JEBOL supplies, or through compiler
flags. Every defect below was handled that way, and none needed a fork.

### Result

The core, with Rebol's library carried as resources, compiles and runs:

- natively on Linux (x86-64, gcc 15.2);
- natively on macOS (Apple Silicon, Xcode's clang 21);
- in the iOS 27.2 simulator.

Rebol's own suite was run file by file through Rebol's own harness
(`quick-test-module.r3`), and the output compared line by line:

| Comparison | Identical files |
| --- | --- |
| Native Linux against the JVM | 56 of 68 |
| The iOS simulator against native Linux | 66 of 68 |

The 12 Linux differences are listed under "What differs from the JVM". The
simulator's two differences are SHA-3, which CommonCrypto does not offer, and
one non-ASCII character in a test title, which the simulator's console prints
as `�`.

### Speed and memory

Measured with the same two scripts throughout:
`x: 0 repeat i 3000000 [x: x + i] x` (additions) and
`b: copy [] loop 300000 [o: make object! [s: none] o/s: o append b o] length? b`
(objects).

| Build | Boot | Additions | Objects |
| --- | --- | --- | --- |
| JVM with the JIT, Linux | 0.66 s | 1.1 s | 0.74 s |
| JVM without a JIT (`-Xint`), Linux | 2.7 s | 120 s | 60 s |
| TeaVM C, `-O2`, Linux | 0.41 s | 3.6 s | 3.9 s |
| TeaVM C, `-O2`, macOS on Apple Silicon | 0.27 s | 1.8 s | 2.2 s |
| TeaVM C, `-O2`, iOS simulator on the same Mac | 0.27 s | 1.8 s | 2.2 s |

iOS allows no JIT, so the fair comparison is the `-Xint` row: native code is
15 to 33 times faster. On Linux, peak memory is about 75 MB for `1 + 2` and
about 270 MB for the objects script. The JVM uses 670 MB and 730 MB for the
same runs.

### How the build is made

- **Coroutines.** The spike's later runs had them off
  (`asyncEnabled = false`), and its suite and simulator numbers are from
  those runs. TeaVM's coroutines make every method resumable, which costs
  speed and size: with them, the generated C is 297 MB and the binary 42 MB;
  without, 168 MB and 22 MB, and about 15 to 25% faster. Turning them off
  makes TeaVM refuse any blocking call, and the core has three, listed under
  "Blocking calls". Decision 89 keeps them off. Turned on, they miscompile:
  see "Coroutines miscompile a swap" below.
- **One generated file at a time.** TeaVM writes a single `all.c` that
  includes every other file. Compiling it as one unit at `-O2` peaks at 7 to
  9 GB of memory, and three such builds at once brought down the development
  machine. Compiling each file separately takes 46 s on Linux with eight at a
  time and 34 s on the Mac with four, under 0.5 GB per compile. Two flags make that work:
  `-iquote .`, so that TeaVM's own `uchar.h` does not shadow the system's, and
  `-include c/o/t/r/Allocator.h`, because `ServiceLoader.c` calls the
  allocator without including its header.
- **The flags every build needs:**

  | Flag | Why |
  | --- | --- |
  | `-O2` | `-O1` is about 30% slower |
  | `-fwrapv` | The generated C assumes Java's wrapping integer arithmetic. Without it, `Double.toString(0.5)` throws `IndexOutOfBoundsException` at `-O2`, as do 0.1, 0.3, 0.05 and 5e10 |
  | `-fno-optimize-crc` (gcc 15 only) | gcc 15's new CRC pass miscompiles the table loop in the CRC32 class's static initialiser: it deletes the rest of the function, `ret` included, and execution falls into the next function. Clang has no such pass |
  | `-Dsetjmp=_setjmp -Dlongjmp=_longjmp` (Apple) | TeaVM runs a `setjmp` for every Java `try` block. Apple's `setjmp` also saves the signal mask, a system call each time; `_setjmp` does not. This made the additions 6.8 times faster (12.2 s to 1.8 s) and boot a third faster |
  | `-Wno-error=incompatible-pointer-types` | TeaVM passes an `Address` as `int32_t*` to C functions that take other pointer types |
  | `-Werror=int-conversion` | Kept an error on purpose. TeaVM's C for `Molder.renderImage` once reused one variable for an integer and a pointer, boxing the arguments of `"%02X".formatted(...)`; the core now writes its hex digits itself, and a reuse like it fails the build rather than running |

- **The heap.** The default starting heap (1 MB, growing as needed) works once
  the clone defect below is worked around. A `maxHeapSize` of 2048 or more
  overflows to a negative number in `teavm_initHeap`, so the largest usable
  maximum is 2047 MB.

### TeaVM defects, and how each was worked around

| Defect | Effect | Workaround |
| --- | --- | --- |
| `Object.cloneLowLevel` sizes an array's elements with `RuntimeClass.isPrimitive(cls)`, which asks about the array class, not `cls.itemType` | Cloning a `byte[]` copies 8 bytes per element and writes past the new array, so the heap is corrupted. With a 1 GB starting heap the excess usually fell on free space, which hid it | A `ClassHolderTransformer` in the build's plugin replaces the method's body with a call to a corrected copy |
| `GC.fixHeap` writes a free header even when an allocation exactly consumed the current chunk | An explicit collection overwrites the next live object's header with a zero-length free chunk. The collector then loops forever or crashes; the root path's length changed which allocations reached this boundary | The plugin formats a remaining chunk only when its start is below its limit. A C regression calls the generated function with an exhausted chunk, the smallest remaining chunk, and no free chunks |
| `GC.storeGapsInCardTable` reads the size at every address recorded by the last collection | An allocation can put an object there. Reading its identity as a length can write beyond the card table during a young collection | The plugin calls `jebol_mark_gaps`. It reads sizes only from free headers. For a reused chunk it marks through the next recorded start or the heap limit, covering any free suffix |
| `SecureRandom.nextBytes` uses the browser's crypto | No randomness on C | The same plugin replaces it with a call to `arc4random_buf`, through `@Import`. That function exists in glibc and in the iOS SDK; `getentropy` is not in the iOS SDK |
| `Path.relativize` mishandles a path that starts with the other, and the root | `IndexOutOfBoundsException` | The file port computes relative paths from the names itself, in `RelativePaths` |
| `Path.resolve` onto an empty path joins with a separator, so `Path.of("").resolve("a")` is `/a`, where the JDK gives `a` | A relative path built up from an empty one becomes absolute: every file not yet written resolved to the filesystem's root and was refused as outside the script's root | `RelativePaths` builds its names first and makes the path with one `getPath("", names...)`, which skips the empty part on both |
| `RandomAccessFile.close` drops its file without closing it | A positioned write is never flushed, so `write/seek` and a port's appends change nothing, and every such write leaks a C file handle, of which iOS allows 256 | The plugin rewrites `close` to close the file first |
| `Files.move` refuses a directory | RENAME of a directory fails | The file port renames with `File.renameTo`, which is C's `rename`, and falls back to `Files.move`, which can also copy a file to another filesystem |
| The UTF-8 encoder, when a high surrogate is the last character of its 512-character chunk, stops without stepping back over it | The high surrogate is lost and the low one encoded alone as `?`, so a string with a character above U+FFFF at such a place is corrupted by `getBytes`, and LOAD of a long script with an emoji fails with `bad-header`. TeaVM's master has the same code, and so does the web build's 0.16.0, where the worker dies instead | The transformer `Utf8EncoderKeepsSurrogatePairsWhole` makes `UTF8Charset.newEncoder` return JEBOL's own encoder, which keeps a pair whole, in TeaVM's classlib package so TeaVM resolves it as its own. Both live in `web/src/teavm/java`: the web build installs the transformer through its `WebRuntimePlugin`, and `ios/` through its own plugin |
| Only UTF-8, US-ASCII, ISO-8859-1 and the three UTF-16s, no UTF-32 and no other code page | `Charset.forName` refuses, so ICONV of nearly every code page fails | UTF-16 and UTF-32 behind a byte order mark are decoded by the core's own `WideUnicode`. ICONV asks the host's character sets: the JDK's on the JVM and the C `iconv(3)` natively, which is what R3 itself calls on every system but Windows |
| The console writes each code point with `putwchar`, after `setlocale(LC_ALL, "")` | Anything above ASCII is mangled or lost when the process has no UTF-8 locale, which is how `simctl spawn` and an iOS app start: `´` came out as a lone byte and U+FEFF not at all | `ios/`'s `main` gives `System.out` and `System.err` streams that write their UTF-8 bytes to descriptors 1 and 2 with `write` |
| The default time zone is UTC | `now` and every file date lose the machine's zone | `ios/`'s `main` sets Java's default zone to the one C names: `TZ`, else the zone database entry `/etc/localtime` links to, which is how Linux, macOS and iOS all name it |
| The file attributes give every time as the last modified one, and read the size by opening the file and seeking to its end | QUERY's created and accessed dates are wrong, and the query itself, through glibc's `fseek`, reads the file and moves its access time | The plugin makes each attribute read `stat` (`statx` on Linux, for the birth time), as the JDK does |
| `FileTime`'s constructor drops the `Instant` it is given | Every file time is cut to milliseconds | The plugin rewrites the constructor to keep it |
| `Files.createDirectories` builds each step with `subpath(0, i)`, which never includes the root | Given an absolute path, every step is looked up and made relative to the working folder: the first call made `home/ben/...` inside `ios/`, and the second found that copy, asked whether the absolute path was a directory, and threw `FileSystemException` | The plugin's `FolderTreeFromTheRoot` makes the method call `FolderTree.createWithParents`, which walks up with `getParent` and makes each missing folder from the root down |
| A command-line argument holding a four-byte UTF-8 character | The program crashes with a segmentation fault; the same text read from a file runs | None needed on iOS, whose app takes no arguments; the suite runner passes only ASCII |
| `teavm_file_homeDirectory` reads `getpwuid(getuid())->pw_dir` without checking for `NULL` | Every iOS program crashes the first time it reads any system property, because an iOS process's user is not in the password database | A `getpwuid` linked into the executable asks the real one first and otherwise returns `$HOME` |
| `Inflater` in raw mode (`nowrap`) needs the extra dummy input byte that Java's `Inflater` documents; the JDK copes without it | `decompress ... 'deflate` and gzip fail on some streams | `Encodings.inflate` passes the byte, which the documented contract asks for on every platform |
| No `MessageDigest`, `FileChannel`, `System.getenv()` or `ConcurrentHashMap.newKeySet()` | The JVM adapters do not compile | The file port writes at a position with `RandomAccessFile` and holds its files in a synchronised set; digests, the environment and the machine are `ios/`'s own adapters, below |
| TeaVM 0.16.0, the web build's version, throws `ArrayIndexOutOfBoundsException` in its coroutine transformation | The core does not compile | Use 0.17.1 |

### Blocking calls

With coroutines off, as decision 89 keeps them, TeaVM refuses these, so the
build's plugin rewrites the calls:

- `SeriesMemory.hasFinishedCollection` waits up to 500 ms on a
  `ReferenceQueue`. TeaVM's `System.gc()` is a full collection that queues
  phantom references before it returns, so `poll()` takes the place of
  `remove(timeout)`.
- `NewestFrame.waitUntil`, for the camera port, calls `Object.wait`. A TeaVM C
  program has one thread, so nothing can hand over a frame during the wait.
  The wait becomes a sleep, and the timeout is the answer. On iOS, frames would
  come from the Swift side.
- The pause port sleeps with `usleep`, where the JVM uses `Thread.sleep`.

The plugin is `ios/`'s `NativeRuntimePlugin`, which also installs the
workarounds above that rewrite TeaVM's own classes.

### Coroutines miscompile a swap

Tried on 2026-12-13 with TeaVM 0.17.1 and again with its master of
2026-12-09 (d65d671), built from source. With `asyncEnabled = true`, every
file of Rebol's suite gave the same output as the build without coroutines
except two: 50 assertions of `vector-test` and 4 of `series-test` failed,
all of them sorting a vector or computing its statistics.

`VectorQuery.sortAscending` sorts with TeaVM's own `Arrays.sort(T[],
Comparator)`, which merges into a second array and swaps the two at the end
of each pass:

```java
Object[] tmp = first;
first = second;
second = tmp;
```

With coroutines on, the comparator's call can suspend, and the C TeaVM
generates for that swap reads `tmp = second`, so both names end on one
array and the sort returns its input unchanged. Compiling that one file at
`-O0` gives the same, so it is TeaVM's C and not gcc. A copy of the sort in
the probe fails the same way; a swap after a single suspending call, with
no inner loop, is compiled correctly. The likely place is
`CoroutineTransformation`, which redefines the variables it restores after
a resume and then rebuilds SSA with `PhiUpdater`, but that is not proven.

The same build ran the additions in 4.95 s against 3.6 s without
coroutines, and its binary is 61 MB.

### Adapters iOS needs

`ios/` carries them, beside the plugin:

- **Files:** the core's own `FileSystemPort`, which now compiles for TeaVM.
- **Digests:** `NativeDigests`, over `jebol_native.h`, which calls
  CommonCrypto on Apple and OpenSSL elsewhere. CommonCrypto has no SHA-3, so
  SHA-3 is the core's pure-Java `Sha3` on both, as in `JvmDigests`.
- **Character sets:** `NativeCharacterSets`, over C's `iconv(3)`, as R3's
  ICONV is. A sequence the conversion cannot take becomes U+FFFD decoding and
  `?` encoding, as the JDK's do, so the two builds give the same answers.
- **Environment:** a fixed map, since `System.getenv()` is missing.
- **Machine:** `NativeMachine`, `PropertiesMachine` given the system's name,
  with the process number from `getpid`. Built for iOS, the name is `iOS`;
  elsewhere it is `uname`'s, so `system/platform` is `Linux` natively where the
  spike's said `TeaVM`. R3 has no iOS build to follow: `uname` says `Darwin`
  on iOS as on a Mac, which would tell a script nothing it could act on. The
  home folder is the sandbox's, through `getpwuid`'s fallback to `$HOME`.
- **Console:** what a script prints also goes to the unified log, under the
  app's bundle identifier and the category `script`, as Android sends it to
  logcat.
- **Ciphers and keys:** the core's own, as R3 carries its own. AES, RSA with
  PKCS #1 v1.5, OAEP and PSS, Diffie-Hellman, and ECDH and ECDSA on the five
  NIST curves are Java in the core, each checked in unit tests against the JDK's
  answers. The other ciphers and curves are optional parts, which the iOS app
  carries too (decision 99). Nothing needs a stand-in, and a dependency rule keeps `javax.crypto` and the JDK's key classes
  out of the domain. CommonCrypto would not have done: it has no GCM, CCM,
  ChaCha20 or Diffie-Hellman.
- **Network:** `NativeSockets`, over `jebol_net.h`: BSD sockets, IPv4, every
  one non-blocking, waited on as R3 waits. R3 has one thread and its WAIT
  `select`s its sockets; here the pause `poll`s the open sockets for its
  slice, so a connect finishing, bytes arriving, a write going out or a
  client being accepted is reported to the domain on the interpreter's own
  thread, and there is no thread to hand an event across. The plain native
  build polls for the whole slice; the app's pause already waits in slices
  of at most 10 ms for the bridge, and polls the sockets after each. Writes
  queue and go out as the socket takes them, each reported when all of it
  has gone, so a peer in the same script sees `wrote` before `read`, as R3
  does. A name is looked up with `getaddrinfo`, as R3 does on POSIX, and
  answered at the next pause rather than inside the call, as the JVM's
  thread answers it. Each run in the app has its own sockets, closed when
  the run ends. A host name that is not ASCII is converted by the platform,
  as Android's is by ICU: the app registers a converter with
  `jebol_engine_convert_host_names_with`, which asks Foundation's
  `URLComponents.encodedHost` one label at a time. A whole name is refused
  by Foundation when an ASCII label has hyphens in its third and fourth
  places (`r3---sn`), a check browsers and Android leave off, so ASCII
  labels pass through lowercased and only the others are converted; the
  full stops UTS #46 maps to `.` divide labels too. Without a converter, as
  in the Linux build, such a name is left as written. The check runs R3's
  own `tls/listening/echo.r3`, a server and a client in one script, and a
  datagram round trip, natively and in the simulator, and requires the line
  R3 3.22.5 printed for the script; the app's tests run the same exchange
  through the app's pause and convert the host names every platform's
  `HostNameCases` lists.

### What differs from the JVM

`./gradlew -p ios nativeSuite` runs each of the 66 files of Rebol's suite
that JEBOL runs, from `rebol3-source/`, through Rebol's own harness, natively
and on the JVM, and requires the same output. It leaves out the two that
reach the internet. None differs. `ios/differs-natively.txt` is where one
would be named with its reason; the run fails on any file that differs and is
not listed there, and on a listed file that stops differing. The six crypt,
RSA and Diffie-Hellman files were listed until the core carried its own
ciphers.

Before comparing the suite, both runners execute the native runtime boundary
checks in `ios/src/runtimeTest/c/gc-bounds.c`. These call TeaVM's generated
`teavm_gc_fixHeap` directly, without mocking its implementation. The exhausted
chunk case failed before the transformer was installed. With it installed,
the Linux `series-test` run also completes at every root path length from 60
through 80, including the lengths that previously hung.

The same checks call the generated `storeGapsInCardTable` with a live
object at a formerly free address. Its identity would span six regions
in a heap of four. The test checks the existing card flags, a free chunk
ending exactly at the heap limit and the untouched bytes beyond the last
card. The original collector changed both of those bytes.

Getting there found, besides the TeaVM defects above, one fault in JEBOL
on the JVM too. Binding a block to an object that had hidden one of its
words threw `IllegalStateException` from `Context.contextHolding` when
nothing above the object held the word. R3 leaves such a word as it was.
Rebol's harness reached it and JEBOL's own grading did not.

A file runs as Rebol's own `run-tests.r3` runs it, `wrap load`, not `do`:
DO moves into the script's folder, and the suite's paths are written from
the folder above.

### Running it in the simulator

`xcrun simctl spawn --standalone <device> <executable> <args>` runs a
command-line executable against a simulator that is not booted, without
building an app. `simctl` calls the option deprecated. Two things to know:

- The executable must be on the Mac's internal disk, for example in the
  device's own `data/tmp`. On an external volume, macOS asks for permission
  before the simulator's loader may open it, and the run blocks on a prompt
  only someone at the Mac can answer.
- A crash leaves a report in `~/Library/Logs/DiagnosticReports/`, with the
  crashing function named.

`./gradlew -p ios simulatorSuite` does this on a Mac. `compileSimulator`
builds the binary with Xcode's clang for `arm64-apple-ios17.0-simulator`,
and `ios/run-suite-in-simulator.sh` creates a simulator of an iPhone the
newest iOS runtime supports and copies the binary into the device's own
`data/tmp`. It then runs the same comparison as on Linux, each file's folder
copied there too, through `simctl spawn --standalone`, and deletes the
device when it is done or has failed. macOS has no GNU `timeout`, so both
runners bound a file with Perl's `alarm`, which outlives the `exec`.

The device is never booted. A new device's first boot starts iOS's own
processes, and PosterBoard, the wallpaper app, can stop on an assertion of its
own while setting up, which puts a "quit unexpectedly" dialog on the Mac's
screen and stops CI until someone closes it.

Two things keep the comparison about the core. The JVM side is told the
system name the simulated binary reports (`Darwin`), so both take the same
branches of a test guarded by `system/platform`. And both outputs have the
clock times they print masked before they are compared, since the JVM runs
each file seconds after the native side; the zone is left in, so a zone
that differs still shows.

## The native bridge: mailbox

`ios/src/main/c/jebol_mailbox.h` is the first part of the bridge. It carries
bytes, a run identifier and a message kind, never a Java object. The mailbox
copies the bytes before accepting a message, so the sender may reuse its
buffer as soon as the call returns. Producers share a mutex; messages are
delivered in FIFO order.

The host sets the mailbox's byte limit. Both payloads and envelopes count
towards it, including empty messages. A full mailbox refuses a send rather
than silently dropping an event. Taking a message releases its queued
capacity and transfers ownership to the consumer, which must call
`jebol_message_release`; consumer-owned messages no longer count against
the queue's limit.

Closing discards pending messages, wakes blocked readers and refuses later
sends. A message a consumer has already taken remains valid until released.
Destroy the mailbox only after its producers and consumers have stopped:
closing wakes them, but destroying does not join their threads.

The runtime checks cover byte ownership, FIFO delivery, four concurrent
producers, empty messages, capacity, length overflow, close and a reader
known to be blocked. The test observes the call into `pthread_cond_wait`
and still calls the real function; no sleep orders the threads. Breaking
the copy makes the ownership assertion fail; removing the close broadcast
makes the blocked-reader check time out.

`./gradlew -p ios nativeRuntimeTests` runs these, the collector checks and
the real-interpreter bridge checks without Rebol's suite.
`simulatorRuntimeTests` does the same in a temporary iOS simulator. Both
full comparison suites run them first.

## The native bridge: interpreter thread

`jebol_engine.h` is the host's C boundary. `jebol_engine_start` copies the
filesystem root and starts one pthread, which enters TeaVM's generated
main with `--bridge`. Only that thread enters Java. The engine is a
process-wide singleton: a second start, including one after shutdown, is
refused because TeaVM's global runtime cannot be initialised twice.

The host submits UTF-8 bytes with positive, strictly increasing signed
64-bit run IDs.
The script mailbox copies them before returning. A successful new
submission requests cancellation of the active run; older pending scripts
finish as `CANCELLED` without booting an interpreter. A refused submission
changes nothing. A stop accepted before completion is published reports
`CANCELLED`, even if the script already produced its result. Stops of a
completed run are refused; stopping the old active run cannot undo a stop
already accepted for the pending one. Events belong to the active run and
stale IDs are refused.
Escape and memory warning are the only event kinds; neither carries a
payload. Screen input has a mailbox of its own, described under input
below, and so have answers to the questions JEBOL asks, described under
questions.
The view's size is not an event; see the drawing section below.

`BridgeRun` creates a fresh interpreter for each accepted script, rooted in
the host's folder. It grants files, working-directory changes, the clock,
windows, navigation, the network, certificates, scheduled jobs, alarms and
foreground services, not the other devices. Before reporting completion it closes every
file held by that run. Variables and ports do not survive, but external
effects, including writes through a still-open file port, do. Nothing is
rolled back (decision 89).

The TeaVM plugin wraps the interpreter's existing private stop check,
preserving its original deadline and cancellation logic in a helper. The
wrapper also checks an atomic C stop flag, so a computing script need not
call WAIT to be stopped. The pause uses a condition variable in slices of
at most ten milliseconds, drains the event mailbox and hands escape to the
interpreter on its own thread. A queued event cannot miss the transition
into a condition wait: checking and waiting share the producer's mutex.

A memory warning sets a flag, never enters Java on the host's thread.
Interpreter safepoints and pauses consume it with `System.gc()`, which
TeaVM implements as a full collection. `jebol_engine_memory_warning` also
queues a control message so an idle runtime wakes and collects without
booting an interpreter. The flag is not tied to a run and is not cleared by
run cleanup. There is no native drawing cache to drop yet.

Callbacks run synchronously on the interpreter thread and outside the
engine's mutex. The engine copies each payload into C-owned storage before
calling the receiver and releases it on return; a receiver that dispatches
asynchronously must copy again before returning. Its context must remain
alive until shutdown has been joined. Callback code must not enter Java or
block waiting for the active run to finish. Swift's bounded main-thread
delivery is described below.

`jebol_engine_shutdown` requests a stop, closes the mailboxes and wakes the
pause. `jebol_engine_join`, called from outside the runtime thread, joins it
before freeing C storage. It does not reclaim TeaVM's process-wide heap;
the app keeps one runtime for its process lifetime.

The heap maximum is chosen before TeaVM initialises. The engine leaves at
least 64 MiB and at least a quarter of reported available memory for its
host, respects a smaller explicit maximum, and caps TeaVM at 1536 MiB,
below its overflow boundary. Less than 128 MiB available refuses startup.
On a phone the report comes from `os_proc_available_memory`; elsewhere it is
the available physical pages, or total pages when the former is absent.
The simulator has no jetsam budget and uses the physical-page report too.
This is a startup budget, not protection against a later jetsam limit.

`compile-c.sh` renames only the generated main and its call to heap
initialisation. `jebol_entry.c` preserves the command-line executable and
`jebol_heap.c` forwards the chosen maximum to the real allocator. The same
objects form `jebol.a` beside the executable, without the command-line
entry, for linking a native host or the bridge integration test.

The engine test covers copied source, callback affinity, the actual heap
maximum in TeaVM, cancellation without WAIT, escape during WAIT, resource
closure before completion, persistent partial writes, fresh interpreter
state, stale events, discarded pending runs, stops racing with completion,
four-byte UTF-8, and shutdown of a computing script. It also counts full
collections after idle, computing and paused memory warnings. Linux runs
with the owned engine, mailbox and test code instrumented by ThreadSanitizer
and by AddressSanitizer/UndefinedBehaviorSanitizer passed; TeaVM's generated
runtime was not sanitizer-instrumented in those checks.
Redirecting the full-collection entry to the native wake function at link
time (`--defsym=teavm_gc_collectFull=jebol_bridge_wake` on Linux) makes the
idle warning fail its collection assertion, without changing production
source or replacing the interpreter.

## The native bridge: firings

A scheduled job, an alarm and a foreground service are the core's
`WokenBackground`, as on Android they are `AndroidBackground`.
`WokenBackground` keeps the schedule, and when each job last fired, in a
folder beside the files root (`JEBOL-background` beside `JEBOL`), out of a
script's reach. It asks a `WakeScheduler` for the rest. iOS's is
`IosWakeScheduler`, which calls the functions the host registers with
`jebol_engine_schedule_wakes_with`:

| The script asks for | `WokenBackground` asks | Swift's `BackgroundWakes` does |
| --- | --- | --- |
| `scheduled-job` | a wake at the soonest job's next firing | submits one `BGAppRefreshTaskRequest` with that earliest start, replacing the last |
| `alarm` | a notification at its first firing, never, daily or weekly repeating | asks for permission to notify, then adds a notification with a calendar trigger. A one-off alarm matches its whole date; a daily one its time of day; a weekly one its weekday and time |
| `foreground-service` | that the app keep running | on iOS 26 and later submits a `BGContinuedProcessingTaskRequest` titled with the purpose; earlier, refuses, and the script hears `no-service` |

The moment is passed as six numbers, local year to second, and Swift reads
them in the current calendar. With no scheduler registered, as in the Linux
build until its checks register one, the background is the core's `none`.

iOS reports back with `jebol_engine_fire`: a wake when it runs the refresh
task, or an alarm's name when its notification is shown in the app or tapped
outside it. The firing goes into a mailbox of its own, never discarded
between runs, and a token into the script mailbox wakes an idle runtime. The
interpreter thread hands each firing to the core's `Firings`:

- **A script is running:** the pause takes the firing, and the script hears
  it at its next WAIT, which runs the firing's script first, as on Android.
- **Nothing is running:** the firing's script runs in an interpreter of its
  own, with no screen, for at most 25 seconds, the time iOS gives a refresh
  task. What it prints goes to the log.

A wake fires every job that is due and asks for the next wake. A one-off
alarm leaves the schedule when it is heard, and its script is still found.
When every firing taken has been handled, the engine sends
`JEBOL_BRIDGE_FIRINGS_HANDLED`, and Swift marks the refresh task complete.

What the simulator can check: the notifications. It has no
`BGTaskScheduler`, so a refresh task never runs there and a continued
processing task cannot be submitted. The engine checks cover both firings
with a stand-in scheduler, natively and in the simulator; the app's UI test
sets an alarm, leaves the app, and opens the alarm's notification from
Notification Centre, through View, as a tap there does nothing in the
simulator. It does not tap the banner: in run 92 of CI none was shown, and a
probe found the notification in Notification Centre when a banner had come and
gone. iOS itself running a
refresh task or a continued processing task is unverified (decision 90).

## The native bridge: questions

A port that needs iOS to answer, the clipboard first, asks a question.
`jebol_bridge_ask` numbers it, remembers it as the one question waiting, and
sends the host `JEBOL_BRIDGE_QUESTION` for the active run: four bytes of
number, four of kind, then the question's text. The host answers with
`jebol_engine_answer`, giving the run and the number. The engine accepts
only an answer to the question waiting, for the run that asked, and only
once; anything else is refused. An answer starts with a status byte:
nothing, given with its text after it, refused with the reason after it,
or timed out.

While it waits, the interpreter thread pauses in the usual slices and
still takes escape, collects on a memory warning, hears firings and polls
the sockets. A stop or an escape ends the wait. The question is
withdrawn, the port answers nothing, and the run ends as cancelled or
halted: a clipboard read or write checks for an escape as soon as the
platform returns, as WAIT does. When a run ends, its waiting question and
any answer to it are discarded. A script running headless, after a firing,
has no run to ask for, so its questions are refused.

| Port | Kind | iOS answers with |
| --- | --- | --- |
| `clipboard` read | `JEBOL_QUESTION_CLIPBOARD_READ` | `UIPasteboard.general.string`, or nothing while the app is in the background, as Android answers nothing when its app is not in front |
| `clipboard` write | `JEBOL_QUESTION_CLIPBOARD_WRITE` | setting `UIPasteboard.general.string` |
| `browse` a url | `JEBOL_QUESTION_BROWSE` | `UIApplication.open`, given if the system opened it |
| `browse` a file | `JEBOL_QUESTION_BROWSE`, the file's whole path | a Quick Look preview over the app. A file that is not there is refused with `cannot-open` before iOS is asked, as on Android |
| `request-password` | `JEBOL_QUESTION_PASSWORD` | an alert with a secure field; Cancel answers nothing |
| `request-color` | `JEBOL_QUESTION_COLOUR`, the suggested colour as three numbers or nothing | `UIColorPickerViewController`, opened at the suggested colour, or white as on Android. The picker has no Cancel: closing it chooses the colour it shows, which is iOS's own convention |
| `request-file`, `request-file/save` | `JEBOL_QUESTION_FILES`: lines of open or save, one or many, the suggested name, the title, then the filter's pairs | `UIDocumentPickerViewController`, opening the filter's types, or exporting a blank file of the suggested name for a save; the answer is each pick's path under `/picked/` |
| `request-dir` | `JEBOL_QUESTION_FOLDER`, the title | `UIDocumentPickerViewController` for a folder |
| `write notification://` | `JEBOL_QUESTION_NOTIFY`: the key, the title, then the body, a line each | `UNUserNotificationCenter`, asking the user to allow notifications the first time; nothing if the user refuses, which the script sees as `cannot-open`, as on Android |
| `close` on a notification port | `JEBOL_QUESTION_TAKE_BACK_NOTIFICATION`, the key | removing the notification, delivered or pending |
| `read location://` | `JEBOL_QUESTION_LOCATION_READ`: fine or coarse, always or in-use, the timeout in milliseconds | Core Location's `requestLocation`, asking the user first; the position as latitude, longitude, accuracy, altitude or `none`, time in milliseconds and precision. Nothing if the user refuses, timed out (status 3) if no position comes in time |
| `open location://` | `JEBOL_QUESTION_LOCATION_WATCH`: the watch's number, then the precision and use | a `CLLocationManager` of the watch's own, given once the user allows it. An always watch updates in the background, through the location background mode, and a coarse always watch uses significant-change monitoring |
| `close` on a location port | `JEBOL_QUESTION_LOCATION_STOP`, the watch's number | stopping that watch's manager |
| `query camera:// 'devices` | `JEBOL_QUESTION_CAMERA_LIST` | a line a camera: its id, counted from one in `AVCaptureDevice.DiscoverySession`'s order, its name and its facing |
| `open camera://`, `read camera://` | `JEBOL_QUESTION_CAMERA_OPEN`: the stream's number, the camera's id, the width, height and rate asked for, or 0 | an `AVCaptureSession` at the nearest preset, asking the user first; the width, height and rate it gives. The core chooses the camera from the list, so a camera the device lacks is refused before iOS is asked |
| `close` on a camera port, or a still taken | `JEBOL_QUESTION_CAMERA_STOP`, the stream's number | stopping that session |
| `query midi:// 'devices-in`, `'devices-out`, and every `open` of a `midi://` port | `JEBOL_QUESTION_MIDI_LIST` | a line a port, `in` or `out`, a tab, then its display name: CoreMIDI's sources, then its destinations, each counted from one |
| `open midi://` | `JEBOL_QUESTION_MIDI_OPEN`: the connection's number, the input's position and the output's, or 0 | an input port connected to the source and an output port, on one CoreMIDI client |
| `write` on a MIDI port | `JEBOL_QUESTION_MIDI_SEND`: the connection's number, then the octets in hexadecimal | `MIDISend` to the destination |
| `close` on a MIDI port | `JEBOL_QUESTION_MIDI_CLOSE`, the connection's number | disposing of its ports |

A camera's frames are megabytes, far over a firing, so the engine keeps one
slot for the newest: `jebol_engine_frame` copies a frame into it from the
capture queue, replacing any frame not yet taken, and wakes the paused
runtime thread, which takes it as it hears firings and hands it to the
stream's `CameraFrames`. A frame is taken only while a run is active, and a
run's end drops any frame left. Waiting for a frame, for a still or for a
read of an open port, goes through the pause rather than a monitor:
`IosCamera.newestFrame` gives a `NewestFrame` that waits by pausing, since
the frame can arrive only while the runtime thread pauses. A camera lost,
to an interruption, is `JEBOL_FIRING_CAMERA_LOST`, the stream and why, and
closes the port without asking iOS to stop. The simulator has no camera,
so the hosted tests prove it lists none and opens none; the engine checks
play a camera of two, film a still and a stream, and lose one; capturing
from a real camera is unverified (decision 90).

What a MIDI source sends is `JEBOL_FIRING_MIDI_ARRIVED`: the connection's
number, a space, and the octets in hexadecimal, split so no firing passes
the engine's limit. `MidiHub` keeps each connection's octets until the
script reads them; a read first hears the firings waiting, since R3's MIDI
port is read rather than woken, as the page's is. The hosted tests make a
virtual source and destination of their own: the script finds both by
name, plays a note to the destination, and reads what the test's source
sends back. CoreMIDI refuses to make a virtual source or destination, with
`kMIDINotPermitted`, in an app that does not declare the `audio` background
mode, and App Review refuses an app that declares it without playing audio.
So only the Debug build declares it: `Info.plist` runs through the
preprocessor, Debug defines `TESTS_CREATE_MIDI_ENDPOINTS`, and
`compileDeviceApp` fails if the Release app it builds lists `audio`. JEBOL's
own MIDI only opens ports that already exist and needs no background mode.

The app tests write their result bundle in the simulator's folder and move
it into `build/test-results/iosApp` once `xcodebuild` ends. After the tests
`xcodebuild` runs `simctl diagnose`, whose `log collect` writes a log archive
into the bundle; on the Mac the checkout a try sends sits on the external
drive, macOS refuses the simulator's `log` access to removable volumes, and
`diagnose` then falls back to `log show`, which outlived the stage's
fifteen-minute limit.

A watch's moves are firings, as a notification's answers are:
`JEBOL_FIRING_LOCATION_MOVED` names the watch and the position, and
`JEBOL_FIRING_LOCATION_LOST` the watch and why. `LocationHub` hands each
to the watch's port. A loss closes the port without asking iOS to stop,
since iOS has already stopped it. A run that ends with watches still open
cannot ask anything any more, so Swift stops every watch when it hears the
run finish. The simulator's location is set from the UI tests through
`XCUIDevice.location`; a background update on a real device is unverified
(decision 90).

A notification's answers come back as firings, not answers, because the
user taps or dismisses it long after the question: a tap is
`JEBOL_FIRING_NOTIFICATION_CLICKED` and a dismissal
`JEBOL_FIRING_NOTIFICATION_DISMISSED`, each naming the key. iOS tells the
app about a dismissal only for a notification whose category asks for it,
so every notification a script shows is in a category with the custom
dismiss action. `NotificationHub` hands them to the notification port the
running script opened; a tap while no script listens is kept for the next
port opened, as Android keeps it, and a dismissal then is dropped. A
notification a script shows while the app is in front is still shown as a
banner, as Android shows it.

A picked file or folder stays where it is, as on Android: it is mounted at
`/picked/N/name`, and a script reads and writes the document itself, not a
copy. Swift keeps a security-scoped bookmark for each pick, starts access to
it, and writes a table beside the files root, `<root>-picks`: one line per
pick, its number, name, real path and whether it is a folder. At launch it
resolves the bookmarks again, so a path that moved is written afresh.
`IosPickedFiles` reads that table and serves each pick through a file system
rooted at the pick, so nothing beside a picked file can be reached through
it. A file picked is reached by its own name only; a folder picked, by
everything inside it.

A question waits until it is answered, so a dialog's answer arrives when the
operator closes it. The core's text dialog is not used for a password: the
host's own alert keeps what is typed off the script's screen.

## The native bridge: drawing

A script's screen on iOS is the core's `OneSurfaceScreen`, as on the page
and Android. `BridgeViewer` is its viewer. Each run gets a fresh screen with
the fresh interpreter, and `BridgeRun` grants windows besides files,
working-directory changes and the clock.

A picture crosses as the page's own drawing message: `DrawingJson`, moved
from the web build into the core's host adapters so that the page, the
desktop's web screen and iOS write one format. `jebol_bridge_draw` copies
the UTF-8 bytes and publishes them as `JEBOL_BRIDGE_DRAW`, tagged with the
active run's ID like every other callback. A picture larger than the
host's mailbox limit (4 MiB in the app) is refused, and the run fails with
that reason rather than claiming it painted.

Text is measured with the carried font through `DefaultFont.measurement()`,
the pure Java measurement the desktop's web screen also uses. The domain
places every piece of text and every clip; the host is not asked to lay
anything out. The app carries the same `NotoSans-Regular.ttf` and writes
with it through Core Text, so the ink lands where the measurement put it.

Rendering a gob to an image (`to image! gob`) is the one question the
interpreter asks the host and waits on, so it is not a message. The host
registers a C painter with `jebol_engine_paint_offscreen_with`, and the
viewer's `paintOffscreen` calls it through `jebol_bridge_paint_offscreen`
on the interpreter thread with the gob's drawing message, its size and a
buffer of four octets a pixel to fill. The run is waiting for the answer,
so no reply has to name its run or request. The app's painter decodes the
message and renders it on white with the same `PictureRenderer`, as Java2D
and Android paint an image on white. With no painter, or for a picture
over 64 MiB, the gob cannot become an image and the script is told so. An
empty gob becomes an empty image, as on the other platforms. The engine
check registers a painter that fills a known pattern and proves the image
is that pattern, pixel by pixel in order, that the painter was handed the
gob's size and drawing on the interpreter thread, and that before a painter
is registered the script is refused.

Decoding and encoding images is the second question asked and waited on.
The host registers a decoder and an encoder with
`jebol_engine_code_images_with`, and `NativeImages` calls them through
`jebol_bridge_decode_image` and `jebol_bridge_encode_image` on the
interpreter thread. Either hands back a buffer it allocated with `malloc`;
the engine holds it until `jebol_bridge_take_coded` copies it into the Java
array sized for it, and frees it. The app's codec is ImageIO, as R3's own
macOS build (`sys-codecs.m`) is: it reads PNG, JPEG, GIF, BMP, TIFF and
WebP, and writes PNG, JPEG at R3's quality of 0.6, and TIFF. GIF frames and
written bitmaps and GIFs are `optional/image-codecs`' own, as on Android, so the
four platforms write the same octets. Reading a PNG is that part's own too,
`PngDecoder`: ImageIO on iOS premultiplies a PNG as it reads it, before any
conversion can ask otherwise, so a pixel of 10.20.30 at alpha 40 came back
13.19.32. R3 on macOS keeps those premultiplied pixels as they are; R3
elsewhere carries lodepng and reads them straight, and the image port
promises straight colours, which the JVM and Android give. `PngDecoder`
follows lodepng where a choice is made: a 16-bit sample keeps its high
octet, a grey under 8 bits is scaled by 255 over its largest value, and a
damaged checksum refuses the file. Other formats are converted from
ImageIO's own layout to straight RGBA with vImage. A type ImageIO cannot
write, such as WebP, is `no-codec`. With no codec registered, as in the
Linux build, IMAGE is refused as a build without a codec refuses it. The
engine check registers a stand-in codec and proves the refusal before it,
a decode, a frame and a type the codec has not got, an encode, a bitmap
written by the core, and an encode the codec refuses; the app's
`ImageCodecTests` decode an independent PNG and round-trip each format.

The view's size is state, not an event. The host calls
`jebol_engine_viewport(wide, high)` in points whenever the view's size
changes, at any time and with no run ID: a size belongs to the view, not to
a run, and a queued event would be thrown away with the run it was tagged
for. The engine keeps the latest size and counts reports. The viewer
reads them through `jebol_bridge_copy_viewport` when the screen asks
whether anyone is looking and whenever it drains reports, and hands a new
size to `OneSurfaceScreen.measure`. Until the host has reported a size,
nobody is looking: the screen says it has no display and paints nothing.
Sizes must be positive and at most 32,767 points on each side. Inbound input
and replies to questions JEBOL asks are not yet part of the protocol.

The engine check proves the whole path. `writeDrawingExpectation` runs
`ios/src/runtimeTest/drawing.reb` on the JVM through the same bounds and
screen, and writes the script and its picture as byte arrays into a header
the check includes. The native run must send the same bytes. The drawing
holds a gradient fill, plain and dashed strokes, a rotated transform, a
clip, a two-by-two picture, and a caption holding ü and é, two bytes each
in UTF-8, and 🙂, four. On Linux and in the iOS simulator TeaVM's C writes
every double, the rotation's sines included, exactly as the JVM does. The
check also proves that nothing is painted before a size is reported, that an empty or negative
size is refused, that a 600 by 600 picture, over its 1 MiB mailbox, fails
its run with the reason and paints nothing, and that a later run receives no
picture of an earlier one.

## The native bridge: input

The host posts screen input with `jebol_engine_input(run, line, length)`:
one line of UTF-8, at most 4,096 bytes, tagged with the run it was meant
for. It is accepted only for the active run that has not been asked to stop,
so a touch on an old run's picture can never reach the next run. The input
mailbox is emptied when a run starts and when it finishes, like the event
mailbox. An accepted line wakes a paused interpreter.

The viewer drains the mailbox through `jebol_bridge_take_input` whenever the
screen drains its reports, which WAIT does while it waits on the screen.
`BridgeInput` reads each line:

| Line | What the screen is given |
| --- | --- |
| `pointer <down\|move\|up\|cancel> <id> <millis> <across> <down> <touch> <control> <shift>` | A `PointerReport`, in points, with the main button; the three flags are `1` or `0` |
| `typed <text>` | A `key` event for each code point, a newline as return (13) |
| `key <name>` | `backspace`, `tab` and `return` as `key` events typing 8, 9 and 13; `left`, `right`, `up`, `down`, `home`, `end`, `page-up`, `page-down`, `insert` and `delete` as `control` events naming the key, as Android sends them |
| `keyboard <high>` | How many points of the view the keyboard covers, for the screen to raise what is being typed into |
| `navigate <back\|forward>` | The operator moving the script's history, as Android's back does; the script hears `back` or `forward` |
| `visible <0\|1>` | The surface hidden or shown again; the script's windows hear `minimize` and `restore` |

A line the reader cannot read is ignored and the next one is still read.

A script that wants typing, a focused field or `show-soft-keyboard`, makes
the viewer send `JEBOL_BRIDGE_TYPING` with `take`, and `release` when it
no longer does. Only the run's own messages count: the app ignores another
run's, and drops the keyboard when its run finishes.

The engine check runs a script that listens with `handle-events` and proves
that a tap at 15x25 reaches it as an `up` at 15x25, that typed `é` and a
newline arrive as 233 and 13, that named keys and backspace arrive, that a
line the reader cannot read does not stop the lines after it, that input for
a finished or stopped run and empty or overlong input are refused, that
`show-soft-keyboard` sends `take`, that a swipe back and forward moves a
script that went to a second place there and back, and that hiding and
showing the surface reaches the script as `minimize` and `restore`. Runs
are granted navigation for this, as Android's app is.

## The Swift host and minimal app

`ios/app/Jebol.xcodeproj` links the same native archive into a SwiftUI app.
`NativeRuntime` owns its process-lifetime C callback context, copies each
callback's bytes into `Data` before returning, and delivers messages to
observers on the main queue. Java objects never cross that boundary.
The pending Swift queue is bounded by bytes, envelopes and message count;
a producer waits on a condition variable when the main thread falls behind.
Delivery wakes it without holding the queue's lock while calling observers.
The view keeps only the last 32,768 Unicode scalars of printed output;
grapheme clusters are not a byte bound because combining characters can
make one arbitrarily large.

The app initially evaluates `1 + 2` through the engine and displays its
result. Its source field and Run and Stop controls exercise the same path;
Swift contains no expression evaluator. Run IDs keep an old result from
overwriting a newer one. A memory-warning notification calls only the C
enqueue function on the main thread, never the collector.

Backgrounding requests cancellation of a foreground script that shows no
picture, without joining the interpreter thread, and returning starts the
current source in a fresh interpreter. A script that shows a picture is
kept and told it was minimised instead; see the surface below.
`RuntimeModel.beginJob` accepts a headless run and a completion closure for
the future service adapters. If foregrounding interrupts it, the model
waits for native completion, calls that closure with failure, and only then
submits the foreground source. Enqueuing the app immediately would let Java
start it before the main queue had told iOS the old job was unfinished.

On a Mac, `./gradlew -p ios compileSimulatorApp` builds the unsigned bundle
under `ios/build/app-simulator/Build/Products/Debug-iphonesimulator/Jebol.app`.
`simulatorAppTests` runs the Swift boundary and lifecycle tests and drives
the installed app through XCUITest. It is also a dependency of
`simulatorSuite`, so the existing CI simulator stage runs the app checks.

`./gradlew -p ios iosTests` is iOS's gate, as `androidTests` is Android's:
the hosted and UI tests, `runApp --ios` over the example app
(`simulatorReloadTests`), the TLS checks, then Rebol's suite and the engine
checks, each in a simulator of its own. Each stage runs through
`timed-stage.sh`, which keeps its console and records its wall time and exit
status even when it fails, and `archiveIosTestResults` then copies every
stage's console into `test-history/<timestamp>-ios/`, with the app tests'
`.xcresult`, one JUnit XML file a test class that `xcresult-junit.py` reads
out of it, Rebol's suite's outputs, and a `summary.txt`: the commit, and each
stage's verdict, wall time and counts, or that it did not run. A stage run
alone is not archived.

### What the iOS tests cover of Android's end-to-end suite

Every test in `android/endtoend`, by class, and the iOS test that checks the
same thing (`JebolAppUITests` unless it says hosted), or why there is none.
A row without a test is work left, not a choice.

| Android | iOS |
| --- | --- |
| `TheAppOpens`: the app comes to the front | `testDisplaysNativeOnePlusTwoAndEvaluatesEditedSource` |
| `AScriptInTheApp`: a double tap selects a field's word | `testADoubleTapOnAFieldsWordSelectsTheWord` |
| a single tap places the caret, selecting nothing | `testASingleTapOnAFieldsWordPlacesTheCaretThereAndSelectsNothing` |
| a long press selects, the menu's Copy puts it on the clipboard | `testALongPressOnAFieldsWordSelectsItAndTheMenusCopyPutsItOnTheClipboard` |
| two fingers scroll a tall window | `testTwoFingersMovingUpTogetherScrollAWindowTallerThanTheScreen` |
| two fingers drawn apart zoom a face with on-zoom | `testTwoFingersDrawnApartOnAFaceThatTakesOnZoomZoomItByTheChangeInTheirDistance` |
| printing is a line in logcat | hosted `testWhatAScriptPrintsIsAWholeLineInTheUnifiedLogUnderTheScriptCategory` |
| QUIT leaves the app, no error | `testQuitEndsTheScriptTheAppStaysInFrontAndNothingIsAnError`: an iOS app may not quit itself, so QUIT ends the script |
| a script that ends leaves its window showing | `testAScriptThatRunsToItsEndLeavesItsWindowShowing` |
| a tap reaches its handler at its place in the window | `testATapOnAWindowReachesItsHandlerAtItsPlaceInTheWindow` |
| a window past the right edge is shown against it | `testAWindowPlacedPastTheScreensRightEdgeIsShownAgainstItAndATapCountsFromWhereItIsShown` |
| keys typed are key events | `testTypingReachesAScriptThatAskedForTheKeyboard` |
| turning the device is a resize | `testTurningTheDeviceWidensTheScriptsScreen` |
| Home and back is minimize then restore | `testLeavingAndReturningMinimisesAndRestoresAScriptWithAScreen` |
| `ARestartInPlaceLeavesNothingBehind`: nothing left behind | `testARestartInPlaceLeavesNoWindowPlaceOrKeyboardBehind` |
| a restart while the last script starts | `testARestartThatComesWhileTheLastScriptIsStillStartingEndsItAllTheSame` |
| `BackAndTheSavedPlace`: Back moves the history | `testSwipesFromTheEdgesMoveTheScriptsHistoryBackAndForward`; Back leaving the app at the first place has no iOS counterpart |
| Back with unsaved work asks first | None: an iOS app is left by Home, which it cannot stop to ask |
| an app the system ended comes back at its place | `testAnAppIOSEndedComesBackAtThePlaceItWasOn` |
| `Browse`: a url opens another app | `testBrowseOfAUrlOpensItInSafari` |
| a file in the store opens a viewer on a copy | `testBrowsingAFileShowsItInAPreview` |
| a missing file is cannot-open | `testBrowsingAFileThatIsNotThereIsRefusedAndShowsNothing` |
| `TheAppsPorts`: a save survives the app ending | `testWhatAScriptSavesIsThereAfterTheAppIsEndedAndLaunchedAgain` |
| tcp://, http:// and tls:// to a server on the host | `testAScriptReachesAServerOnTheHostOverTcpHttpAndTlsWithARootTheTestSupplies`: the servers run in the test, with the test certificates' root handed to the Debug app |
| `TheDialogs`: a password is masked, OK answers it | `testAPasswordIsTypedIntoTheHostsOwnHiddenField` |
| Cancel on the password dialog | `testCancelOnThePasswordDialogAnswersNone` |
| Back on the password dialog | None: iOS has no Back |
| the colour from its hex field | `testAColourIsChosenInTheSystemsPickerStartingAtTheOneSuggested` |
| starts at /default, white without | that test and `testTheColourPickerStartsAtWhiteWithoutASuggestion` |
| the value slider to its end is black | None: iOS's picker is the system's, whose sliders are not JEBOL's |
| Cancel on the colour dialog | `testSwipingTheColourPickerAwayAnswersNone` |
| `TheExamplesInTheApp`, all five | the five `…GuiExamples…` and `…Examples…` tests |
| `ThePicker`: a pick read, a write reaching the user's file | `testAFilePickedIsReadAndWrittenAtItsPathAndStillReadsThereAfterTheAppIsEndedAndLaunchedAgain` |
| a pick read again after a relaunch | the same test |
| a save naming a new file | `testAFileSavedThroughThePickerIsWrittenWhereItWasPut` |
| a folder listed and walked | `testAFolderPickedIsListedAndAFileTheScriptMakesInItIsThereWhenItIsPickedAgain` |
| a picker backed out of | `testCancellingTheDocumentPickersAnswersNone` |
| `ALocationReachesTheExampleApp`: allowed | `testAScriptReadsWhereTheDeviceIs` |
| the user saying no | `testTheUserSayingNoToLocationIsCannotOpen` |
| location switched off | None: a test cannot switch the simulator's location services off |
| `ANotificationIsShownAndClicked`: clicked and heard | `testTappingAScriptsNotificationIsHeardAsAClick` |
| swiped away is close | `testANotificationClearedFromNotificationCentreIsHeardAsClose` |
| a click after the app quit starts it | `testATapOnTheNotificationOfAnAppThatHasEndedStartsItAndItsScriptHearsTheTap` |
| refused is cannot-open | None: `resetAuthorizationStatus(for:)` has no resource for notifications, and only the first test in a run is asked |
| `ACameraReachesTheExampleApp`: cameras listed | hosted `testTheSimulatorListsNoCameraAndOpensNone`, with none to list |
| started, frames and a photo; refused | None: the simulator has no camera (decision 90) |
| `AForegroundServiceKeepsTheScriptRunning` | None: the simulator has no `BGTaskScheduler` (decision 90) |
| `AnAppOfOnesOwn`: installed under its own identity, version and label | `testTheExampleAppJebolDevtoolsPackagedIsInstalledUnderItsOwnIdentityVersionAndName`, the example packaged by `packageIos` and installed before the tests |
| it runs its own script and hears a tap on its button | `testTheExampleAppOpensFromItsIconRunsItsOwnScriptAndHearsATapOnItsButton`, its printing read from the unified log by `ios/script-log-server.py` |
| its reminder shown and a tap on it heard | `testTheExampleAppsReminderIsShownUnderThePermissionItsAppRebUsesAndATapOnItIsHeard` |
| `TheSiteInChrome`: the site, a swipe moving its history | `testSafariOpensTheShippedSiteAndASwipeFromTheScreensEdgeMovesTheSitesHistory`, the site served by the test and opened in the simulator's Safari |

Safari takes a drag from the left edge as back only when it is quick. A probe
dragged five ways from the second place: from the edge at 3000 and at 1500
pixels a second Safari went back; at 300, and with XCTest's `swipeRight` on
the page or on Safari, and at XCTest's own `.fast` (750), it stayed. The
site was not at fault: Safari's Back button, tapped instead, took it back
each time. The test drags at 3000, and if the site does not go back it says
whether the Back button was enabled and whether tapping it worked.

The app writes the running script and its place to `JEBOL-resume.json`,
beside the files folder, each time either changes. An app iOS ended comes
back with that script running at that place, through
`jebol_engine_submit_at`, which carries the place in front of the source in
the one mailbox message; the engine reports each place a script goes to as
`JEBOL_BRIDGE_PLACE`. A user who swipes the app away comes back at the place
too, where Android starts afresh: forgetting the file when iOS reported the
scene discarded (`application(_:didDiscardSceneSessions:)`) forgot it in the
tests as well, whose launches that ignore saved state leave sessions behind
that a later launch hears of as discarded. A launch given `-ApplePersistenceIgnoreState YES` does not resume, and every
app test passes it but the relaunch of the one test that checks resuming.

The first version kept the two in SwiftUI's scene storage. In the tests'
simulator it was not dependable: in a full run, iOS wrote no saved session
for the scene when the app went to the background, only an empty list of
known sessions, though it did in a short run of the same test, and five full
runs did not find why.

A dismissal, like a click, that comes while no script is listening for
notifications is held for the next script that opens `notification://`;
Android holds only clicks and drops such a dismissal. Android's swipe comes
while its script still runs, under the shade pulled over the app. On iOS,
Notification Centre pulled over the app sends it to the background, which
stops the script, so a dismissal never finds one running: the script started
when the app comes back hears it. In the tests' simulator a tap on a
notification in Notification Centre neither opens the app nor clears the
notification; View, from a swipe to the left, shows it larger, and a tap on
that opens the app, so the test of a tap after the app ended goes that way.

The Debug build alone reads `JEBOL_TRUST` from its environment and writes it
beside the files folder as `JEBOL-trust.pem`, whose certificates every run
then trusts beside the system's; the Release build removes the file and never
writes it. `run-app-in-simulator.sh` builds the host server's identity from
the project's test certificates on the Mac and hands its folder to the UI
tests as `JEBOL_HOST_TLS`.

`-PonlyTesting=Target.Class.method`, several separated by colons, runs only
those app tests, for a try of one test in a couple of minutes:
`ci try-mac --outside-session -p ios simulatorAppTests
-PonlyTesting=JebolUITests.JebolAppUITests.testAnAppIOSEndedComesBackAtThePlaceItWasOn`.
The hosted unit tests pass `--no-autorun` to avoid a launch-time script
competing with their own submissions; the UI tests launch the normal app.
No signing identity or development team is stored in the project.
The app and tests target ARM64, like the native simulator archive, rather
than Xcode's default of also building Intel simulator code. Opening the
project in Xcode uses the archive under `ios/build/device` or
`ios/build/simulator` for the selected SDK; build that archive with Gradle
first, or override `JEBOL_NATIVE_LIBRARY` as the Gradle app tasks do.
`compileDeviceApp` builds a separate ARM64 archive against the device SDK
and an unsigned Release bundle under `ios/build/app-device`; a simulator
archive is not a device archive even though both are ARM64. This is only a
compilation check. Execution and validation are simulator-only: the owner
will never have an iPhone available, and no phone, pairing or signing
identity is to be requested (decision 90). Device memory limits, jetsam and
hardware-only behaviour remain unverified, not future hardware requests.

`with-simulator.sh` owns the temporary device for both runners. The command
line and runtime checks keep theirs unbooted and use `spawn --standalone`,
preserving the workaround for PosterBoard's first-boot crash. Only UI
tests boot a device, because those need the actual iOS UI, and that device
is made once and kept (`jebol-app-kept`), which saves creating one each run.
`run-app-in-simulator.sh` uninstalls the app from it before every run, so
each run starts without the last one's files, saved scene state or answered
permission questions: the kept app had built up saved scene sessions from
every earlier try, and which of them a launch restored depended on the tries
before it. It also empties the device's On My iPhone files, which no
uninstall touches, and makes one folder there, `jebol-tests`: the pickers
had filled the top folder with each run's files until the one a test looked
for was off the screen, and iOS will not pick the top folder itself, so
Open there did nothing. After the tests it prints the app's own unified log
for the run, all but what scripts printed, as `app log:` lines, and keeps it
as `app.log` beside the results: the app reports what iOS refused it there and
nowhere else. The alarm banner test failed in three full runs of nine, never in
a short one, because iOS refused the alarm's notification: "Repository could
not save notification. Source is not authorized", just after the same
request for authorisation had answered granted. The cause was the uninstall
before the run. The notification service is in SpringBoard, which at each boot
makes a data provider for every app it has settings for, logging "Create
default data provider" and then "Did create default data provider". The script
uninstalled the app about a second after the boot. When the uninstall came
between those two lines, SpringBoard dropped the app's local notification
client and did not make one when the app was installed again, so it refused
every notification with a trigger until the next boot, logging "Dropping
records because local client does not exist". Notifications shown at once do
not need that client and still worked. The kept device's log of 18 and 19
December 2026 shows this in all five boots that refused an alarm, and in none
that took one. The script now restarts the device after uninstalling, so
SpringBoard starts without the app. The run also prints the notification
service's errors, its authorisations and any missing client, and, when the app
logs a refused alarm, everything the service logged about the apps in the
thirty seconds before; the test prints Notification Centre if the notification
is not there.

An alarm iOS refuses is now the script's error, as on the desktop: `notify`
waits on the engine's thread for iOS's answer, through the authorisation prompt
if there is one, and `IosWakeScheduler` throws `Unreachable`, which `alarm`
raises as `no-service`, "iOS refused the alarm ring, which is not present".
`WokenBackground` keeps an alarm only after the system has taken it, as the
desktop's `KeptBackground` does, so a refused one is not on the schedule.
Before, the refusal went to the log alone and the script's `alarm` answered as
if it were set. Android cannot refuse one: `AlarmManager` falls back to an
inexact alarm, which the script sees as `inexact`.
It does not stop PosterBoard crashing: the wallpaper app stopped on an
assertion of its own on later boots of the kept device too, as on a new one,
and the "quit unexpectedly" dialog that put on the CI Mac failed every Mac
stage of runs 72 to 75. Those crashes often write no report file. The app tests
put Xcode's derived data in that device's internal-disk folder, not
on the Mac's external drive, and keep the result bundle under
`build/test-results/iosApp`. The device is shut down and its derived data
deleted on exit; the device itself stays. The CI Mac also shows no crash
dialog, so a crash of this kind there leaves a report and nothing on the screen.

`RuntimeModel.picture` holds the newest picture of the current run, as the
message's bytes, and `RuntimeModel.drawing` the same picture decoded. A new
run clears both, and a picture of any other run is ignored, so an old run
can never replace a newer run's picture. A run offers its picture when it
ends, even when it is stopped, and when WAIT takes the screen's events, so
a stopped run's picture can arrive after the next run has started; a hosted
test proves it is ignored.

`Drawing.swift` decodes the drawing message into Swift values, and refuses
a call or path step it does not know rather than skipping it.
`PictureRenderer` replays them on a Core Graphics context, following the
page's `jebol-paint.js` step for step: each call is clipped to its
rectangle and clip shape, given its opacity and transform, then filled,
stroked, pictured or written. The domain sends a picture already scaled to
the size it is drawn at, so the replay draws it without smoothing, after
premultiplying its straight RGBA octets into a format Core Graphics draws.
Text is written with Core Text in the carried font; an
italic piece is slanted by twelve degrees and a bold one stroked, as the
font has only its regular face.

`SurfaceView` is the surface: a `UIView` that replays the current drawing in
`draw(_:)`, at the screen's own scale, and reports its own size in points as
the viewport whenever its layout changes it. It turns touches into pointer
lines, a hardware keyboard's named keys into key lines, and, while its run
wants typing, becomes first responder through `UIKeyInput` so the software
keyboard's text and backspace arrive as typed and key lines. It reports how
much of it the keyboard covers; the app ignores the keyboard's safe area so
the surface is not also shrunk, and the screen raises what is typed into
itself, as it does on Android.

iOS has no system back gesture, so the surface runs edge to edge and
recognises a swipe of at least 60 points from the left edge as back and
from the right edge as forward, as a browser on the phone does. The edge
pan cancels the touches it takes, so the script hears `cancel` rather than
a tap.

Leaving the app while the current run shows a picture hides the surface
rather than stopping the run, and returning shows it again, so a GUI script
keeps its state across the home screen as it does on Android. A run with no
picture is still stopped on leaving and started again on return, as the
minimal host always did.

The app carries `examples/r3-gui`. Launched with `--example r3-gui`, it
copies the example into its files folder and runs its `main.reb`, which
loads its two layouts from beside it. The UI tests drive it as the web's
and Android's tests do: the example prints where its slider is and its
value as it changes, and a drag across the slider must change the value.
Further UI tests prove a red gob lands on the surface at its size, that a
tap reaches the script at the point it landed, that typing reaches a script
that asked for the keyboard, that the two edge swipes move a script's
history, that leaving and returning minimises and restores a script with a
screen, and that turning the device on its side widens the script's
screen gob. A plain window hears no `resize` when the view turns: on every
platform only a resizable or maximised window is refitted to a new view.

`RenderingTests` holds the replay to the same bar as Android's renderer.
`writeParityScenes` writes the parity scenes and Java2D's pictures of them
from the core's test fixtures into `ios/build/generated/parity`, which the
test bundle carries. Each scene runs through the native engine, the picture
it sends is rendered on white at one pixel a point, and `PixelAgreement`'s
rule, ported to Swift, must hold: nothing differs inside a shape, and at
most 2.5% of the pixels differ on an edge. The label scenes check that text
is centred, spaced, wrapped and shadowed where the measurement put it.
Further tests pin what the scenes do not: a picture's octet order and the
way up it is drawn, a picture's pixel and a colour each seen half through, both fill rules on a star, a
point being two pixels on a screen of scale two, a transform and a clip.

The first successful app run on the Mac passed eight hosted Swift/runtime
tests and three XCUITest cases. The device SDK also built the unsigned
Release app; that is a build check, not a signed-phone run.

## J2ObjC

J2ObjC (Google, Apache 2.0) translates Java source to Objective-C, one class
for each class, and runs on a port of Android's JDK library built on Apple's
Foundation. It was tried on 2026-12-13, after the TeaVM spike, on the same
Mac.

### Getting it built

- **No binary release.** The newest release, 3.1, is a pre-release from
  August 2025 with no downloads, so J2ObjC is built from source. Commits still
  land every few days.
- **Its build needs Maven 3.** Maven 4 is still a release candidate.
- **Its own runtime does not compile with Xcode's clang 21 as shipped.** A
  newer warning, `-Wimplicit-const-int-float-conversion`, is an error under
  its `-Werror` in generated ICU code (`PluralRules.m`). The build goes
  through with `WARNINGS` overridden on the `make` command line.
- **Limiting the architectures** to `macosx64` and `simulator64` (Apple
  Silicon macOS and simulator) keeps the build short.

### Getting the core through

J2ObjC compiles against its own JDK library, which is Android's at roughly
Java 11 level. Java 21 language features translate (records, switch patterns,
sealed types). Library additions from Java 12 on do not exist. Compiling the
core with `javac --system <j2objc>/dist/lib/jre_emul_module` lists them all
(484 errors):

| Missing | Uses |
| --- | --- |
| `getFirst()` (sequenced collections, Java 21) | 351 |
| `Math.clamp` (Java 21) | 35 |
| `getLast()`, `removeFirst()`, `removeLast()`, `reversed()`, `SequencedSet` (Java 21) | 25 |
| `Path.of` (Java 11, absent here) | 5 |
| `FileTime.toInstant`, `Math.ceilDiv`, `BigInteger.TWO` (private here), `PSSParameterSpec.TRAILER_FIELD_BC` | 8 |

The rest of the 484 are errors that follow from these. The same additions are
what Android 13 lacks, which keeps the Pixel 4a out (goal 19). Rewritten in a
copy of the source, the core translated in 4.3 s to 995 Objective-C files
(25 MB) and compiled without errors.

Some gaps show only when the code runs: `StringBuilder.isEmpty()`
(`CharSequence`, Java 15) is declared, so it compiles, but the runtime has no
implementation, and calling it terminates the program. A category on
`JavaLangAbstractStringBuilder` supplies it.

Resources are files beside the executable, not built in. The full runtime
needs `-ljre_emul`; passing `-ObjC` to `j2objcc` makes it link only the core
runtime.

### Result

| Build, on the Mac | `1 + 2` | Additions | Objects |
| --- | --- | --- | --- |
| TeaVM C | 0.27 s boot | 1.8 s | 2.2 s |
| J2ObjC, manual reference counting | 0.33 s boot | 9.1 s, 8.9 GB peak | 4.7 s, 5.2 GB peak |
| J2ObjC, ARC (`-use-arc`) | 0.40 s boot, 253 MB peak | 12.2 s, 6.5 GB peak | 6.2 s, 4.1 GB peak |

J2ObjC frees memory by reference counting. Temporaries handed back by its
runtime wait for an autorelease pool to drain, and nothing in the evaluator
drains one during a run, hence the gigabytes. J2ObjC's `@AutoreleasePool`
annotation could drain one per step. That would not help with the second
problem: objects in a reference cycle are never freed. A script makes cycles
all the time (`o/s: o`, a function bound to the context that holds it).
J2ObjC's remedies, `@Weak` and `cycle_finder`, suit code whose object graph
is fixed when it is written, not a script's data. iOS kills an app that goes
over its memory limit without warning, so an interpreter that leaks whatever
cycles its scripts make cannot stay under the limit.

## The route

TeaVM's C backend, without coroutines (decision 89). It is faster, its
memory has a ceiling and it collects cycles. Its cost is the work J2ObjC
would have saved:

- **One thread.** No other thread may touch TeaVM's objects, and iOS's main
  thread must not block. So JEBOL runs on a thread of its own, one
  interpreter at a time, and touches, camera frames, location and lifecycle
  events go to it through a queue, while draw lists come back. "How JEBOL
  lives in an iOS app", above, says how.
- **A C bridge.** Swift calls a few exported C functions and passes bytes; it
  does not see JEBOL's classes.
- **Adapters in C.** Files, digests, character sets, images, sockets and TLS
  are done. TLS is Network.framework's, in `ios/src/main/c/jebol_tls.c`:
  each secure connection is opened whole and pumped through a socketpair
  that `NativeSockets` polls like any socket. The core's own certificate
  authority judges the chain the server sent, which
  `sec_protocol_metadata_access_peer_certificate_chain` returns; the chain
  `SecTrustCopyCertificateChain` returns is the one Apple's evaluation built,
  and judged from that one, a chain the test root vouches for was refused in
  the simulator. Decision 91 has the rest.

## The probes

The probe lives in `spikes/teavm-c`, which is ignored by git and excluded
from the IDE's index. It holds the main class, the plugin (clone, entropy and
blocking calls), the file and digest adapters, `probe_digests.h` and
`probe_home.c`. Beside it are `build-each-file.sh`, `run-suite.sh` (the JVM
or native) and `run-suite-in-simulator.sh`. `spikes/j2objc` holds the J2ObjC
source rewriter, the compatibility class and the `isEmpty` category. The
probe has since become `ios/`'s build: `compileNative` compiles TeaVM's C a
file at a time with `ios/compile-c.sh`, and `nativeSuite` runs
`ios/run-suite.sh`. CI runs it on Linux on every push.

**A TLS client that never shakes hands is cancelled after thirty seconds** in
`accept_connection`, since each holds three descriptors. The time is fixed: the
`handshake-time` of a `tls` server does not reach Network.framework's listener.
`run-tls-checks.sh` runs `silent-client.r3` for it.

**JEBOL's own C runs under the address and undefined-behaviour sanitizers** in
`nativeRuntimeTests` on Linux. `compile-runtime-checks.sh` links those copies ahead of
the engine's library.
