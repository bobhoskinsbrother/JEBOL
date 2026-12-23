# Writing an extension

An extension is how a Java program adds its own words to JEBOL. A script calls
them like any other REBOL function. This guide shows how to write one, a step
at a time, with an example for each step. Every example here was run against
JEBOL 3.22.5, and the output shown is what it printed.

It follows the shape of R3's own hosted extensions. Under the bonnet, JEBOL
loads yours with Rebol's `load-extension/dispatch` and `load-ext-module`, as
R3 loads one. So the words behave the way an R3 extension's words behave.

---

## 1. The smallest extension

An extension has a name, a version, and one or more commands. A command is
a word, a REBOL spec, and the Java that runs when a script calls the word.

```java
import org.jebol.application.*;
import org.jebol.domain.value.*;
import java.util.List;

Extension greeter = new Extension("greeter", "1.0.0", List.of(
        new ExtensionCommand("greet", "{Says hello.} who [string!]",
                call -> StringValue.of("hello " + ((StringValue) call.arguments().getFirst()).text()))));

Interpreter interpreter = new JavaHost().withBounds(Bounds.standard().add(greeter));
```

The script can now call it:

```
>> greet {world}
== "hello world"
```

That is the whole of it. The rest of this guide is what you can put inside a
command, and what happens around it.

---

## 2. Writing a command's spec

The spec is a REBOL function spec, text as a Java string without its
outer brackets. Put REBOL strings in braces, `{...}`, so nothing in Java
needs escaping.

| You want                      | Write                              |
|-------------------------------|------------------------------------|
| Help text                     | `{Says hello.}` first              |
| An argument of any type       | `value`                            |
| An argument of some types     | `who [string! file!]`              |
| Help text for an argument     | `delay [integer!] {Milliseconds.}` |
| A refinement                  | `/loud`                            |
| A refinement with an argument | `/times count [integer!]`          |
| No arguments                  | `""`                               |

JEBOL checks the arguments against the spec before your Java runs. A script
that passes the wrong type gets REBOL's own error, naming the word, the
argument and the type it got:

```
>> e: try [timer-elapsed 5] reduce [e/id e/arg1 e/arg2 e/arg3]
== [expect-arg timer-elapsed timer #(integer!)]
```

So your Java can cast an argument to the type the spec allows without
checking it again.

The script sees your spec, and `help` shows it:

```
>> spec-of :timer-alarm
== ["Wakes a port after a delay." port [port!] delay [integer!] "Milliseconds."]
>> type? :timer-alarm
== #(command!)
```

A command's datatype is `command!`, as an R3 extension's words are.

---

## 3. What your Java gets, and what it answers

Your command's Java is a function from a `Command` to a REBOL value:

```java
call -> IntegerValue.of(42)
```

The `Command` holds:

| Call                                       | Gives you                                                           |
|--------------------------------------------|---------------------------------------------------------------------|
| `call.arguments()`                         | The arguments, in the order of the spec, as REBOL values; a refinement's arguments are there only if the script used it |
| `call.refinements()`                       | The refinements the script used, without their slashes              |
| `call.evaluate(block)`                     | A block the script gave you, evaluated in the script's interpreter  |
| `call.makeHandle(kind, object)`            | A handle carrying a Java object, to give to the script (section 5)  |
| `call.unwrap(handle, Class)`               | The Java object a handle carries (section 5)                        |
| `call.failure(category, id, arguments...)` | An error to throw (section 4)                                       |
| `call.network(address)`                    | The host's network, if the script may use it (below)                |
| `call.waitUntil(finished)`                 | A wait for work on another thread (below)                           |
| `call.wake()`                              | The end of that wait's pause, from any thread                       |
| `call.postbox()`                           | The interpreter's postbox, for work that finishes later (section 6) |
| `call.registerCompression(name, method)`   | COMPRESS and DECOMPRESS use your method under that name, as `RL_REGISTER_COMPRESS_METHOD` makes them |
| `call.restoreBuiltInCompression(name)`     | COMPRESS and DECOMPRESS go back to the built-in method of that name |
| `call.readSystemField(field, deeper...)`   | What `system/field/...` holds in this interpreter                   |
| `call.canonicalSpellingFor(word)`          | The word's canonical spelling, the first R3 interned, as `RL_WORD_STRING` gives it |
| `call.writeLine(text)`                     | A line on the interpreter's output, where a C extension's `printf` would go |

