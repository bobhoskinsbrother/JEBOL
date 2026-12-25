# Goals

What is left to do on this port, in one order. A finished goal, or a finished
part of one, is deleted; what it said is in the git history.

Nothing else goes here. What has been decided is in `docs/project/decisions/`,
where the port stands and where it differs on purpose is in
`docs/project/standing.html`, and how to work on any goal is in
`docs/project/porting-guide.html`. Work that would be good
to have, and that is not started unless the owner asks for it, is in
`nice-to-have.md`.

---

## The goals

Ordered by importance. The owner, 2026-12-22: these get the port ready to be
used in earnest, so that use finds what is wrong with it.

The next new one is number 35.

### 34. Publishing JEBOL

The owner, 2026-12-25: decide which public repository JEBOL is published to, and be
clear on the path there. What follows is recommended and not yet agreed. It comes
after the tools have left JEBOL's build (goal 7).

| What | Where |
| --- | --- |
| `dev.jebol:jebol-core`, `jebol-full`, `jebol-debugger` | Maven Central |
| The Gradle plugin | the Gradle Plugin Portal |
| The distribution, `jebol-devtools.jar`, the window and its installers | GitHub Releases |

- **Few artifacts.** Central limits files, megabytes and releases a month for each
  publisher. Its page gives no exact limit, only that it starts at about the
  busiest tenth: 78 MB, 1,167 files and 7 releases a month. The core and
  full jars are 3.8 and 4.7 MB, before their sources; the dev tools' jar is 35 MB
  alone. The
  optional parts are in `jebol-full` and are not published one by one.
- **A fourth number in the version.** A version on Central can never be replaced,
  and JEBOL is always 3.22.5. So 3.22.5.1, 3.22.5.2, and `system/version` stays
  R3's.
- **The name is `dev.jebol`.** The owner bought `jebol.dev` on 2026-12-25;
  `jebol.org` is somebody else's. Central asks for a DNS TXT record on the domain.
  The artifacts' group, the plugin's id and the Java packages, which are all
  `org.jebol` today, change to it before the first publish, since after that a
  change breaks every build that uses JEBOL. It is a commit of its own, made when
  the tools have left JEBOL's build and CI is green: 3,445 files name `org.jebol`.
- **`jebol.dev` is also the documentation's address.** GitHub Pages serves `docs/`
  as it is, under a domain of one's own, with the certificate `.dev` requires.

The path:

1. The owner: an account on Central with the namespace proved, an account on the
   Plugin Portal, and a signing key. The domain is had.
2. The build: for each jar its sources, documentation, POM, checksums and
   signature, and a project outside this one that takes JEBOL from a local
   repository made so.
3. CI: a tag on a commit that is green makes the jars, signs them and uploads them
   to Central to be checked and not yet published; the outside project is built
   against them; the owner publishes. GitHub Releases and the Plugin Portal follow
   from the same tag. The keys live with CI's other secrets.

### 7. Dev tools for an LLM: one MCP server in `jebol-devtools.jar`

The owner, 2026-12-25: finish the dev tools, and revisit the decision to leave
debugging by an LLM to somebody else's MCP server: build one into these tools.

**What changes in what was decided.** Decision 103 says the Debug Adapter
Protocol is the only protocol, because bridges from MCP exist. It stays the only
one a *debugger* is spoken to in, and the one editors use. What is dropped is
sending an LLM to another project's bridge: DebugMCP needs Node.js and a file in
each project, JetBrains' server lists no words for JEBOL and waits for a click
in IntelliJ, and neither can run a script, look up a word or start an app.
Decision 108 says so.

**How it is put together.**

- `java -jar jebol-devtools.jar mcp` speaks MCP over standard input and output,
  and is started by the LLM's own program. No port, no Node.js, no new
  dependency: the JSON reader and writer are the debugger's.
- **A script never runs in the server's own process.** Each session, run and app
  is a process of its own, so a script that hangs or uses up its memory is ended
  and the server goes on.
- **It debugs as the window does,** by connecting to the port that
  `run --debug-port` opens and speaking DAP to it. So it debugs an app on the
  desktop, in a browser, on an Android phone and in the iOS simulator with the
  same code, and breakpoints stay when a saved file starts the app again.
- **A call that lets a script go on returns when there is something to say:** it
  stopped, failed, ended, or the time the call gave is up. The answer has the
  line, the calls, the nearest words with their values, and what was printed
  since the last call, so an LLM does not have to ask four times.

**The steps, in order.** For each: the rule in `spec/`, failing tests, the code,
the guide.

