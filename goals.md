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
| The debugger | `debugger/`, carried by the dev tools, by an Android app's debug build and by a site's program | Breakpoints by file and line, stepping by the number of open calls, and the decision to stop |
| The adapter | `debugger/` too | The Debug Adapter Protocol, and nothing else. It is the only protocol JEBOL speaks |
| The session | The dev tools: `DevSession`, which hot reload has already | Outlives each run. A save starts a new interpreter, and the session gives it the same debugger, so breakpoints are kept |

**Two threads,** but on a page, where there is one and the script's own does both
(decision 103). The script runs on its own thread and the adapter on another.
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
| In VS Code | DebugMCP's extension, over any debugger VS Code has | The small extension in `editors/vscode-jebol`, which has run in a stand-in for VS Code alone |
| In IntelliJ | JetBrains' own MCP server, whose `xdebug_` tools drive the IDE's debug sessions. An LSP4IJ session is one (`DAPDebugProcess` extends `XDebugProcess`) | The LSP4IJ template in `editors/intellij-debugger`, which LSP4IJ has started, stopped, stepped and attached to a real script with (`spikes/debugger/JebolSessionTest.java`) |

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
8. **In the iOS simulator.** As in the browser (decision 103): the script's own thread
   answers the editor, `RunElsewhere` in `jebol-dev.jar` keeps what the editor set up
   while a save starts the app again, and the messages pass through the dev server the
   app is connected to already. What is its own is the wait, on the mailbox its runtime
   has.

What was decided with the plan is decision 103.