**Arguments arrive as REBOL values, not Java ones.** A `file!` arrives as a
`FileValue` and a `string!` as a `StringValue`, so you can tell `%a.txt` from
`"a.txt"`. A block arrives as a block. Read them with their own methods:

```java
String text = ((StringValue) call.arguments().get(0)).text();
long number = ((IntegerValue) call.arguments().get(1)).magnitude();
boolean loud = call.refinements().contains("loud");
```

**Answer with a REBOL value.** The common ones:

| To answer             | Write                                                               |
|-----------------------|---------------------------------------------------------------------|
| An integer            | `IntegerValue.of(42)`                                               |
| A string              | `StringValue.of("text")`                                            |
| A file                | `FileValue.of("made.txt")`                                          |
| A url                 | `UrlValue.of("http://example.com")`                                 |
| A block               | `BlockValue.of(IntegerValue.of(1), IntegerValue.of(2))`             |
| none                  | `NoneValue.none()`                                                  |
| Nothing at all        | `UnsetValue.unset()`                                                |
| One of your arguments | `call.arguments().getFirst()`                                       |

**Reaching the network.** Open connections through `call.network(address)`, not
with Java's own sockets. `address` is the REBOL value the script gave you,
usually a url. The call raises `no-service` if the host did not grant the
network, and `security` if SECURE's `net` policy refuses that address. Take any
password out of the address first, because the error and SECURE's question both
show it.

```java
CommandNetwork network = call.network(call.arguments().getFirst());
NetworkPort.Connection connection = network.port().connect("127.0.0.1", 5432, events);
Optional<CertificateMistrust> mistrust = network.judge("db.example.com", chain);
```

`judge` checks a server's certificates as JEBOL does for https, and is empty when
they are trusted and name that host. It needs the host's certificates grant.

**Waiting for another thread.** Do slow work on a thread of your own and wait for
it with `call.waitUntil`, which takes a question and returns when the answer is
true. Call `call.wake()` from your thread when the work is done; without it the
question is asked again every 50 milliseconds.

```java
AtomicReference<String> answer = new AtomicReference<>();
Thread worker = new Thread(() -> {
    answer.set(fetchSlowly());
    call.wake();
});
worker.start();
call.waitUntil(() -> answer.get() != null);
return StringValue.of(answer.get());
```

If the script reaches its time limit, is cancelled or is halted with Escape,
`waitUntil` throws. Let that exception go, and use `finally` to stop your own
work.

---

## 4. When a command fails

There are two ways to fail, and the script sees each one differently.

**On purpose, with a REBOL error.** Throw what `call.failure` makes. Give the
category, the error's id from Rebol's catalogue, and its arguments:

```java
if (delay < 0) {
    throw call.failure(ErrorCategory.SCRIPT, "out-of-range", call.arguments().get(1));
}
```

```
>> e: try [timer-alarm a -5] reduce [e/id e/arg1]
== [out-of-range -5]
```

A script handles this exactly as it handles the same error from a built-in.
`ErrorCategory` holds Rebol's categories: `SCRIPT`, `MATH`, `ACCESS`,
`COMMAND`, `USER` and the rest.

**By accident.** Anything else your Java throws becomes `command-fail`,
carrying the exception's message:

```
>> break-the-host
** Command error: "the host fell over"
```

A script can catch it with `try`, like any error. JEBOL never lets a Java
exception escape into the host from a script.

---

## 5. Giving the script a Java object: handles

A script can't hold a Java object directly. Give it a handle instead. A
handle carries your object, and the script can pass it back to you but not
look inside.

First declare the kind of handle, naming the class it carries:

```java
.withHandleType(new HandleType("timer", Timer.class))
```

Then make one in a command, and read it back in another:

