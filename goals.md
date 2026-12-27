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

The next new one is number 38.

### 37. The dev tools follow the life of an app

The owner, 2026-12-26, after using the app on an Intel Mac: the window is confusing and
not thought through, and JEBOL is not released until it is put right. It shows every
control at once, 39 of them with no app open, when only New and Open lead anywhere.

**It is used from another machine.** The owner works over SSH, on a machine whose screen
is not seen. The window already runs there with no screen and shows in a browser, with
`--screen=web`: the app's files, runs and packages are all that machine's, and the browser
only shows the picture.

**The work and the window are two programs.** The owner, 2026-12-26: the operations are
split from the window into a service written in REBOL, and the two talk REBOL and not JSON.

- **The service does the work,** on the machine that has the files: it writes, opens, runs,
  debugs, tests and packages an app, watches its files, says what this session changed in
  them, and lists files and folders to pick from. It keeps going when the window closes or an
  SSH line drops, and stops by itself after an hour with no client connected and no app
  running.
- **The window only shows and asks.** One set of REBOL files is packaged as the app and
  served as a page, the owner, 2026-12-26, and touches no file of its own machine. What
  only one of them can do, such as opening an editor, it asks the service for or leaves
  out. The command line asks the same service.
- **A page needs web sockets first.** `websocket` opens a TCP port, which no browser
  allows, and the web build has nothing in its place. There the scheme is to use the
  browser's own, so that the same `open ws://` works in both, and in everybody's apps.
- **A message is a block,** such as `[2 run-app place window]`, and what happens
  comes back as blocks, as it happens. Each side reads one with TRANSCODE and matches it with
  PARSE, and never does it. All of them are listed in
  `docs/project/specs/devtools-messages.html`. Blocks are sent over a web socket, whose scheme
  and server JEBOL carries in REBOL.
- **Names are declarative.** The owner, 2026-12-27: a request is a command, such as `pause`
  or `list-dir`. A state, such as `paused`, is only the answer to a question about it or news
  of it, and an event says what happened. No name is vague. A new message follows this.
- **It answers its own machine only,** and only whoever has its key.
- **The LLM's tools are the service's operations.** The owner, 2026-12-26. The `mcp`
  command only translates: MCP's JSON on the LLM's side, blocks on the service's. So the
  window, the terminal and the LLM have one open app between them, and the note a run
  leaves for the others to find it by goes. Each tool moves behind the service by itself,
  and its tests stay as they are, to show that an LLM sees no difference.
- **What an LLM may do is checked by the service.** Its connection has a key of its own,
  which allows only what was ticked for that app.
- **Editors keep the Debug Adapter Protocol,** which is JSON, and join the app that the
  service has open.
- **What this session changed is there to read, and nothing more.** The owner, 2026-12-27:
  whoever does not like a change prompts the LLM or opens an editor. So nothing undoes one,
  and the LLM gets no tool for it, as it edits the files itself. The service calls git, with a
  repository of its own for each app, and never touches the app's. A session starts when the
  service first opens the app, or when the owner starts a new one.

**The window.** A line at the top never moves: the app, how it is doing, where to run it,
Run and Stop. Below it are tabs, and only Start until an app is open.

| Tab | What is there |
| --- | --- |
| Start | the apps opened before, Open, and New as a short form in the tab. Once made: "Build it with AI" or "Write it yourself" |
| Build with AI | one switch; numbered steps to connect Claude Code, or settings to copy for another LLM; a first request to copy; what the LLM does as it does it, with a link to Changes. What it may do is folded away |
| Code & debug | files, code with its syntax coloured, and output. Steps, calls and variables show only while the app is paused. A breakpoint's condition is asked for at its line. Changes shows what this session changed, file by file and line by line, whoever changed it, to read only |
| Test | run, on each save, the results; one that failed leads to its line |
| Package | the systems, what is still missing from `app.reb`, then the files made |

- **It moves for the user.** When the app pauses at a line, Code & debug is shown, whoever
  paused it.
- **Few buttons.** One real button a tab. Apps, files and tests are rows; where to run is a
  drop-down; the LLM is a switch; breakpoints are dots beside the line numbers; resume, step
  into, step over, step out and run to this line are icons and F-keys.
