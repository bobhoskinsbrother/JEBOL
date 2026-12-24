# Goals

What is left to do on this port, in one order. A finished goal, or a finished
part of one, is deleted; what it said is in the git history.

Nothing else goes here. What has been decided is in `docs/decisions.md`, where
the port stands and where it differs on purpose is in `docs/standing.md`, and
how to work on any goal is in `docs/porting-guide.md`. Work that would be good
to have, and that is not started unless the owner asks for it, is in
`nice-to-have.md`.

---

## The goals

Ordered by importance. The owner, 2026-12-22: these get the port ready to be
used in earnest, so that use finds what is wrong with it.

### 24. Debug, trace and step through breakpoints

The owner, 2026-12-24: a script can be debugged, traced and stepped through at
its breakpoints, and the plan is agreed. R3 has only TRACE and STACK.

#### The architecture

**There is one interpreter, the script's own, and the debugger sits in the same
process.** It watches the evaluator run, can make it wait between two values,
and while it waits can read and change the script's real values. It has no
interpreter of its own and no copy of anything.

```
 an editor                    an LLM
 IntelliJ (LSP4IJ),           │ MCP
 VS Code, PyCharm             ▼
      │                 a bridge that exists already
      │                 (DebugMCP, or IntelliJ's own)
      │                       │
      └────────── DAP ────────┘
                   │  standard input and output, or a port on this machine
 ┌─────────────────▼──────────────── one process ──────────────────────────┐
 │  the adapter    turns DAP messages into requests, and back              │
 │       │                                                                 │
 │  the debugger   holds the breakpoints and the step asked for,           │
 │       │         and decides whether to stop            (dev tools jar)  │
 │ ──────┼──────────────────────────────────────────────────────────────── │
 │       │ "about to run this value: stop?"                         (core) │
 │  the evaluator  runs the script on the script's own thread              │
 └─────────────────────────────────────────────────────────────────────────┘
```

| Part | Where it lives | What it does |
| --- | --- | --- |
| The places | The core: the reader and `BlockStorage` | Each block knows its file and the line of each value. Kept only for a run that is debugged |
| The watcher | The core: one interface, asked by the evaluator before each value and told of each call, result and error, where `Trace` is told now | Lets something outside the evaluator see a run and hold it. Nothing is there unless a debugger is |
| The paused run | The core: what the watcher is handed | The open calls, each with its place and its words; sets a word; evaluates code in a call |
| The debugger | The dev tools | Breakpoints by file and line, stepping by the number of open calls, and the decision to stop |
| The adapter | The dev tools | The Debug Adapter Protocol, and nothing else. It is the only protocol JEBOL speaks |
| The session | The dev tools: `DevSession`, which hot reload has already | Outlives each run. A save starts a new interpreter, and the session gives it the same debugger, so breakpoints are kept |

**Two threads.** The script runs on its own thread and the adapter on another.
When the debugger says stop, the script's thread waits, and does what the adapter
asks of it while it waits: read a word, set one, evaluate. So a script's values are
only ever touched by the script's own thread, and nothing needs a lock.

**What stepping is.** *Into* stops at the next line, whatever is open. *Over* stops
at the next line with no more calls open than now. *Out* stops when this call has
returned. A block made while running has no place, so stepping goes through it to
the next value that has one.

**What it costs a run that is not debugged:** the one check for each value that
TRACE makes already.

**An LLM needs nothing more.** Bridges from MCP to DAP exist, so JEBOL has no MCP
server. DebugMCP 0.1.3 was run against the stand-in on 2026-12-24 as it is, and
set a breakpoint, stopped there, read a word, evaluated, stepped, went on and
ended (`spikes/debugger/ask-debugmcp.py`). IntelliJ's tools have not been tried:

| Where the LLM works | What it uses | What JEBOL needs |
| --- | --- | --- |
| Without an editor | Microsoft's DebugMCP command (MIT, npm `debugmcp`), which takes any language | DAP on standard input and output, the only transport it takes, and a `.debugmcp.json` naming the command and the endings `.reb`, `.r3` and `.r` |
| In VS Code | DebugMCP's extension, over any debugger VS Code has | The small extension of step 4 |
| In IntelliJ | JetBrains' own MCP server, whose `xdebug_` tools drive the IDE's debug sessions. An LSP4IJ session is one (`DAPDebugProcess` extends `XDebugProcess`) | The LSP4IJ template of step 4 |