```java
new ExtensionCommand("timer-start", "{Starts a timer and answers it.}",
        call -> call.makeHandle("timer", new Timer(System.nanoTime()))),

new ExtensionCommand("timer-elapsed", "{Milliseconds since the timer started.} timer [handle!]",
        call -> {
            Timer timer = call.unwrap(call.arguments().getFirst(), Timer.class);
            return IntegerValue.of((System.nanoTime() - timer.startedAt()) / 1_000_000);
        })
```

```
>> t: timer-start
== #(handle! timer)
>> t/type
== timer
>> integer? timer-elapsed t
== #(true)
```

If a script passes a handle of another kind, `unwrap` refuses it for you:

```
>> e: try [timer-elapsed ecdh/init none 'secp256r1] e/id
== invalid-handle
```

**Closing.** If your object is `AutoCloseable`, it is closed with the interpreter
that made its handle, when the host calls `Interpreter.close()`. Use this for a
connection, a file or a thread that a script may leave open. Objects are closed
newest first, after the script's own ports. The interpreter does not keep the
object alive: one the script has dropped may be collected first, so do not rely on
this alone to save data. An exception from `close` is ignored.

**Fields and mold.** What a handle holds can give it fields a script reads and
sets by path, as an R3 extension's `get_path` and `set_path` do: implement
`HandleFields`. `readField` answers a field's value, or empty for a field it does
not read; `writeField` answers `WRITTEN`, `NO_SUCH_FIELD` or `WRONG_TYPE`. The
errors are R3's own: a field it does not read is `invalid-path`, a field it will
not set is `bad-path-set`, and a value of the wrong type is `bad-field-set`
naming the field and the datatype. `/type` answers the handle's kind unless the
held object answers it first. Implement `MoldedInsideHandle` as well and a
handle molds as `#(handle! timer <its text>)`.

```java
record Timer(long startedAt) implements HandleFields {
    public Optional<Value> readField(String field) {
        return field.equals("started")
                ? Optional.of(IntegerValue.of(startedAt))
                : Optional.empty();
    }

    public FieldWriting writeField(String field, Value written) {
        return FieldWriting.NO_SUCH_FIELD;
    }
}
```

```
>> t/started
== 1730000000000
>> t/started: 0
** Script error: cannot set started in path t/started:
```

---

## 6. Work that finishes later: the postbox

Some work doesn't finish while the command runs: a photo being taken, a
location arriving, a timer going off. For that, an extension posts to the
interpreter's **postbox**. The postbox is safe to use from any thread. What
you post waits there until the script next calls `wait`.

Keep the postbox when the extension starts, and use it later:

```java
private final AtomicReference<Postbox> postbox = new AtomicReference<>();

// in the extension:
.startWith(postbox::set)
```

There are two things you can post.

### An event for a port

`post(port, "read")` wakes a script waiting on that port, as a port's own
input would.

```java
new ExtensionCommand("timer-alarm",
        "{Wakes a port after a delay.} port [port!] delay [integer!] {Milliseconds.}",
        call -> {
            PortValue port = (PortValue) call.arguments().get(0);
            long delay = ((IntegerValue) call.arguments().get(1)).magnitude();
            Thread.ofVirtual().start(() -> {
                sleep(delay);
                postbox.get().post(port, "read");
            });
            return port;
        })
```

The script needs a port to wait on. The extension can make a scheme for it
in its own REBOL (section 7). The port's `awake` decides what the event
means; answering `true` wakes the wait.

```
>> a: make port! alarm://
>> timer-alarm a 100
>> same? a wait [a 2]
== #(true)
```

The first two lines also print the port, which is left out here.
`wait [a 2]` waits for `a`, or two seconds, whichever comes first. It works
whether the event arrives before the `wait` starts or during it.

### A callback

`callBack(object, word, arguments, answer)` asks for a function in an object
to be called with those arguments. It runs on the script's own thread when
the script next waits, and its answer, or its failure, comes back to you:

```java
postbox.get().callBack(listener, "heard", List.of(StringValue.of("a shutter")),
        new Postbox.CallbackAnswer() {
            @Override
            public void answered(Value value) {
                // the function's answer
            }

            @Override
            public void failed(RuntimeException failure) {
                // what the function raised
            }
        });
```

```
>> listener: make object! [heard: func [what] [print join {heard } what]]
>> wait [system/ports/callback 2]
heard a shutter
```