- **Device and port** show only when where it runs needs them. An empty list says what
  will be in it.
- **It shows code and changes, and edits neither.** Open in my editor opens the file there, at
  the line. From a browser its path is copied instead.
- **Tabs are a style of JEBOL's own GUI,** so that every app has them. So are the
  drop-down, the switch and coloured code, where it has none.

**How it looks.** Start, before anything is open:

```
 JEBOL
 Your apps                                  New app
 +----------------------------------+       Name    [ My notes          ]
 | My notes       ~/apps/notes    > |       Folder  ~/apps/my-notes  change
 | Scoreboard     ~/apps/score    > |       For     (Mac)(Windows)(Linux)(Web)...
 | Open another folder...           |
 +----------------------------------+       [ Build it with AI ]   Write it myself
```

Code & debug, paused at a line:

```
 My notes v    * Paused at main.reb:12           Run in: Window v    Run  Stop
 Start   Build with AI   Code & debug   Test   Package
 Files  Changes 2                                | resume, over, into, out
 main.reb     10   save-note: func [text] [      | Calls      save-note
 lib/         11     file: join %notes/ now      |            on-click
   store.reb  12 *   write file text             | Variables  text  "Buy milk"
              13   ]                             |            file  %notes/26-Dec
 -----------------------------------------------
 Output   Saved 3 notes                          | >> _
```

Changes, in the same tab:

```
 Files  Changes 2           since 09:15                          Open in my editor
 main.reb    +2 -1   11   11     file: join %notes/ now
 lib/                12      -   write file text
   new.reb   +40          12 +   write/append file text
                          13 +   print "Saved"
                     13   14   ]
```

- **One next step on every screen.** It is the only filled button. All else is quieter:
  rows, links and icons.
- **Nothing empty.** A list with nothing in it says what will be there, and a part with
  nothing to show is not shown. The right side of Code & debug goes when the app resumes, and
  Changes is not there until something has changed.
- **It says how the app is doing,** always in the same place, with a coloured dot and a few
  words: running, paused, ended, or failed and why.
- **It looks like jebol.dev:** its colours, the logo's O, and light or dark as the system is.
- **It works in a small window,** beside a terminal or on half a laptop's screen. The parts
  at the sides fold away.

The order:

1. **The service.** Its messages are written down, and `messages.reb` checks them. Next, what
   the window does today moves behind them, then what this session changed, and then the LLM's
   tools. Its tests send blocks and read blocks, with no window.
2. **From a terminal and a browser.** Web sockets in the web build come first. `open` in
   `jebol-devtools.jar` starts the service and opens the window, which that jar then carries.
   With no screen, `open` and `run` serve a page and print the `ssh` line to paste on the other
   machine. The page's port can be chosen. Every request can be made from the jar as well, by
   its own name, as the owner works mostly over SSH: `java -jar jebol-devtools.jar
   set-breakpoint main.reb 12`, then `step-over`, `list-variables 1` or `get-changes`. It asks
   the service that is running, starts one if there is none, and prints the answer to be read,
   or as REBOL for a script to use. `new`, `run`, `test` and `package` stay as they are.
3. The tabs, with Start and Build with AI, and a folder picker of the window's own, as a
   browser's would show the wrong machine's folders.
4. Code & debug, with Changes.
5. Test and Package.
6. **Used by hand, as a person would,** on Linux, Windows, an ARM Mac and the owner's Intel
   one, and in a browser over SSH: cancelling, pressing twice, choosing the wrong folder,
   closing half way. Each fault is mended with a test that does what the person did.

This goal is done when a whole pass of step 6 finds nothing and the owner agrees.

**Next: how the service is built.** This is the plan for step 1, written 2026-12-27 from
reading the code. None of it is built or tried except where it says so. Before starting, see
that `git log ci/main..HEAD` is empty; if not, `ci status`, and `ci push` once CI is green.

The service first runs inside the window's own process, called directly and with no socket.
Then the window works all the way through, `TheDevtoolsWindowTest` and
`TheWindowSharesTheAppTest` show it, and the socket comes last, when all behind it is proven.

Its files go beside `messages.reb` in `tools/devtools-app/app/`. A client is an object with a
name, its permissions, its current app and a `send` function. `service/take-message client
text` reads the text, checks it with `check-request`, and answers through `send`. A test's
client keeps what it was sent, so a test sends blocks, reads blocks and needs no window. Every
answer and event a test sees is also checked with `is-answer` and `is-event`.

