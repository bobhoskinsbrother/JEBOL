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

The next new one is number 34.

### 7. Dev tools for an LLM: one MCP server in `jebol-devtools.jar`

The owner, 2026-12-25: finish the dev tools, and revisit the decision to leave
debugging by an LLM to somebody else's MCP server: build one into these tools.

**What changes in what was decided.** Decision 103 says the Debug Adapter
Protocol is the only protocol, because bridges from MCP exist. It stays the only
one a *debugger* is spoken to in, and the one editors use. What is dropped is
sending an LLM to another project's bridge: DebugMCP needs Node.js and a file in
each project, JetBrains' server lists no words for JEBOL and waits for a click
in IntelliJ, and neither can run a script, look up a word or start an app.
To be written up as decision 108 with the first step.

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

1. **The loop: reload, debug and ask, together.** The owner, 2026-12-25: "all 3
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

   The guide's page for LLMs is rewritten around it, and DebugMCP's section and
   `editors/debugmcp` go. What it says of IntelliJ and VS Code stays, for whoever
   wants to watch in the editor.
2. **Running a script it does not trust.** `run_script` runs one with nothing
   granted but what the call names (services, a folder, limits), and lists every
   service the script asked for and not only the first it was refused.
3. **Making and packaging.** `new_app` and `package_app`: what the jar does from
   the command line. `new` prints the line that connects an LLM to the app it
   wrote.
4. **Whether a word is reliable here,** meaning it answers as the C does, added to
   `word`. It comes from the declaration parity and the runtime parity's
   deliberate differences.
5. **Every dialect's schema, generated from a booted interpreter.**
   `system/dialects` holds draw, effect and text, and each is written out with a
   checked-in file of descriptions beside it. Written for an LLM to read: the
   types say what fits, the descriptions say what it does. The generator is a
   test in `SurfaceReportTest`'s shape.
6. **`match`.** Where a block stopped against a dialect's grammar, built on the
   schema.
7. **The manual and one worked dialect.** `--manual` prints the guide as text,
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