This is how R3 carries callbacks too: as an event on `system/ports/callback`,
which runs `do-callback`.

---

## 7. Schemes and codecs

An extension can carry its own REBOL. It runs in the extension's module
after the commands are made, so it can use them. This is where you make a
scheme or register a codec, exactly the way Rebol's own files make `http`
and `png`.

**A scheme.** Here a `greet://` url reads through a command:

```java
.withScript("""
        sys/make-scheme [
            name: 'greet
            title: "Greetings"
            actor: [read: func [port] [greeting-for port/spec/host]]
        ]""")
```

```
>> read greet://world
== "hello world"
```

**A codec.** Here `decode 'shout` decodes through a command:

```java
.withScript("""
        register-codec [
            name: 'shout
            type: 'text
            title: "Shouting"
            suffixes: [%.shout]
            decode: func [data] [louder to string! data]
        ]""")
```

```
>> decode 'shout to binary! {quiet}
== "QUIET"
```

**A scheme with no actor**, only an `awake`, is all section 6's alarm needs:

```java
.withScript("""
        sys/make-scheme [
            name: 'alarm
            title: "Alarms"
            awake: func [event] [true]
        ]""")
```

---

## 8. Starting, and refusing to start

`startWith` runs once, as the extension is installed in each interpreter.
Use it to check that what the extension needs is there, and to keep the
postbox. If it throws, the extension is not installed:

```java
.startWith(postbox -> {
    if (!aCameraIsAttached()) {
        throw new IllegalStateException("no camera on this machine");
    }
    kept.set(postbox);
})
```

---

## 9. Adding it, and checking it went in

Add an extension to the bounds you build interpreters with:

```java
Bounds bounds = Bounds.standard()
        .add(timers)
        .add(camera);

Interpreter interpreter = new JavaHost().withBounds(bounds);
```

Every interpreter built with those bounds installs both, in the order you
added them. A task's interpreter is built with the same bounds, so it gets
them too. Adding an extension is the grant: an interpreter whose bounds
don't carry it has no such word.

Installing can fail. Ask what happened:

```java
interpreter.extensions();
// [ExtensionReport[name=timers, refusal=Optional.empty]]
```

`report.installed()` is true when it went in. Otherwise `report.refusal()`
holds the reason:

| Refusal          | Why                                                             | Example                                                                                                                |
|------------------|-----------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------|
| `already-used`   | A command has a name `lib` already holds                        | a command called `add`, `append` or `secure`                                                                           |
| `bad-extension`  | Something doesn't read                                          | a blank name, a version that is not a tuple like `1.0.0`, a spec with a missing bracket, or two commands with one name |
| `handle-exists`  | A handle kind another extension declared with a different class | two extensions both declaring `session`, holding different classes                                                     |
| `extension-init` | Your start step threw                                           | no camera on this machine                                                                                              |

```java
Extension clash = new Extension("clash", "1.0.0", List.of(
        new ExtensionCommand("add", "a b", call -> StringValue.of("mine"))));

new JavaHost().withBounds(Bounds.standard().add(clash)).extensions();
// [ExtensionReport[name=clash, refusal=Optional[already-used]]]
```

Installing is all or nothing. A refused extension leaves no word, no
module and no handle kind behind, even if most of its commands were fine.

**Names are first come, first served.** Every word in `lib` when an
interpreter is built is sealed: the natives, the actions, and Rebol's own
functions text in REBOL. An extension can't take any of those names.
Between two extensions that want the same name, the one added first wins.
The seal is only against extensions. A script can still write
`lib/add: func [a b] [...]`, as it can in R3.

**Where it lives.** An installed extension is a module, listed in
`system/modules` under its name. Its commands are words in `lib`:

```
>> select spec-of select system/modules 'timers 'version
== 1.0.0
>> same? import 'timers select system/modules 'timers
== #(true)
```

---

## 10. Keeping the commands in the module: a header

Give an extension a REBOL header, as an R3 extension's C declares one, and it
behaves as an extension R3 loads with `delay`. It waits in `system/modules`
until a script imports it, and its commands stay in the module:

```java
Extension store = new Extension("store", "2.0.0", List.of(
        new ExtensionCommand("open", "name [string!]", call -> ...),
        new ExtensionCommand("close", "shelf [handle!]", call -> ...)))
        .withHeader("REBOL [Title: {Rebol Store Extension} Name: store Type: module Exports: []]");
```

```
>> s: import 'store
>> s/open "top"
```

Because nothing reaches `lib`, a command may share a native's name: SQLite's
`open` and `close` do. The words the header's `Exports:` names reach `lib` on
IMPORT, and only those are checked against the seal, when the extension is
installed. Everything else in section 9 holds: the refusals, the report, and
all or nothing.

A command can also reach files and ask about handles without raising:

- `call.files().read(path)`, `write(path, octets)` and `describe(path)` go
  through the host's file port, from `what-dir`, as READ and WRITE do. They are
  refused without the files grant and checked by SECURE, and that refusal
  raises. A file the port cannot reach is an empty answer or `false`.
  `locationFor(path)` answers where a relative path lies now, so a later
  `change-dir` does not move it.
- `call.handleKind(value)` answers a handle's kind, any extension's or Rebol's
  own, and empty for anything else. Use it when the C answers its own failure
  for a handle of the wrong kind, as SQLite's does, rather than `unwrap`'s
  `invalid-handle`.

---

## 11. An extension in its own jar

An extension that should not be in every build, or that needs libraries, goes
in a jar of its own. The command line and the desktop app take it from the
classpath; a site takes it from the build. Decision 63 says why.
`extensions/sqlite/` is the worked example.

**An extension is not an optional part.** What only R3's Bulk product has lives
under `optional/` (decisions 74 and 99) and looks like an extension jar from
outside, but an optional part has no descriptor and no commands. It names a
provider in `META-INF/services`: an `OptionalCompression`, whose method is in
`system/catalog/compressions` from boot, or an `OptionalLibraryFile`, one of
Rebol's own files, loaded at boot as the core's are. Write an extension for
anything else; an optional part is only ever something R3's Bulk product has.
An extension that builds on one names it in `jvmLibraries`, as
`extensions/brotli` names `optional/brotli`.

**The project.** Add `extensions/<name>/build.gradle.kts`, include it in
`settings.gradle.kts`, and add the name to `extensionProjects` in the root
build so the gate runs its tests:

```kotlin
plugins {
    id("jebol-extension")
}

jebolExtension {
    name = "sqlite"
    version = "3.46.0.0"
    jvmProvider = "org.jebol.extension.sqlite.SqliteOnTheJvm"
    webProvider = "org.jebol.extension.sqlite.SqliteInTheBrowser"
    webAssets.from(fetchSqliteWasm, "src/web/jebol-sqlite.js")
}

dependencies {
    jvmLibraries("io.roastedroot:sqlite4j:3.54.1.0")
}
```

From that one declaration the plugin writes:

- `META-INF/jebol/extension.reb`, the descriptor, naming each setup's provider,
  the jvm setup's library jars and the web setup's assets;
- the jar's manifest `Class-Path`, from the same libraries, so the two cannot
  drift apart;
- for a web setup, `META-INF/services/org.jebol.application.WebExtensionProvider`
  and `META-INF/jebol/web-resources.txt`, the jar's resources for TeaVM.

`assembleExtension` puts `jebol-<name>.jar` and its libraries in
`build/jebol-extension/`. A web asset fetched from the internet is pinned with
`FetchVerifiedArchive`, by SHA-256. The library jars are pinned in
`libraries.sha256` beside the build file, in `sha256sum`'s format; a jar that is
not in it, or differs, stops the build. `scripts/known-vulnerabilities.py` asks
osv.dev about each of them, and is run by hand before a release.

**The providers.** A provider is a class with a public no-argument constructor
that builds the `Extension`. The jvm one implements `ExtensionProvider`; the web
one implements `WebExtensionProvider`, because a site finds it through
`ServiceLoader`, and TeaVM cannot look a class up by its name. Keep what differs
between the two behind an interface of your own, as `SqliteEngine` is, and
build the commands once.