For each part: its tests first, seen to fail; then the code; then the window's own functions
for it are deleted and the window sends the request. Each is a commit of its own.

| | Part | Requests | Where that work is today |
| --- | --- | --- | --- |
| a | Clients, permissions, answers. What cannot be read, is unknown or is not allowed is answered and does nothing | `stop-service` | `messages.reb` |
| b | Apps and files. `read-file` refuses a path out of the app's folder, by `..`, a full path or a link | `list-dir` `open-app` `leave-app` `forget-app` `read-file` `set-java` | `window.reb`: `open-app`, `find-files`, `watch-files`. `tools.reb`: settings, `find-java` |
| c | Commands, each a process of `jebol-devtools.jar` | `create-app` `run-app` `restart-app` `stop-app` `package-app` `package-release` `stop-packaging` `run-tests` `stop-tests` | `window.reb`: `start-command`, `look-at-command`. `tests.reb`. `tools.reb`: `make-run-words` and those beside it |
| d | The debugger, and `get-app-status` with its waiting | all those of Debugging | `debug.reb`, which stays the service's line to the app. `StoppedApp` and `AppInHand` have the waiting |
| e | What this session changed | `get-changes` `start-session` | nowhere |
| f | The editor, and the LLM's permissions | `open-in-editor` `set-editor` `allow-llm` `block-llm` | `together.reb`, and `ai` in `DevtoolsCommand` |
| g | The socket, both keys, the file that says where the service is, and the hour | | `serve-http` in `httpd.reb` |
| h | The LLM's tools, one at a time | `list-windows` `perform-steps` `repeat-steps` `evaluate-code` `run-script` `describe-word` `describe-dialect` `check-dialect` | `tools/devtools/src/main/java/dev/jebol/devtools/llm/` |

What to know before each:

- **b. Two clients can have two apps open,** and the window keeps everything in one
  `workbench`. Each open app needs an object of its own: files, breakpoints, debugger, command
  and output. `debugger` is one object too, and becomes one made for each app.
- **c. One command runs at a time today.** The list lets an app be packaged while it runs, so
  each app has a process for each kind.
- **d. The debugger has no "run to this line".** Set a breakpoint there for the service
  alone, continue, and clear it at the next pause, wherever that is. It is never in
  `breakpoints`, and one the user already has at that line stays. The steps are the debugger's
  `next`, `stepIn` and `stepOut`, and `resume` is its `continue`.
- **e. Git was tried on Linux only,** with a very small app: 6 to 13 ms. A bare repository in
  the dev tools' folder, `--git-dir` to it and `--work-tree` to the app. At the start `add -A`
  and `write-tree`; later `add -A` and `diff --cached --no-renames --no-ext-diff --no-color`
  against that tree, with `--numstat` for the list. The app's own repository stayed as it was,
  and what was committed in it still showed. Still to see to:
  - A key must never be copied. An app with no `.gitignore` has nothing left out, so the
    service leaves out what `NewApp.whatGitIgnores` names, and `left-out` in `window.reb`.
  - The user's own git settings must not change the answer: line endings, hooks, a list of
    files to ignore. Test with such settings.
  - A Mac without Apple's developer tools has a `git` that only opens a dialog asking to
    install them. Find out without running it, and try this on the Mac.
  - `change` is a word of PARSE's own, so no rule can have that name.
- **g. `serve-http` listens on 127.0.0.1 unless told otherwise,** takes `port: 0` for any free
  port, does web sockets, and checks a page's origin with `origins`. Read how it treats a
  message in several parts, and one over its size. The key is compared before the socket is
  accepted. A page from another site, a wrong key, and a second service started beside the
  first each need a test. An LLM's key must never do what the owner's does.
- **h. The windows are reached through the debugger:** `AppUser` evaluates `app-user.reb` in the
  app, which the service can do as well. `run-script` starts `jebol-dev.jar --confined`. The
  words and dialects are described by Java, so `jebol-devtools.jar` gets a command that prints
  them. The tests in `llm/` stay as they are and must pass after each tool moves. When the last
  has moved, `open.json` and `look-for-open-app` go.

