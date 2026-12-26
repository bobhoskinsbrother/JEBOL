<h1>
<picture>
<source srcset="docs/assets/logo-dark.svg" media="(prefers-color-scheme: dark)">
<img src="docs/assets/logo-light.svg" alt="JEBOL" width="320">
</picture>
</h1>

**REBOL 3 on the JVM.** JEBOL is a port of [Oldes' Rebol3](https://github.com/Oldes/Rebol3),
version 3.22.5, to Java. It runs REBOL scripts from the command line, inside a Java
program, and as apps on Linux, macOS, Windows, Android and the web. iOS is
experimental.

**[Read the guide at jebol.dev](https://jebol.dev/index.html)**

## What REBOL looks like

Dates, money, files, email addresses and much else are values you type as they are:

```rebol
REBOL []

people: [
    ["Ana"  34  %ana.txt]
    ["Bo"   28  %bo.txt]
]
foreach person people [
    set [name age file] person
    print [name "is" age "and has the file" file]
]

print 1-Jan-2026 + 30              ; 31-Jan-2026
```

And a small language of your own is a few lines, because `parse` reads blocks as
well as text:

```rebol
total: 0
order: func [spec] [
    parse spec [any [
        set count integer! set item string! 'at set price money!
        (total: total + (count * price))
    ]]
    total
]
print order [2 "coffee" at $3.50 1 "cake" at $4.25]    ; $11.25
```

## What you can do with it

- **Run scripts** at a console, from a file, or as a server:
  [running scripts](https://jebol.dev/start/running.html).
- **Write apps** with windows, layouts and drawing from one folder of scripts, and
  package them for each platform: [starting an app](https://jebol.dev/apps/starting.html).
- **See a change as you save it**, on a desktop, a page or a phone:
  [reloading](https://jebol.dev/apps/reloading.html).
- **Debug** with breakpoints and stepping in IntelliJ or VS Code, or let an LLM work
  on a running app: [debugging](https://jebol.dev/debugging/index.html).
- **Use databases and more** through extensions, SQLite and Postgres among them, or
  write your own in Java: [extensions](https://jebol.dev/extensions/index.html).

## Trying it

To write an app, [download jebol-devtools.jar](https://github.com/bobhoskinsbrother/JEBOL/releases/latest/download/jebol-devtools.jar).
It needs a JDK, version 25 or later, and nothing else:

```
java -jar jebol-devtools.jar new my-app
java -jar jebol-devtools.jar run my-app
```

[Starting an app](https://jebol.dev/apps/starting.html) has the rest.

For the console, build it from this repository:

```
./gradlew installDist
build/install/jebol/bin/jebol
```

```
>> 2 + 3 * 4
== 20
```

On Windows the two commands are `gradlew installDist` and
`build\install\jebol\bin\jebol.bat`.

## In a Java program

```java
try (Interpreter rebol = new JavaHost().create()) {
    rebol.define("prices", List.of(3, 4, 5));
    ScriptOutcome outcome = rebol.run("sum: 0 foreach price prices [sum: sum + price]");
    outcome.asHostValue();   // 12
}
```

An embedded script has a time limit, and no access to files, the network or other
programs until you grant it: [embedding JEBOL](https://jebol.dev/java/embedding.html)
and [security](https://jebol.dev/start/security.html).

## How close it is to Rebol

Rebol's own test suite passes, except where Rebol 3.22.5 fails it too or JEBOL
differs on purpose. [Where they differ](https://jebol.dev/language/index.html#differences)
is listed in the guide.

## Licence

JEBOL is Copyright © 2026 Ben Hoskins, under the [Apache License 2.0](LICENSE).
REBOL was created by Carl Sassenrath, and Rebol3 is also under the Apache License 2.0:
[NOTICE](NOTICE) has the details.