**Running it.** JEBOL's own twelve are found when their folder is beside
`jebol-core` or `jebol-full`, because both name them in their manifest. Put any
other extension's jar on the class path; `java -jar` ignores `-cp`:

```sh
java --enable-native-access=ALL-UNNAMED -cp jebol-full-3.22.5.jar:my-extension/my-extension.jar org.jebol.adapter.cli.JebolLauncher script.r3
```

A jar whose descriptor does not read, that has no jvm setup, or whose provider
is not there is listed in `interpreter.extensions()` as `bad-extension`, and
everything else still starts. One whose name belongs to a module JEBOL carries, or
to an extension installed before it, is `already-used`. For a site, build the jar first, then name it:

```sh
./gradlew :extensions:sqlite:assembleExtension
./gradlew assembleSite -PsiteDir=my-app -Pextensions=extensions/sqlite/build/jebol-extension/jebol-sqlite.jar
```

A jar with no web setup fails that build and says so. Several jars are
separated by commas.

**Adding one to JEBOL's own.** Name it in `EXTENSIONS` in `buildSrc`, which the
two jars' manifests and `requires` in `app.reb` are made from, and in
`jebol-extensions` in `sys-load.reb`, from which `import` says which jar to add.
A test holds the two lists to each other. The nine R3 names are compiled into the
site too (`EXTENSIONS_THE_SITE_CARRIES`), since a page has no way to add a jar, and
the distribution carries those that need no library from outside JEBOL
(`EXTENSIONS_WITH_NO_OUTSIDE_LIBRARY`).

An extension can be written in REBOL alone: give it no commands, a header and a
script. `extensions/vault/` is one.

**Testing it.** The plugin gives the project `src/unitTest`,
`src/functionalTest` and `src/endToEndTest`, run by `unitTests`,
`functionalTests` and `endToEndTests`, which `allTests` runs and archives with
the rest, and a `src/testFixtures` that all three see. A test builds its
interpreter with the extension added, `Bounds.standard().add(new
MyExtension().provide())`, because the core's tests carry none. Its fixtures
are listed for `CarriedFixtures` as the core's are. The end-to-end tests get
`jebol.fullJar` and `jebol.extensionJar` to start the command line with and
without the extension, and `jebol.webBuild` and `jebol.webBuildWithExtensions`
for `ShippedRunner`, to drive a site with and without it; the browser
fixtures are `web/`'s test fixtures, and the interpreters a test builds stand
on the platform `PlatformUnderTest` finds, the desktop's on the JVM.

---

## 12. Testing an extension

Test it the way a script will use it: build an interpreter with it, run
REBOL, and look at the answer.

```java
class TimersTest {

    private final Interpreter interpreter = new JavaHost().withBounds(
            Bounds.standard().add(new Timers().extension()));

    private String answerTo(String source) {
        interpreter.defineFreshWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("it installs")
    void itInstalls() {
        assertThat(interpreter.extensions().getFirst().installed()).isTrue();
    }

    @Test
    @DisplayName("a timer starts and counts")
    void aTimerCounts() {
        assertThat(answerTo("integer? timer-elapsed timer-start")).isEqualTo("#(true)");
    }

    @Test
    @DisplayName("a negative delay is out-of-range")
    void aNegativeDelay() {
        assertThat(answerTo("""
                e: try [timer-alarm make port! alarm:// -5] e/id""")).isEqualTo("out-of-range");
    }
}
```

Section 13 lists the tests that cover each part of this guide. They are
good examples to copy from.

---

## 13. The whole worked example

This is the timers extension from the sections above, in one piece.

