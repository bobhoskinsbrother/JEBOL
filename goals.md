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
  PARSE, and never does it. [The service messages](#the-service-messages) below specify
  the protocol. Blocks are sent over a web socket, whose scheme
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

#### How to deliver each feature

1. **Goal.** Identify the part of this goal the feature serves.
2. **Specify the feature here.** Describe what the user or client does, what happens,
   what can fail and what must stay intact. Include the messages and examples below.
3. **Write failing tests.** Run them against the existing code and observe each failure.
4. **Validate the tests before implementation.** Check them against the specification
   and the test rules in `CLAUDE.md`. Cover boundaries, failures and side effects.
   Verify each failure demonstrates the missing behaviour. Correct the tests and rerun
   them if needed.
5. **Implement the feature.** Move the work into the REBOL service, have the window
   send the request and remove the old implementation from the window.
6. **Validate the implementation.** Review the diff against the specification and the
   coding principles in `CLAUDE.md`, including naming, responsibilities and reuse.
   Run the affected suites and platform checks below. Commit each part separately.

#### How the service is built

Before starting, check `git log ci/main..HEAD`. If it lists commits, check `ci status`
and run `ci push` once CI is green.

The service first runs inside the window's own process, called directly and with no socket.
Then the window works all the way through, `TheDevtoolsWindowTest` and
`TheWindowSharesTheAppTest` show it, and the socket comes last, when all behind it is proven.

Its files go beside `messages.reb` in `tools/devtools-app/app/`. A client is an object with a
name, its permissions, its current app and a `send` function. `service/take-message client
text` reads the text, checks it with `check-request`, and answers through `send`. A test's
client keeps what it was sent, so a test sends blocks, reads blocks and needs no window. Every
answer and event a test sees is also checked with `is-answer` and `is-event`.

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

#### The service messages

The window, browser page, terminal and MCP adapter are clients of the same service.
Both sides use the PARSE rules in `tools/devtools-app/app/messages.reb`.
`TheServicesMessagesAreMatchedAndNeverDoneTest` checks the message forms.

##### An example

In this abbreviated exchange a window opens an app, runs it, and it pauses at an error. `>` marks what the
window sends, and `<` what it receives.

```
< [service-version release "3.22.5.1" messages 1]
< [permissions all]
< [recent-apps [[%/home/ada/notes/ "My notes"]]]
< [current-app none]
> [1 open-app %/home/ada/notes/]
< [current-app %/home/ada/notes/ title "My notes" entry %main.reb platforms [mac web]]
< [script-files [%main.reb %lib/store.reb]]
< [app-state idle]
< [1 succeeded]
> [2 run-app place window]
< [app-state starting place window]
< [app-state running place window]
< [app-output-printed "3 notes^/"]
< [app-state paused %lib/store.reb 12 reason error "store has no value"]
< [2 succeeded app-state [paused %lib/store.reb 12 reason error "store has no value"] output "3 notes^/" load-problems []]
> [3 list-calls]
< [3 succeeded [[1 "save-note" %lib/store.reb 12] [2 "on-click" %main.reb 30]]]
> [4 fly]
< [4 failed reason "there is no request fly"]
```

##### How messages are named

- **A request is a command:** a verb and what it acts on, as in
`list-calls` and `set-breakpoint`. `pause`, `resume` and
the steps act on the app, and have the names that debuggers give them.
- **An event says what happened,** in the past tense, as in `file-saved`
and `test-failed`.
- **What is current is named by a noun,** as in `breakpoints` and
`app-state`. It is sent on connecting, and again when it changes. Only a state is
called `paused` or `running`: the commands are `pause` and
`run-app`.
- **A value that does not explain itself has a label,** as in
`reason "no phone is attached"`.

##### Format

- **A message is one block,** sent as one text over a web socket. It is written with
MOLD, on one line.
- **A message is never evaluated.** TRANSCODE turns the text into values and runs
nothing. PARSE then matches them. Only words, numbers, strings, file names, URLs, dates, pairs
and binaries are accepted, each in its own place. A function, an object or a parenthesis is
rejected.
- **A request begins with a number** that the client chooses. It has one answer, which
begins with the same number: `succeeded` and the result, or
`failed reason "…"`, whose reason can be shown to a person.
- **An event has no number.** It is sent to every client that has that app open,
whichever of them caused it.
- **Answers can arrive in another order** than the requests. Packaging takes minutes,
and other requests are answered meanwhile.
- **A text without one block beginning with a request number** has no number to answer, so the client receives
`message-rejected`.
- **A file of the app is named from the app's folder,** as in `%lib/store.reb`.
A folder has its full path, in REBOL's form on every system: `%/C/Users/Ada/notes/`.

##### Connecting

The service listens on its own machine only, at an address with a key in it:
`ws://127.0.0.1:<port>/<key>`. There are two keys, one for the owner and one
for LLMs. The service writes its port and both keys to a file in the dev tools' own folder,
which only its user can read.

On connecting, a client receives `service-version`, `permissions`,
`recent-apps` and `current-app none`. `open-app` then sends that
app's `current-app`, `script-files`, `changed-files`,
`load-problems`,
`missing-settings`, `breakpoints`, `llm-permissions`,
`app-state` and latest `app-output-printed`. So a window that lost its
connection reconnects, opens the same app, and shows what it showed before.

The service can have several apps open. Each client has one current app, and its requests are
about that app.

##### Permissions

Each request needs a permission, shown in the third column below. The owner has them all. An LLM
has those that the owner allowed for its current app, and the service checks every request. An LLM
cannot be given *owner*, which covers a release, the editor, the LLM's own permissions and
stopping the service.

This restricts the LLM's tools, and nothing else it can do. An LLM that can run commands as the
same user can read that user's files, including the key.

##### Requests and their answers

Parentheses mark optional arguments. Square brackets are part of the message. Where the table gives no answer, it is
`succeeded` alone. `timeout` is in seconds.

###### Apps and files

| Request | Effect and answer | Permission |
| --- | --- | --- |
| `list-dir %/home/ada/` | Lists the files and folders in a folder, and which folders are apps: `[[%apps/] [%notes/ app "My notes"] [%todo.txt]]`. A folder's name ends in `/` | owner |
| `create-app %/home/ada/notes/` (`title "My notes"`) (`id "org.ada.notes"`) (`platforms [mac web]`) | Creates an app in a new folder. The answer has the folder | package |
| `open-app %/home/ada/notes/` | Makes this the client's current app. If the app is running, it keeps running | run |
| `leave-app` | Leaves the client with no current app. The app keeps running | run |
| `forget-app %/home/ada/old/` | Removes an app from the recent apps. Its files stay | owner |
| `read-file %lib/store.reb` | Reads one of the app's files, and no other file: `text "…"` | run |
| `open-in-editor %main.reb` (`12`) | Opens a file at a line in the owner's editor, on the service's machine | owner |
| `set-editor "code -g"` | Sets the command that opens the editor | owner |
| `set-java %/usr/lib/jvm/java-25/` | Sets the JDK to use | owner |
| `stop-service` | Stops every app, then the service | owner |

###### Changes in this session

| Request | Effect and answer | Permission |
| --- | --- | --- |
| `get-changes` (`%main.reb`) (`context 3`) | The lines changed in this session, in every file or in one: `[[%main.reb [[old-line 4 new-line 4 lines [unchanged "a: 1" removed "b: 2" added "b: 3"]]]]]`. `context` is how many unchanged lines to give around each change, 3 if left out | run |
| `start-session` | Starts a new session: changes are counted from the files as they are now. No file is changed | owner |

**A session** starts when the service first opens the app, and lasts until
`start-session` or until the service stops. It counts every change, whether an LLM or a
person made it, and does not know which of them did. The changes are only for reading: no request
undoes one. To change the code again, ask the LLM or open the file in an editor. The LLM has no tool
for this, because it edits the files itself.

**The service calls git** to compare the files. It has a repository of its own for
each app, in the dev tools' folder, and records the app's files there when the session starts. So
an app needs no repository, one that has its own is never touched, and changes that were committed
during the session still show. What the app's `.gitignore` names is left out, and so is
`build/`. A file that is not text has no lines to show, only that it changed. If git is
not installed, `changed-files` says so, `get-changes` fails with the same
reason, and everything else works.

`changed-files`, below, says which files have changed and by how much, and is sent
again after each save. So a window always has the list, and asks for the lines of the file it
shows.

###### Running

| Request | Effect and answer | Permission |
| --- | --- | --- |
| `run-app` (`place window`) (`device "Pixel 7"`) (`port 8080`) (`pause-on-errors every`) (`until-output "ready"`) (`timeout 60`) | Runs the app with its debugger on, in a `window`, `page`, `browser`, `android` or `ios`. The answer is the app's status | run |
| `get-app-status` (`until-output "saved"`) (`timeout 10`) | The answer is the app's status with its files as they are now, never as they were before a save | run |
| `restart-app` (`until-output "ready"`) (`timeout 60`) | Starts the app again in the same place, with its breakpoints. The answer is the app's status | run |
| `stop-app` | Stops the app, whichever client started it | run |

**The app's status** is
`app-state [running place window] output "…" load-problems []`. `output` is
what the app printed since this client's last answer. `seconds-since-save 3` follows if
a file was saved. The answer is sent as soon as the app pauses, ends, waits for its user,
or prints the text of `until-output`. A busy app is answered for after
`timeout`, which is 3 if left out.

###### Debugging

| Request | Effect and answer | Permission |
| --- | --- | --- |
| `set-breakpoint %main.reb 12` (`condition "x > 3"`) (`message "x is {x}"`) | Sets a breakpoint, or replaces the one at that line. With `message`, the app prints it and does not pause. The answer is `verified 13`, the line where it pauses, or `pending 12` while the app is not running | debug |
| `clear-breakpoints` (`%main.reb` (`12`)) | Clears every breakpoint, those of a file, or one | debug |
| `pause-on-errors uncaught` | Sets which errors pause the app: `uncaught`, `every` or `none` | debug |
| `pause` | Pauses the app where it is. The answer is the app's status | debug |
| `resume` (`until-output "done"`) (`timeout 5`) | Continues a paused app. The answer, here and for the next four, is the app's status after it | debug |
| `run-to-line %main.reb 20` (`timeout 5`) | Continues, and pauses at that line with no breakpoint set | debug |
| `step-into` (`timeout 5`) | Enters the call on this line, and pauses there | debug |
| `step-over` (`timeout 5`) | Runs this line with its calls, and pauses at the next | debug |
| `step-out` (`timeout 5`) | Finishes the current call, and pauses where it was called from | debug |
| `list-calls` | Lists the calls, the newest first: `[[1 "save-note" %main.reb 12]]` | debug |
| `list-variables 1` | Lists the variables of a call, in groups: `[["Local" [["text" {"Buy milk"}] ["notes" "[…]" 14]]]]`. The number at the end is a reference to a value with contents | debug |
| `inspect-value 14` | Shows a value by its reference: `value "[…]" contents [["1" {"Buy milk"}]]`. References expire when the app continues | debug |
| `inspect-value "customer/address"` (`call 2`) | Shows the value of a word, a path or code | debug |
| `set-variable 14 "text" {"Buy bread"}` | Sets a word, in the value with that reference, to the result of some code: `value {"Buy bread"}` | code |

###### Code and the language

| Request | Effect and answer | Permission |
| --- | --- | --- |
| `evaluate-code "1 + 1"` (`call 2`) (`target app`) (`timeout 10`) | Evaluates code in the paused app, or in a `session` of its own: `value "2" type integer! output ""`. An error in the code is the reason of `failed` | code |
| `run-script %found.reb` (`grant [read clock]`) (`folder %data/`) (`timeout 5`) | Runs an untrusted script, or code, with only the services granted: `outcome "…" output "…" service-requests ["read %/etc/"]` | code |
| `describe-word "append"` | Describes a word of the language: `text "…"` | code |
| `describe-dialect draw` (`"box"`) | Describes a dialect, or one of its commands: `text "…"` | code |
| `check-dialect layout "button {Add}"` (`target session`) | Checks a block against a dialect, and says how each part was read or where it fails: `text "…"` | code |

###### Using and testing the app

| Request | Effect and answer | Permission |
| --- | --- | --- |
| `list-windows` (`window 1`) (`with-picture`) | Lists the app's windows and what is in them: `windows [[1 "My notes" size 400x300 front [[button name add text "Add" position 10x10 size 80x24]]]]`. `with-picture` adds a PNG after `picture` | use |
| `perform-steps {click "Add"}` (`timeout 30`) | Clicks and types, in the steps that tests are written in. The answer has the windows afterwards | use |
| `repeat-steps` (`timeout 30`) | Performs the last steps again | use |
| `run-tests` (`file %tests/notes.reb`) (`name "a note is added"`) (`place browser`) (`device "Pixel 7"`) (`timeout 120`) | Runs the app's tests: `passed 7 failed 1 skipped 0`. Each result is also an event | test |
| `stop-tests` | Stops the tests | test |

###### Packaging, and the LLM's permissions

| Request | Effect and answer | Permission |
| --- | --- | --- |
| `package-app` (`platforms [linux web]`) (`as-service`) (`timeout 600`) | Creates packages for trying the app: `[linux %build/jebol/linux/notes.deb]`. `as-service` packages an app that runs with no window | package |
| `package-release` (`platforms [linux web]`) (`as-service`) (`timeout 600`) | Creates packages to publish, signed with the owner's key | owner |
| `stop-packaging` | Stops the packaging | package |
| `allow-llm [run debug]` | Sets what an LLM can do with this app: any of `run`, `debug`, `code`, `use`, `test` and `package` | owner |
| `block-llm` | Blocks LLMs from this app | owner |

##### What is current

Each of these is sent on connecting or by `open-app`, and again when it changes.

| Message | Meaning |
| --- | --- |
| `service-version release "3.22.5.1" messages 1` | The release of the dev tools, and the version of the message protocol. It is always first. A client written for another version says so and disconnects |
| `permissions all`, `permissions [run debug]` | What this client can request |
| `recent-apps [[%/home/ada/notes/ "My notes" running]]` | The apps opened before, the latest first, and which are running |
| `current-app %/home/ada/notes/ title "My notes" entry %main.reb platforms [mac web]`, `current-app none` | The client's current app, as its `app.reb` declares it |
| `script-files [%main.reb %lib/store.reb]` | The app's scripts |
| `changed-files since 27-Dec-2026/9:15:00 [[%main.reb modified added 12 removed 3]]`, `changed-files unavailable reason "git is not installed"` | The files changed since the session started, and how many lines were added and removed. Each is `modified`, `created` or `deleted` |
| `load-problems [["missing ]" %main.reb 14]]` | What prevents the app's files from loading. It is empty when they load |
| `missing-settings [icon "the file icon.png is not there"]` | What `app.reb` needs before the app can be packaged |
| `breakpoints [[%main.reb 12 verified condition "x > 3"]]` | Every breakpoint, whichever client set it |
| `llm-permissions [run debug]`, `llm-permissions blocked` | What an LLM can do with this app |
| `app-state idle` | The app is not running |
| `app-state starting place android device "Pixel 7"` | The app is starting |
| `app-state awaiting-browser place page address http://127.0.0.1:8080/4f/` | The app's page is served, and no browser has opened it |
| `app-state running place window` | The app is running |
| `app-state paused %main.reb 12 reason breakpoint` | The app is paused. The reason is `breakpoint`, `step`, `request`, `start` or `error "…"`. There is no file or line if none of its code has run |
| `app-state ended reason "…"`, `app-state failed reason "…"` | The app ended, or could not start |

##### What happened

| Event | Meaning |
| --- | --- |
| `file-saved %main.reb` | One of the app's scripts was saved |
| `app-output-printed "3 notes^/"` | The app printed a text |
| `tests-started` | The tests started |
| `test-passed %tests/notes.reb name "a note is added"` | A test passed |
| `test-failed %tests/notes.reb name "a note is lost" reason "…" line 9` | A test failed. The line is left out if it is not known |
| `tests-finished passed 7 failed 1 skipped 0` | The tests finished |
| `packaging-started` | Packaging started |
| `packaging-output-printed "…"` | Packaging printed a text |
| `package-created linux %build/jebol/linux/notes.deb` | A package was created |
| `packaging-finished` | Packaging finished |
| `llm-connected name "Claude Code"`, `llm-disconnected name "Claude Code"` | An LLM connected or disconnected |
| `action-performed by "LLM" description "ran the tests"` | Another client did something with this app |
| `message-rejected reason "…"` | The message has no request number the service can answer |
| `service-stopped reason "…"` | The service stopped. It is always last |

##### The LLM's tools

The `mcp` command translates each of its tools to requests, and their answers to the
text it gives an LLM today.

| Tool | Requests |
| --- | --- |
| `run_app` | `open-app`, then `run-app`, or `get-app-status` if it is running |
| `check_app` | `get-app-status` |
| `stop_app` | `stop-app` if `run_app` started it, or `leave-app` if not |
| `see_app` | `list-windows` |
| `use_app` | `perform-steps` or `repeat-steps` |
| `test_app` | `run-tests` |
| `set_breakpoint`, `clear_breakpoints` | `set-breakpoint`, `clear-breakpoints` |
| `resume` | `resume`, `pause`, `step-into`, `step-over` or `step-out` |
| `look` | `list-calls`, `list-variables` and `read-file`, or `inspect-value` |
| `evaluate`, `run_script` | `evaluate-code`, `run-script` |
| `word`, `dialect`, `match` | `describe-word`, `describe-dialect`, `check-dialect` |
| `new_app`, `package_app` | `create-app`, `package-app` |

##### When the service stops

The service keeps running when a client disconnects. On `stop-service` it stops the apps,
answers the owner, then sends `service-stopped` to every connected client. This is the last
message even if another request arrives during shutdown. The service also stops by itself
after an hour with no client connected and no app running.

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
