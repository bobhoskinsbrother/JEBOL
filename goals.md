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

The next new one is number 36.

### 35. Two tests of the page that failed once each

Neither is explained. Both waited for JEBOL to start in Chrome, and both got silence
and no error. Run 175 is the first with the better messages. The owner, 2026-12-26,
looks at them if that run fails, and the rename in goal 34 is then not pushed until
the owner says so. If it passes, the rename need not wait for this goal.

| | Run 173, Windows | Run 174, the Mac |
| --- | --- | --- |
| Test | `TheSqliteExtensionInTheBrowserEndToEndTest.isAbsentWithoutIt` | `AScheduledJobOnAPageEndToEndTest.aFiringWithNoPageRunsInTheServiceWorker` |
| What happened | the page printed nothing in 60 s | the job's script had not run after 120 s, and the service worker said nothing |
| What it usually takes | 1 to 4 s | about 1 s |
| Repeated on that machine | 394 alone, 116 with every processor busy, 62 after the tests that run before it: none failed | 449, 131 and 73: none failed |

- **Ruled out:** a busy machine alone; the Android emulators, which started five
  minutes after each failure; another browser's tests at the same time, which 16
  passing runs on the Mac had too; a new Chrome on the Mac.
- **Fixed on the way, and not shown to be the cause:** a scheduled job was lost when
  its page was closing, its app had ended or another page of the site was open,
  which fits the Mac's failure. The tests' own server answered one request at a time.
- **Not looked at:** whether the debugger's thread in `PageDebugger` changes how the
  page starts, and what else a whole CI run does around these two tests.
- **If one comes back,** its message now says what the page showed, what Chrome's
  console said, and which requests the server had and never answered. Read that first.

This goal is done when a failure has been explained and fixed, or the owner closes it.

### 34. Publishing JEBOL

**What this goal is for.** The owner, 2026-12-26: publish the jars, and give out the
dev tools both as a jar and as an app to download, for a Mac with an Intel processor,
a Mac with an ARM one, Ubuntu and Windows. The rename to `dev.jebol` comes first
because nothing can be published under `org.jebol`. It is a step towards this and not
the end of it.

The order: the rename; the dev tools tried from their zip; the dev tools' jar and
apps on GitHub; the libraries on Maven Central; then Getting started.

The owner, 2026-12-25: decide which public repository JEBOL is published to, and be
clear on the path there. What the table says of where each goes is recommended.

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
  change breaks every build that uses JEBOL. "The rename" below says how.
- **`jebol.dev` is also the documentation's address.** GitHub Pages serves `docs/`
  as it is, under a domain of one's own, with the certificate `.dev` requires.

**The rename, `org.jebol` to `dev.jebol`: not started.** The owner, 2026-12-26: one
commit of its own, made with IntelliJ's tools and not a script, and what it changes
in plain text is checked. IntelliJ was asked three times that day and changed
nothing. What was learned:

- **IntelliJ moves the Java, and nothing else.** Move Package with "search in comments
  and strings" on and "search for text occurrences" off found 217,133 uses in about
  eight minutes. With text occurrences on it was still searching after fifteen.
- **Set the built test jars aside first.** It refuses while a
  `*-functional-tests.jar` under any `build/` holds `org/jebol`, and each Android
  build makes them again. Refresh the IDE after moving them.
- **Close the browser tests and the Gradle daemons first,** or the machine runs out of
  memory beside it. Commit or finish other edits too: it rewrites 3,500 files.
- **Then the 283 lines outside Java,** in about a hundred files: `docs/`, `scripts/`,
  `CLAUDE.md`, `NOTICE`, the Android manifests, the Swift, `buildSrc` and the build
  files. And the code IntelliJ does not have open: all of `tools/`, `ios/src/jvm/java`
  and `ios/src/main/java`.
- **The name is also written in other ways:** paths (`org/jebol`), two words
  (`"org", "jebol"`, in five scripts and two tests), page anchors
  (`src-main-resources-org-jebol-…` in `docs/project/build/files.html`), the names of
  the files in `META-INF/services`, and the window's identity in `DevtoolsWindow`.