```java
import org.jebol.application.*;
import org.jebol.domain.eval.Postbox;
import org.jebol.domain.value.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public class Timers {

    record Timer(long startedAt) {
    }

    private final AtomicReference<Postbox> postbox = new AtomicReference<>();

    Extension extension() {
        return new Extension("timers", "1.0.0", List.of(
                new ExtensionCommand("timer-start",
                        "{Starts a timer and answers it.}",
                        call -> call.makeHandle("timer", new Timer(System.nanoTime()))),
                new ExtensionCommand("timer-elapsed",
                        "{Milliseconds since the timer started.} timer [handle!]",
                        call -> {
                            Timer timer = call.unwrap(call.arguments().getFirst(), Timer.class);
                            return IntegerValue.of((System.nanoTime() - timer.startedAt()) / 1_000_000);
                        }),
                new ExtensionCommand("timer-alarm",
                        "{Wakes a port after a delay.} port [port!] delay [integer!] {Milliseconds.}",
                        call -> {
                            PortValue port = (PortValue) call.arguments().get(0);
                            long delay = ((IntegerValue) call.arguments().get(1)).magnitude();
                            if (delay < 0) {
                                throw call.failure(ErrorCategory.SCRIPT, "out-of-range", call.arguments().get(1));
                            }
                            Thread.ofVirtual().start(() -> {
                                try {
                                    Thread.sleep(delay);
                                } catch (InterruptedException stopped) {
                                    return;
                                }
                                postbox.get().post(port, "read");
                            });
                            return port;
                        })))
                .withHandleType(new HandleType("timer", Timer.class))
                .withScript("""
                        sys/make-scheme [
                            name: 'alarm
                            title: "Alarms"
                            awake: func [event] [true]
                        ]""")
                .startWith(postbox::set);
    }
}
```

And a session using it:

```
>> t: timer-start
== #(handle! timer)
>> integer? timer-elapsed t
== #(true)
>> a: make port! alarm://
>> same? a wait [a timer-alarm a 100 2]
== #(true)
>> e: try [timer-alarm a -5] reduce [e/id e/arg1]
== [out-of-range -5]
>> e: try [timer-elapsed 5] reduce [e/id e/arg1 e/arg2 e/arg3]
== [expect-arg timer-elapsed timer #(integer!)]
```

---

## 14. Quick reference

| Class                                     | What it is                                                                 |
|-------------------------------------------|----------------------------------------------------------------------------|
| `Extension(name, version, commands)`      | An extension. `withScript`, `withHandleType` and `startWith` add the rest. |
| `ExtensionCommand(name, spec, behaviour)` | One word: its name, its spec without brackets, and the Java behind it.     |
| `Command`                             | What a command's Java receives (section 3).                                |
| `CommandNetwork`                          | What `call.network(address)` returns: `port()` and `judge(host, chain)`.   |
| `HandleType(name, class)`                 | A kind of handle and the class it carries.                                 |
| `Postbox`                                 | Where to post events and callbacks from any thread (section 6).            |
| `Bounds.add(extension)`                   | Adds it to every interpreter built with these bounds.                      |
| `Interpreter.extensions()`                | Whether each one was installed, and why not.                               |
| `ExtensionReport`                         | One extension's outcome: `installed()`, `refusal()`.                       |

The rules behind all of this are in `spec/embed.allium`, under "Extensions:
what a library adds", and `spec/natives.allium`, under "Extensions, from the
script's side".

---

## 15. Where the tests are

All of these are functional tests, in `src/functionalTest/java/org/jebol/application/`
unless the table says otherwise. Each test's `@DisplayName` says what it
checks, so a failure reads as a sentence. Run one class with, for example:

```
./gradlew functionalTests --tests 'org.jebol.application.ExtensionsFromTheSourceTest'
```

**`CommandsThatReachTheNetworkFromTheSourceTest`**: `call.network`, `judge`,
`call.waitUntil` and `call.wake` (section 3).

**`ExtensionsFromTheSourceTest`**: the host's side, through `Bounds` and
`Interpreter`. 62 tests in eleven groups.

