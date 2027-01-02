<h1>
<picture>
<source srcset="docs/assets/logo-dark.svg" media="(prefers-color-scheme: dark)">
<img src="docs/assets/logo-light.svg" alt="JEBOL" width="320">
</picture>
</h1>

### Lightning fast loops with your LLM

JEBOL is an ecosystem and language (REBOL 3) for building desktop, mobile and web apps,
services and scripts with your LLM.

Faster compilers solve the wrong problem. What an LLM needs is quick, correct answers
about whether its change worked, from an app that a person can watch.

So with JEBOL you say what you want. The LLM writes it in a few lines of REBOL, runs it,
and tests it, while you watch the app change.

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

- **Nothing to compile.** The LLM saves a file, and the app starts again with the change,
  in a window, a browser or on a phone. Its tests run in that same app. An error stops the
  app where it happens, with its values intact, for the LLM to look at.
- **Little to write, and little to read.** REBOL says a lot in a few words, and dates,
  money and email addresses are values you type as they are. So an LLM can hold a whole
  program at once, and you can read what it wrote. [Why REBOL](#why-rebol) shows how.
- **Made for an LLM to work with.** It sees the app's windows, clicks and types in them,
  and looks things up in the guide, which is in the same download, so it has less to guess.
  You choose what it may do.
- **Light.** The language, its library and its windows are one jar of 5 MB that depends on
  nothing but Java. The dev tools are one more.
- **One ecosystem for all.** The app on a phone, the service it talks to and the script
  that looks after both are written the same way, and can share modules. One folder of
  scripts becomes a service, or an app on Linux, macOS, Windows, Android and the web. iOS
  is experimental.

**[Read the guide at jebol.dev](https://jebol.dev/index.html)**

## Why REBOL

This is a booking, two sums on it, and a check that it is one:

```rebol
booking: [guest ada@example.com from 3-Mar-2027 to 7-Mar-2027 rate $85.00]

booking/to - booking/from                     ; == 4
booking/to - booking/from * booking/rate      ; == $340.00
parse booking ['guest email! 'from date! 'to date! 'rate money!]   ; == #(true)
```

- **The type is in the value.** `7-Mar-2027` is a date and `$85.00` is money because of
  how they are written. There is no date library to add, no text to convert and no type to
  declare first. Where a type matters you name it, and a function that asks for a `date!`
  refuses a string.
- **One notation for everything.** An app in React Native is JavaScript for the logic, JSX
  for the layout, style objects for the look, TypeScript for the types and JSON for the
  settings. Here the code, the window, the tests, the data and the app's settings are all
  blocks of the same values. There is one thing to learn, for you and for the LLM.
- **It becomes the language you need.** The layout in `view` above and the rule in `parse`
  are small languages made for one job, which REBOL calls dialects. One of your own takes
  a few lines:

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

React Native's advantage is its ecosystem: a library for almost anything, the phone's own
controls, and LLMs that have seen a great deal of it. Choose it if your app depends on
those. JEBOL's ecosystem has fewer libraries, and is wider: with React Native you make the
app, and need something else for the service and the scripts. JEBOL has
[a dozen extensions](https://jebol.dev/extensions/index.html), draws its own controls,
and gives the LLM its guide and quick answers in place of what it has not seen.

And what is missing is quick to add. This is a whole module, in `stay.reb`:

```rebol
REBOL [title: "Stay" type: module name: stay exports: [nights]]

nights: func ["How many nights a stay is." from [date!] to [date!]] [to - from]
```

A script says `import %stay.reb` and has the word `nights`, with its help and its types
checked, on every platform. On a desktop, or in a Java program of your own, a word can be
written in Java too:
[its name, what it takes, and the Java that runs](https://jebol.dev/java/writing-an-extension.html).
So any Java library is a few lines away.

## Getting started

[Download jebol-devtools.jar](https://github.com/bobhoskinsbrother/JEBOL/releases/latest/download/jebol-devtools.jar).
It needs a JDK, version 25 or later. Without one, or to have a window or a command instead,
see [Downloads](https://jebol.dev/start/download.html). Make an app, let an LLM work on it,
and start the LLM in its folder, here Claude Code:

```
java -jar jebol-devtools.jar new my-app
java -jar jebol-devtools.jar ai --on my-app
cd my-app
claude
```

Then say what you want: "Run the app. Then add a list of everyone it has said hello to,
with a test for it."

[Starting with an LLM](https://jebol.dev/debugging/llm.html) has the rest: other LLM
programs, what you see, and what the LLM is allowed.

## Where to go next

- **Write apps yourself** with windows, layouts and drawing, and see a change as you save
  it, on a desktop, a page or a phone: [starting an app](https://jebol.dev/apps/starting.html).
- **Learn the language**, from a guide for people who already program:
  [the REBOL language](https://jebol.dev/language/index.html).
- **See how a change is checked**, what each answer tells the LLM and what it does not:
  [knowing a change worked](https://jebol.dev/debugging/feedback.html).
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
