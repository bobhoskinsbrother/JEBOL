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

### 32. The dev tools as a JEBOL app

The owner, 2026-12-25: a JEBOL app for the desktop that does all the dev tools
do, debugging and starting an app among them, bundled as an accompaniment to
the dev tools jar, as a full app.

It is an app like any other, in `devtools-app/app/`: `app.reb`, an icon and REBOL
scripts. It does nothing itself that `jebol-devtools.jar` does: it starts the
jar, shows what the jar prints, and speaks the Debug Adapter Protocol to the
port `run --debug-port` opens.

1. **The window.** On the left the app that is open, with New, Open, Run, Stop
   and Package and every option each has. On the right the debugger. Below,
   what is printed.
2. **The debugger.** The app's files with their lines, breakpoints with a
   condition or a message, stopping at errors, continue, pause, the three
   steps, start again, the calls, the values and changing one, and a console.
   **Reloading.** Run starts the app again as its files are saved, wherever it
   runs, as the jar's `run` does. The window shows the saved file at once, says
   it was saved, and keeps the breakpoints.
3. **What it needs.** A JDK of 25 or later, looked for where each system keeps
   them and otherwise asked for, and kept.
4. **How it is given out.** `jebol-devtools-app.jar` beside
   `jebol-devtools.jar` in the zip, the same on every system, and an
   installable package made by the dev tools themselves with their jar in it.
5. **Tests**: its commands and its debugger against the real jar, its window on
   a recorded screen, and one end-to-end run from the companion jar. On Linux,
   Mac and Windows.
6. **The guide**: a page on it beside `starting.html`.

### 33. A fixed-width font

The owner, 2026-12-25: "then add a fixed width font", on hearing that code in
the dev tools' window could not be shown in one.

JEBOL draws every text in the font it carries, Noto Sans, whatever a script's
`font/name` says. It is to carry Noto Sans Mono beside it, under the same
licence, and draw a text in it whose font is named as a fixed-width one is:
`courier new`, which R3's own GUI uses for its `code` style, and the usual
others. Every screen draws and measures it the same: the window, the page, the
web build, Android and iOS, and `to image!`. A page fetches it only when it is
used.

1. The rule in `spec/draw.allium`, then tests: the width of `i` is that of `W`,
   in the measurement, on each screen, and in the parity pictures.
2. The name kept from the script to what each screen is sent.
3. The font in the core, its licence and `NOTICE`, and the sizes in the docs.
4. The dev tools' window shows its source, values and output in it.