The checks: `./gradlew publishJebol`, then `./gradlew -p tools :devtools-app:functionalTests`,
and `:devtools:endToEndTests` for h. Processes, paths and git differ by system, so c, e and g
are run with `ci try-windows` and `ci try-mac` before they are pushed.

For the owner, when next here: is the hour right, after which an unused service stops? And
does the fixed Intel Mac app, in `spikes/release/`, still freeze when the folder choice is
cancelled? Nothing above waits for either.

### 35. Three tests of the page that failed once each

Two are explained. All three waited for something in Chrome, and got silence and no error.

| | Run 173, Windows | Run 174, the Mac | Run 178, the Mac |
| --- | --- | --- | --- |
| Test | `TheSqliteExtensionInTheBrowserEndToEndTest.isAbsentWithoutIt` | `AScheduledJobOnAPageEndToEndTest.aFiringWithNoPageRunsInTheServiceWorker` | `AScheduledJobOnAPageEndToEndTest.aJobCutOffWithItsPageRunsAgain` |
| What happened | the page printed nothing in 60 s | the job's script had not run after 120 s, and the service worker said nothing | the job was fired with its page open and had not begun in 60 s, in the page or in the service worker |
| What it usually takes | 1 to 4 s | about 1 s | about 1 s |
| Repeated on that machine | 394 alone, 116 with every processor busy, 62 after the tests that run before it: none failed | 449, 131 and 73: none failed | it failed the same way in run 179 |
| Cause | not known | the Mac's Wi-Fi was down from 12:07:43 to 12:07:51, and the job was fired in that time | the test put the job's script on its server after it opened the page, which had by then asked for it |

- **Run 174's cause.** Chrome drops a periodic sync asked for through its DevTools when
  it takes the machine to be offline, and says nothing. The test now waits for
  Chrome's word that it delivered the event, and fires again only when it did not. A job
  lost after that is JEBOL's fault.
- **Run 178's cause.** A page fetches its app's files once, as it starts. Run 179's
  message showed the job begun and `cannot read sync.reb`, and serving the script late on
  purpose gives the same output every time. Four tests of the class did it, and now
  serve the script before they open the page.
- **Ruled out for run 173:** a busy machine alone; the Android emulators, which started
  five minutes after it.
- **Fixed on the way, and not shown to be the cause of any:** a scheduled job was lost
  when its page was closing, its app had ended or another page of the site was open.
  The tests' own server answered one request at a time.
- **Not looked at:** whether the debugger's thread in `PageDebugger` changes how the
  page starts, and what else a whole CI run does around these two tests.
- **If one comes back,** its message now says what the page showed, what Chrome's
  console said, and which requests the server had and never answered. Read that first.

This goal is done when run 173 is explained and fixed, or the owner closes it.

### 34. Publishing JEBOL

**What this goal is for.** The owner, 2026-12-26: publish the jars, and give out the
dev tools both as a jar and as an app to download, for a Mac with an Intel processor,
a Mac with an ARM one, Ubuntu and Windows.

The order: goal 37, which the owner put before any release, 2026-12-26; the dev tools'
jar and apps on GitHub; the libraries on Maven Central; then Getting started.

The owner, 2026-12-25: decide which public repository JEBOL is published to, and be
clear on the path there. What the table says of where each goes is recommended.

| What | Where |
| --- | --- |
| `dev.jebol:jebol-core`, `jebol-full`, `jebol-debugger` | Maven Central |
| The Gradle plugin | the Gradle Plugin Portal |
| The distribution, `jebol-devtools.jar` and the dev tools' app for each system | GitHub Releases |

- **Few artifacts.** Central limits files, megabytes and releases a month for each
  publisher. Its page gives no exact limit, only that it starts at about the
  busiest tenth: 78 MB, 1,167 files and 7 releases a month. The core and
  full jars are 3.8 and 4.7 MB, before their sources; the dev tools' jar is 35 MB
  alone. The
  optional parts are in `jebol-full` and are not published one by one.
- **A fourth number in the version.** A version on Central can never be replaced,
  and JEBOL is always 3.22.5. So 3.22.5.1, 3.22.5.2, and `system/version` stays
  R3's. The owner agreed to it, 2026-12-26, for now: once JEBOL mends the faults a
  real 3.22.5 has too, it needs another scheme.