| Group             | Covers                                                                                                                                                                                                                                                                                                   | Guide section |
|-------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| `CallingACommand` | calling by name; the `command!` datatype; the spec and its help text; `expect-arg` for a wrong type; refinements; values arriving and going back as REBOL values; `call.failure`; `command-fail` from a Java exception; `call.evaluated`; fifteen arguments allowed and sixteen refused as `bad-command` | 1, 2, 3, 4    |
| `WhereItLives`    | words in `lib`; the module in `system/modules` with its version; `import`; every interpreter with the same bounds getting it; none without it; `interpreter.extensions()`                                                                                                                                | 9             |
| `TheSeal`         | a native's name refused; one of Rebol's own functions refused; all or nothing; the first of two extensions winning; a script still able to assign into `lib`                                                                                                                                             | 9             |
| `Refusals`        | `bad-extension` for an unreadable spec, a version that is not a tuple, a blank name and two commands of one name; `extension-init`; `handle-exists`, and the same kind shared; an `Extension` missing a part refused when it is built                                                                    | 8, 9          |
| `ItsOwnRebol`     | a scheme made in the extension's REBOL; a codec registered in it                                                                                                                                                                                                                                         | 7             |
| `Handles`         | a handle going out to the script and back; a handle of another kind refused as `invalid-handle`                                                                                                                                                                                                          | 5             |
| `Posting`         | an event posted from another thread waking a `wait`; a callback running on the script's thread and answering; a callback that fails; `do-callback` of an ordinary event; a `wait` with nothing woken letting its time pass                                                                               | 6             |
| `WithAHeader`     | commands kept out of `lib`, a native's name allowed; waiting in `system/modules` until `import`; the header the module carries; exports reaching `lib` on `import`, and one `lib` holds refused; a header that does not read; start and its failure; handle kinds checked                              | 10            |
| `HandleFieldsByPath` | a field read and set through the held object; an unknown field, a refused set and a wrong type, each R3's error; rc4's handle refusing both; the held object's mold | 5 |
| `HandleKinds`     | any handle's kind answered without raising, and empty for anything else                                                                                                                                                                                                                                 | 10            |
| `ReachingFiles`   | `call.files()` writing and reading as READ does; a relative path from `what-dir`; what the port cannot reach; SECURE; the files grant                                                                                                                                                                   | 10            |

**`CommandsFromTheSourceTest`**: the script's side, the natives R3 has for
extensions. 32 tests in three groups.

| Group            | Covers                                                                                                                                                                                                                                                                                                                                                                  | Guide section |
|------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------|
| `MakingACommand` | `make command!` and `to command!` checking their definition as R3's C does: `bad-make-arg` for a block that does not open with a spec, `bad-func-def` for one that does but is not `[spec extension number]`, the largest command number 65535 and one past it, a negative number, a number with no command behind it, and a command made by hand calling the right one | 2             |
| `LoadExtension`  | a file of native code refused as `no-extension`; SECURE checked first; a string and a binary refused; `/dispatch` answering an extension object; a command made from it; any handle accepted, as in R3, and `bad-extension` when it carries no dispatcher                                                                                                               | 7, 8          |
| `DoCommands`     | `do-commands`: set-words, the last answer, word, path and paren arguments, a word that is not a command, a wrong type, a missing argument, a failing command answering unset                                                                                                                                                                                            | 3             |

**Elsewhere**

| Test                                                                                            | Covers                                                                                                     |
|-------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------|
| `org.jebol.adapter.host.ExtensionDescriptorsFromTheSourceTest`                                  | a jar's jvm setup added from its descriptor; no jar; a jar with no jvm setup, a broken descriptor, a missing provider and a class that provides none, each `bad-extension` |
| `extensions/sqlite/src/functionalTest` and `src/endToEndTest`                                   | the worked example of section 11: its jar, its descriptor and manifest, the command line and a site with and without it |
| `InteropTest`, group `HostObjectMutability`                                                     | a Java object stays the host's to change, seen through a command                                           |
| `AnIdOnlyJebolRaisesIsWordedByItsOwnSentenceTest`, `saysHowACommandFailed`                     | the console wording of `command-fail`                                                                      |
| `AWaitsTimeIsPassedByTheHostTest`                                                               | `wait` counting its time in the host's own pause slices, which the postbox's waits rely on                 |
| `LoadExtensionSurfaceFromTheSourceTest` and `HostServiceGrantTest`                              | `load-extension` on a file and a binary, whatever is granted                                               |
| `org.jebol.domain.eval.natives.WhatEachRemainingNativeDeclaresTest`, group `TheExtensionPoints` | `load-extension`, `do-callback` and `do-commands` answering as r3 does, and checking their arguments first |
| `TheSchemesRebolDeclaresFromTheSourceTest`, `doCallbackOfAnOrdinaryEvent`                       | the `callback` scheme's `do-callback` answering none for an ordinary event                                 |