1. **The loop: reload, debug and ask, together.** Built, for an app on this
   computer, on a page, on an Android phone and in the iOS simulator, and tried by
   hand on this computer: Claude Code found and fixed a planted bug in an app open
   on the screen, in 28 seconds. Its tests pass on Linux, Windows and a Mac, in the
   simulator and on an emulated phone. The owner, 2026-12-25: "all 3
   together, debugger, MCP tools for querying to get answers in the language and
   hot reload reflecting the changes in real time as the LLM makes them".

   The LLM changes a file with its own tools. The app the owner is looking at
   changes at once. The LLM is told what the change did, stops inside the app
   where it wants to, and asks the language what it does not know, all while the
   app stays up.

   - **Reloading.** `run_app` starts the app where the call says, with the
     debugger on. `check_app` answers once the files as they are now are what is
     running: started again, or not, with the file, the line and why; and what the
     app printed, where it stopped or how it ended. It never answers about the
     version before the save. `stop_app` ends it.
   - **Debugging.** `set_breakpoints`, with a condition or a message, and stopping
     at errors; `resume`: on, over, into, out or pause; `look`: the calls, the
     words and the inside of one value. Breakpoints stay over a reload.
   - **Asking.** `evaluate` runs code in the stopped app, or in a session of its
     own that is kept, and gives the value, the error or what was printed. `word`
     says what a word takes and what its help says.

2. **Using the app and testing it, as soon as it has reloaded.** Built: `see_app`,
   `use_app`, `test_app` and `java -jar jebol-devtools.jar test`, which decision
   108 describes and `docs/debugging/testing.html` explains. Its tests pass on
   Linux, Windows and a Mac, on a page, on an emulated phone and in the simulator.
3. **The dev tools' window has all of this too.** The owner, 2026-12-25: the
   window built for the dev tools is to be the one for these features.

   - **One app, shared.** The LLM works on the app that is running in the window,
     and the window shows what the LLM does as it does it: the line it stopped
     at, its breakpoints, what it evaluated. The debugger's port takes one editor
     at a time now, so this is what has to change first:
     - Everyone connected has a session of its own on the one debugger. Each keeps
       its own breakpoints and its own errors to stop at, and the app stops where
       any of them asks. All are told when it stops and when it goes on, whoever
       let it.
     - `run` writes the port it opened into `build/jebol/run/`, and takes it away
       when it ends. `run_app` connects to the app that is open there, if there is
       one, and starts one if not. `stop_app` ends only an app it started.
     - The server says what it does (the steps it takes, the code it runs, the
       tests and how they went) in an event of JEBOL's own, which the window
       lists.
   - **The tests,** listed with how each went, run on a save or by a click, and a
     failure opens its line.
   - **An AI section, for each project.** The owner, 2026-12-25: "there needs to
     be an ai section to the app to turn these features on and off for a project".
     One switch for all of it, off until it is turned on for the project, which
     writes the file that connects the LLM as well; and one for each ability: run
     and reload, debug, run code, use the app, run tests, package. The server
     reads them for each request, so a change is felt at once: an ability that is
     off is not listed, and is refused with why. The guide says it is a preference
     and not a lock, because an LLM that edits files can edit this one.
4. **Running a script it does not trust.** `run_script` runs one with nothing
   granted but what the call names (services, a folder, limits), and lists every
   service the script asked for and not only the first it was refused.
5. **Making and packaging.** `new_app` and `package_app`: what the jar does from
   the command line. `new` prints the line that connects an LLM to the app it
   wrote.
6. **Whether a word is reliable here,** meaning it answers as the C does, added to
   `word`. It comes from the declaration parity and the runtime parity's
   deliberate differences.
7. **Every dialect's schema, generated from a booted interpreter.**
   `system/dialects` holds draw, effect and text, and each is written out with a
   checked-in file of descriptions beside it. Written for an LLM to read: the
   types say what fits, the descriptions say what it does. The generator is a
   test in `SurfaceReportTest`'s shape.
8. **`match`.** Where a block stopped against a dialect's grammar, built on the
   schema. A layout that VIEW refuses is told with its line too: the GUI prints
   what it could not read and halts, and says no line.
9. **The manual and one worked dialect.** `--manual` prints the guide as text,
   and the server gives its pages as MCP resources. The example has a test, says
   that DELECT matches by type in any order where PARSE matches by position, and
   raises where a rule does not match.

**Tests.** A client in the test fixtures that speaks MCP as an LLM's program
does. The real jar is started and driven by it on Linux, Mac and Windows; an app
on an Android phone and in the iOS simulator is debugged through it in those
suites. By hand once, at the end of step 1: Claude Code connected to the jar finds
and fixes a planted bug in an app that is open on the screen.

**The protocol has two forms** and the server speaks both: the version of
2026-07-28 has no opening handshake, each request says its version itself, and the
versions before it begin with `initialize`.