- **The name is `dev.jebol`.** The owner bought `jebol.dev` on 2026-12-25;
  `jebol.org` is somebody else's. The artifacts' group, the plugin's id and the Java
  packages all have it. After the first publish a change of name breaks every build
  that uses JEBOL.
- **`jebol.dev` is also the documentation's address.** GitHub Pages serves `docs/`
  as it is, under a domain of one's own, with the certificate `.dev` requires.

**The dev tools are tried as a user would.** The owner wants to
start a project with the window and the dev tools on another machine, to see how an
LLM does with it. First build the dev tools' zip under the new name and do the same
from an empty folder: open the window, make an app, tick Allow AI, connect an LLM,
run the app and change it. Until the app carries all it needs, the other machine needs a JDK 25,
Claude Code and a real screen.

**The dev tools come first, as an app to download.** The owner, 2026-12-26: the
installed app is self-contained, with nothing more to install, and it is
downloaded from GitHub before it goes to any system's store.

- **It needs no JDK, and does not carry a full one.** Today the app carries a
  cut-down Java that shows the window, and running, debugging and packaging an app
  need a JDK beside it. The carried Java gets only what those use, and the window,
  the packaging and the LLM's server all run on it.
- **`ci release` makes a release,** and only when it is asked for: the owner,
  2026-12-26. It releases what is on GitHub's main, under the number
  `JEBOL_RELEASE` gives, having built and tried it. It makes the jar alone so far.
- **Five downloads.** They are the app itself, as the dev tools package it today,
  and not installers:

  | Download | For | Built on |
  | --- | --- | --- |
  | `jebol-devtools.jar` | anyone with a JDK 25, on any system | CI's Mac, as no other makes its iOS part |
  | `.deb` | Ubuntu, x64 | CI's Linux |
  | the app's folder, zipped | Windows, x64 | CI's Windows |
  | the `.app`, ARM, zipped | a Mac with an M processor | CI's Mac |
  | the `.app`, Intel, zipped | a Mac with an Intel processor | not settled |

- **The Intel Mac's is not settled.** `jpackage` builds for the system and processor
  of the Java it runs on, and CI's Mac is ARM. To try first: an x64 JDK on that Mac
  under Rosetta, building and starting the app there. Rosetta is not an Intel Mac, so
  say on the download page what it was tried on.
- **Tried where nothing is installed.** On each system, with no Java on it: download
  and open it, make an app, run it, change it while it is open, debug it, and package it.
- **What packaging asks of the system.** On Windows the dev tools make the app's folder
  and a setup program. The setup program needs the WiX toolset, which Windows does not
  have, so the app either carries it, if its licence allows, or makes the folder alone. Android's SDK and Xcode are the makers'
  own and stay a thing to install, for those who make phone apps.
- **Unsigned at first.** Windows and macOS warn about an app from a maker they do
  not know. The download page says what to press. Signing is bought later, or comes
  with the stores.

The path to the rest:

1. The owner: an account on the Plugin Portal, a signing key, and a user token for
   Central, which its site shows only once. The account on Central is had.
2. The build: for each jar its sources, documentation, POM, checksums and
   signature, and a project outside this one that takes JEBOL from a local
   repository made so.
3. CI: `ci release` also makes the jars, signs them and uploads them to Central to be
   checked and not yet published, builds the outside project against them, and then
   publishes them there and on the Plugin Portal. The keys live with CI's other
   secrets.
4. **Getting started says how to get JEBOL, not how to build it.** The owner,
   2026-12-26. The guide's front page opens with the dev tools to download, for
   writing an app, and the libraries on Maven Central, with the lines to paste for
   Gradle and for Maven, for using JEBOL from Java. Building from source comes off
   it. This is done with the first publish, so that it never points at something
   that is not there.

Where the two addresses stand, 2026-12-26:

- **The guide's.** Done: https://jebol.dev/ serves the guide, with a certificate GitHub
  issued and renews, and Pages enforces HTTPS.
- **Central's.** Sonatype has verified the namespace `dev.jebol`, which covers every
  group below it. Its key stays as a TXT record on the domain, host `@`: Sonatype does
  not say what happens if it goes.