Looked at and left: `go-delve/mcp-dap-server` starts Delve and GDB alone;
`debugmcpdev/mcp-debugger` and `ctagard/dap-mcp` need code of their own for each
language; `KashunCheng/dap_mcp` is AGPL; `phimage/oh-mcp-dap` takes any adapter,
over a port too, and calls itself an untested experiment.

**Whoever connects can run code,** so the port is off unless asked for and takes
connections from this machine alone.

#### What the small try showed

LSP4IJ against a stand-in debugger (`spikes/debugger`, 2026-12-23). IntelliJ
attached to a running script by port, stopped at a breakpoint in a `.reb` file,
stepped, took a breakpoint added while paused, and let go; the script ran on, and
a second attach was given the breakpoints again.

- A session sends breakpoints only for files its debug adapter names, so JEBOL
  ships a template for LSP4IJ that names `*.reb`, `*.r3` and `*.r`.
- It asks for `threads`, `stackTrace`, `scopes` and `variables` at every stop, so
  the calls on top must be quick to give; the rest can be asked for later.
- It names a file by its full path, and gives lines from 1.
- It hides what a debugger does not say it can do, so the first version can say
  little and grow.

#### The steps

Each ends with something that works, its rules in `spec/` and its tests.

1. **IntelliJ's `xdebug_` tools against the stand-in,** over LSP4IJ, as DebugMCP
   was tried. It needs the LSP4IJ plugin in the owner's IntelliJ, and no later
   step waits for it.
2. **The places.** A run being debugged reads its scripts with the line of each
   value, and a copy of a block, as a function's body is, keeps them.
3. **The watcher, the paused run and the debugger.** At a breakpoint, after a
   step, when asked, or at an error before it unwinds. Tested in Java, with no
   protocol.
4. **The adapter.** `--debug` on standard input and output, for whoever starts
   JEBOL as the debugger, and `--debug-port` for one that attaches later. On
   standard output what the script prints goes to the editor as DAP output, and
   INPUT has no terminal to read, so a script that asks for typing is debugged
   over the port. The LSP4IJ template, a small VS Code extension and the
   `.debugmcp.json` go in `editors/`, with a page in the docs for each.
5. **With hot reload.** A save while paused starts the app again, breakpoints
   kept.
6. **Tracing.** TRACE turned on and off from the debugger for a script that is
   running or paused, with its lines in the editor's debug console. And without a
   debugger, as R3 does it: `--trace` from before the boot code runs, which JEBOL
   ignores now, and STACK with its refinements, which are unchecked against R3.
   For both, a second `./r3-head-debug` from `scripts/build-r3.sh`, with symbols
   and no optimisation, and a gdb command file under `scripts/` that prints `DSP`,
   `DSF` and the top cells at each `Do_Next`, `Push_Func` and `Do_Blk` exit; what
   it shows is checked in beside the test that uses it.
7. **On a phone.** The interpreter is there, so the debugger and the adapter must
   be too: they go into the app's debug build, never a release build, and the
   command on the computer carries the port over `adb` as hot reload does. Android
   first. The iOS simulator and the browser cannot hold a thread the way the JVM
   does, so how a run waits there is settled by a try before it is planned.

#### What was decided with the plan

- Time spent paused does not count towards the script's time limit.
- What the debugger evaluates has the script's own grants and SECURE policy, and
  no more. Memory and depth limits stay.
- A protected word stays protected from the debugger.
- A value already handed to a call stays as it was handed over: changing the
  caller's word does not change the argument.
- A script can say where to stop: `breakpoint`, written in the code, pauses it
  there when a debugger is attached and does nothing when none is. It serves code
  made while running, which has no line to click on. R3 has no such word, so it
  comes with the dev tools and not with the core.
- Code is changed by saving the file and reloading. Changing a function's body
  while paused is possible, since it is a value, and nothing is promised about it.
- JEBOL promises to pause between two values and go on from there, on the same
  thread. A native that is running, such as WAIT or a long sort, pauses when it
  returns.
