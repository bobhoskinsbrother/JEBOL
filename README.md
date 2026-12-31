<h1>
<picture>
<source srcset="docs/assets/logo-dark.svg" media="(prefers-color-scheme: dark)">
<img src="docs/assets/logo-light.svg" alt="JEBOL" width="320">
</picture>
</h1>

**A small language and light tools for building apps with an LLM, on any platform.**

Faster compilers solve the wrong problem. What an LLM needs is quick, correct answers
about whether its change worked, from an app that a person can watch.

So with JEBOL you say what you want. The LLM writes it in a few lines of REBOL, runs it,
and tests it, while you watch the app change. The same scripts run on Linux, macOS,
Windows, Android and the web. iOS is experimental.

This is a whole app, with its window:

```rebol
REBOL [title: "Counter"]

count: 0
view [
    shown: text "Nobody yet"
    button "Count me" do [
        count: count + 1
        set-face shown join count " here"
    ]
]
```

- **Quick to go round.** Nothing is compiled. The LLM saves a file, and the app starts
  again with the change, in a window, a browser or on a phone. Its tests run in that same
  app. An error stops the app where it happens, with its values intact, for the LLM to
  look at.
- **Little to write, and little to read.** A program is short, so an LLM can hold all of
  it at once, and you can read what it wrote.
- **Made for an LLM to work with.** It sees the app's windows, clicks and types in them,
  and looks things up in the guide, which is in the same download, so it has less to guess.
  You choose what it may do.
- **Light.** The language, its library and its windows are one jar of 5 MB that depends on
  nothing but Java. The dev tools are one more.
- **One folder of scripts** becomes an app on each platform.

**[Read the guide at jebol.dev](https://jebol.dev/index.html)**

## Getting started

[Download jebol-devtools.jar](https://github.com/bobhoskinsbrother/JEBOL/releases/latest/download/jebol-devtools.jar).
It needs a JDK, version 25 or later. Make an app, let an LLM work on it, and start the LLM
in its folder, here Claude Code:

```
java -jar jebol-devtools.jar new my-app
java -jar jebol-devtools.jar ai --on my-app
cd my-app
claude
```

Then say what you want: "Run the app. Then add a list of everyone it has said hello to,
with a test for it."

[Starting with an LLM](https://jebol.dev/debugging/llm.html) has the rest: other LLM
programs, what you see, and what the LLM is allowed. To write the app yourself, see
[starting an app](https://jebol.dev/apps/starting.html).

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

- **Let an LLM build an app**, and see how each change is checked:
  [knowing a change worked](https://jebol.dev/debugging/feedback.html).
- **Write apps yourself** with windows, layouts and drawing, and see a change as you save
  it, on a desktop, a page or a phone: [starting an app](https://jebol.dev/apps/starting.html).
- **Package an app** for each platform from one folder of scripts:
  [packaging](https://jebol.dev/apps/packaging.html).
- **Debug** with breakpoints and stepping in IntelliJ or VS Code:
  [debugging](https://jebol.dev/debugging/index.html).
- **Run scripts** at a console, from a file, or as a server:
  [running scripts](https://jebol.dev/start/running.html).
- **Use databases and more** through extensions, SQLite and Postgres among them, or
  write your own in Java: [extensions](https://jebol.dev/extensions/index.html).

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

JEBOL is REBOL 3, the language Carl Sassenrath created: a port of
[Oldes' Rebol3](https://github.com/Oldes/Rebol3), version 3.22.5, to Java. Rebol's own
test suite passes, except where Rebol 3.22.5 fails it too or JEBOL
differs on purpose. [Where they differ](https://jebol.dev/language/index.html#differences)
is listed in the guide.

## Licence

JEBOL is Copyright © 2026 Ben Hoskins, under the [Apache License 2.0](LICENSE).
REBOL was created by Carl Sassenrath, and Rebol3 is also under the Apache License 2.0:
[NOTICE](NOTICE) has the details.
