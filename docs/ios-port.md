# iOS: compiling the core to native code

iOS forbids JIT compilation, so JEBOL has to arrive on iOS as machine code built
ahead of time. This page records what each route was found to cost. The first
spike, on 2026-12-13, took TeaVM's C backend all the way to the iOS simulator.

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
  | `-Wno-error=int-conversion` | TeaVM's C for `Molder.renderImage` reuses one variable for an integer and a pointer, which gcc 14+ and clang reject |
  | `-Wno-error=incompatible-pointer-types` | TeaVM passes an `Address` as `int32_t*` to C functions that take other pointer types |

- **The heap.** The default starting heap (1 MB, growing as needed) works once
  the clone defect below is worked around. A `maxHeapSize` of 2048 or more
  overflows to a negative number in `teavm_initHeap`, so the largest usable
  maximum is 2047 MB.

### TeaVM defects, and how each was worked around

| Defect | Effect | Workaround |
| --- | --- | --- |
| `Object.cloneLowLevel` sizes an array's elements with `RuntimeClass.isPrimitive(cls)`, which asks about the array class, not `cls.itemType` | Cloning a `byte[]` copies 8 bytes per element and writes past the new array, so the heap is corrupted. With a 1 GB starting heap the excess usually fell on free space, which hid it | A `ClassHolderTransformer` in the build's plugin replaces the method's body with a call to a corrected copy |
| `SecureRandom.nextBytes` uses the browser's crypto | No randomness on C | The same plugin replaces it with a call to `arc4random_buf`, through `@Import`. That function exists in glibc and in the iOS SDK; `getentropy` is not in the iOS SDK |
| `Path.relativize` mishandles a path that starts with the other, and the root | `IndexOutOfBoundsException` | The file port computes relative paths from the names itself |
| `teavm_file_homeDirectory` reads `getpwuid(getuid())->pw_dir` without checking for `NULL` | Every iOS program crashes the first time it reads any system property, because an iOS process's user is not in the password database | A `getpwuid` linked into the executable asks the real one first and otherwise returns `$HOME` |
| `Inflater` in raw mode (`nowrap`) needs the extra dummy input byte that Java's `Inflater` documents; the JDK copes without it | `decompress ... 'deflate` and gzip fail on some streams | Not yet fixed: `Encodings.inflate` should pass the byte, which the documented contract asks for on every platform |
| No UTF-16LE charset | `UnsupportedCharsetException` | Not yet handled |
| No `MessageDigest`, `FileChannel`, `System.getenv()` or `ConcurrentHashMap.newKeySet()` | The JVM adapters do not compile | iOS needs its own adapters anyway; see below |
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

The probe used:

- **Files:** a copy of `FileSystemPort`, with `writeAt` using
  `RandomAccessFile` in place of `FileChannel`, a synchronised `HashSet` in
  place of `newKeySet`, and its own `relativize`.
- **Digests:** a small C header that calls CommonCrypto on Apple and OpenSSL
  elsewhere. Every method `JvmDigests` offers matched the JVM, keyed digests
  included. CommonCrypto has no SHA-3, which JEBOL could supply from its own
  pure-Java `Sha3`, as `JvmDigests` does.
- **Environment:** a fixed map, since `System.getenv()` is missing.
- **Machine:** `PropertiesMachine` reports `os.name` as `TeaVM`, so Rebol's
  `system/platform` is `TeaVM`, and tests guarded for Linux or macOS are
  skipped. iOS needs a machine port of its own.
- **Crypto ciphers:** the web build's stand-ins, which refuse. That is the
  same gap the web build has; on iOS it would be CommonCrypto and Security.

### What differs from the JVM

The 12 files that differ between native Linux and the JVM:

| Files | Cause |
| --- | --- |
| `crypt-port-test`, `crypt-port-ccm-test`, `crypt-port-gcm-test`, `crypt-test`, `rsa-test`, `dh-test` | The crypto stand-ins refuse |
| `compress-test`, `port-test` | Raw inflate (above) |
| `series-test`, `unicode-test` | No UTF-16LE charset |
| `file-test` | `system/platform` is `TeaVM`, so its Linux-only tests are skipped |
| `protect-test` | A JEBOL defect, on the JVM too, since fixed: binding a block to an object that had hidden one of its words threw `IllegalStateException` from `Context.contextHolding` ("no context holds "f"; ask knows() first") when nothing above the object held the word. R3 leaves such a word as it was. Rebol's harness reached it and JEBOL's own grading did not |

### Running it in the simulator

`xcrun simctl spawn <device> <executable> <args>` runs a command-line
executable in a booted simulator, without building an app. Two things to know:

- The executable must be on the Mac's internal disk, for example in the
  device's own `data/tmp`. On an external volume, macOS asks for permission
  before the simulator's loader may open it, and the run blocks on a prompt
  only someone at the Mac can answer.
- A crash leaves a report in `~/Library/Logs/DiagnosticReports/`, with the
  crashing function named.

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
  events go to it through a queue, while draw lists come back. Goal 3 says
  how.
- **A C bridge.** Swift calls a few exported C functions and passes bytes; it
  does not see JEBOL's classes.
- **Adapters in C.** Files and digests were done in the spike. Sockets, TLS,
  ciphers and UTF-16 remain, through Apple's C APIs and `@Import`.

## The probes

The probe lives in `spikes/teavm-c`, which is ignored by git and excluded
from the IDE's index. It holds the main class, the plugin (clone, entropy and
blocking calls), the file and digest adapters, `probe_digests.h` and
`probe_home.c`. Beside it are `build-each-file.sh`, `run-suite.sh` (the JVM
or native) and `run-suite-in-simulator.sh`. `spikes/j2objc` holds the J2ObjC
source rewriter, the compatibility class and the `isEmpty` category. If this
route is taken, the probe becomes `ios/`'s build rather than being rewritten.