- **Check it:** every changed line must be the old line with only the name different.
  On the machine it was tried on, `spikes/rename/` has that check (`check.py`) and the
  move itself (`move.kts`, run through the JetBrains server's `run_inspection_kts`).
- **CI must know both names first.** The change to `jebol-ci` is committed there and
  not pushed; push it before the rename.
- **Before the push:** every test here, the dev tools built with
  `-PpublishJebolFirst=true`, then Windows, the Mac, Android and the simulator.

**After the rename, the dev tools are tried as a user would.** The owner wants to
start a project with the window and the dev tools on another machine, to see how an
LLM does with it. First build the dev tools' zip under the new name and do the same
from an empty folder: open the window, make an app, tick Allow AI, connect an LLM,
run the app and change it. Until there is an installer, the other machine needs a JDK 25,
Claude Code and a real screen.

**The dev tools come first, as an app to download.** The owner, 2026-12-26: the
installed app is self-contained, with nothing more to install, and it is
downloaded from GitHub before it goes to any system's store.

- **It needs no JDK, and does not carry a full one.** Today the installer carries a
  cut-down Java that shows the window, and running, debugging and packaging an app
  need a JDK beside it. The carried Java gets only what those use, and the window,
  the packaging and the LLM's server all run on it.
- **Five downloads,** put on a GitHub release from a green commit:

  | Download | For | Built on |
  | --- | --- | --- |
  | `jebol-devtools.jar` | anyone with a JDK 25, on any system | any |
  | `.deb` | Ubuntu, x64 | CI's Linux |
  | Windows installer | Windows, x64 | CI's Windows |
  | `.dmg`, ARM | a Mac with an M processor | CI's Mac |
  | `.dmg`, Intel | a Mac with an Intel processor | not settled |

- **The Intel Mac's is not settled.** `jpackage` builds for the system and processor
  of the Java it runs on, and CI's Mac is ARM. To try first: an x64 JDK on that Mac
  under Rosetta, building and starting the app there. Rosetta is not an Intel Mac, so
  say on the download page what it was tried on.
- **Tried where nothing is installed.** On each system, with no Java on it: install,
  make an app, run it, change it while it is open, debug it, and package it.
- **What packaging asks of the system.** An `.msi` is made with the WiX toolset,
  which Windows does not have, so the app either carries it, if its licence allows,
  or makes a Windows package without it. Android's SDK and Xcode are the makers'
  own and stay a thing to install, for those who make phone apps.
- **Unsigned at first.** Windows and macOS warn about an app from a maker they do
  not know. The download page says what to press. Signing is bought later, or comes
  with the stores.

The path to the rest:

1. The owner: an account on Central with the namespace proved, an account on the
   Plugin Portal, and a signing key. The domain is had.
2. The build: for each jar its sources, documentation, POM, checksums and
   signature, and a project outside this one that takes JEBOL from a local
   repository made so.
3. CI: a tag on a commit that is green makes the jars, signs them and uploads them
   to Central to be checked and not yet published; the outside project is built
   against them; the owner publishes. GitHub Releases and the Plugin Portal follow
   from the same tag. The keys live with CI's other secrets.
4. **Getting started says how to get JEBOL, not how to build it.** The owner,
   2026-12-26. The guide's front page opens with the dev tools to download, for
   writing an app, and the libraries on Maven Central, with the lines to paste for
   Gradle and for Maven, for using JEBOL from Java. Building from source comes off
   it. This is done with the first publish, so that it never points at something
   that is not there.

Where the two addresses stand, 2026-12-26:

- **The guide's.** The domain's address records point at GitHub, and
  `docs/CNAME` names it. GitHub learns it when a commit that has the file reaches
  it, after a green run, and then issues the certificate, which can take a day; until
  then a browser says the connection is not private. Then check that
  https://jebol.dev/ opens and that Pages enforces HTTPS.
- **Central's.** The owner adds the namespace `dev.jebol` at central.sonatype.com and
  its verification key as a TXT record on the domain, host `@`. It is not there yet.
  Check the record with `dig +short TXT jebol.dev` before the owner presses
  Verify Namespace.
