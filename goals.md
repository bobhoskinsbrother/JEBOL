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

The next new one is number 47.

### 46. An event waits for the action that is running

The owner, 2027-01-01: before the rest of the packaging. In WhatsUp a click that came
while an action was in a `wait` ran its own action inside that wait. Eight of them, each
inside the last, ended the page with "Maximum call stack size exceeded".

1. **While an event's action runs, a plain `wait` takes no event of the windows.** It lets
   the time pass and the windows draw, as `wait/only` does. The events stay in the queue,
   in order, and their actions run when that one has ended. A wait for the windows
   themselves still takes them: `alert`, `request`, `do-events` and
   `wait gui-event-port`. So does a wait outside any action. R3's `wait` takes them in
   every case, and Rebol's own tests do not check it.
2. **Too much nesting of any kind is R3's `stack-overflow` error,** which a script can
   catch, before the browser's own limit ends the page.

**Done when** both are in the spec and the guide, the WhatsUp session's two small apps
pass in a browser with 30 clicks, and a page that nests too deep goes on.

### 37. The dev tools follow the life of an app

The owner, 2026-12-26, after using the app on an Intel Mac: the window is confusing and
not thought through, and JEBOL is not released until it is put right. It shows every
control at once, 39 of them with no app open, when only New and Open lead anywhere.

#### Remaining work

1. **Build an app with it.** The owner, 2026-12-31: building one on their own machine
   finds more than trying each platform by hand, which is no longer asked for. The
   app is a chat between devices, all in REBOL. Add a test that repeats each fault it
   finds, and fix it. The goal is done when the owner says so.

   Found and not yet fixed:
   - **`test --web` says only that the time ran out when the page dies,** and gives no
     result for the tests that had already passed. It says that the page died, and why.
   - **Tests do not start on a page while the script is in a long `wait`,** such as
     `wait 0:5:00` as its last line. In a window they do, as far as WhatsUp's session saw.
   - **`open --screen=web` ends with status 1 when its browser goes away,** with "no browser
     is attached to this screen" at `show`. It waits for a browser to come back.
   - **The debugger's calls leave out an action that is in a `wait`** while another one
     runs inside it. Stopped in the inner one, only that one is listed.
   - **`ai <app>` gives a misleading message** (`AiSettings`): the owner has not said yet
     whether to correct it.

#### How to deliver each feature

1. **Specify it in Allium,** in `spec/devtools-app.allium`, and run `./gradlew checkSpec`.
2. **Write failing tests** and see each one fail for the missing behaviour. Check them
   against the specification and the test rules in `CLAUDE.md`, with boundaries, failures
   and side effects.
3. **Build it, and review the diff** against the specification and `CLAUDE.md`.
4. **Run the affected tests** from `:devtools-app:functionalTests`,
   `:devtools-app:endToEndTests` and `:devtools:endToEndTests` with `./gradlew -p tools`,
   after `./gradlew publishJebol` if JEBOL changed. Try it on the systems it affects, with
   `ci try-windows` and `ci try-mac`. Commit each part separately.

### 44. A field that hides what is typed

The owner, 2027-01-01: before the rest of the packaging. WhatsUp's sign-in window needs it,
and `request-password` is a dialog of its own.

- **`password-field`** is a style beside `field`, whose text shows as dots. Its value is the
  text typed. Copying and cutting do nothing while it is hidden.
- **`set-face/field pass false 'hidden`** shows the text, and `true` hides it again, with the
  cursor and the focus kept.
- **On a page a password manager fills it in.**
- **A phone's keyboard is told** that it is a password, and does not remember it.

The rules are in `spec/gui-look.allium`, `spec/web.allium`, `spec/android.allium` and
`spec/ios.allium`. Left: its iOS test, which CI's Mac runs.
**Done when** a sign-in window with one works in a window, in a browser and on both phones,
and is in the guide.

### 34. Publishing JEBOL

**What this goal is for.** The owner, 2026-12-26: publish the jars, and give out the
dev tools both as a jar and as an app to download, for a Mac with an Intel processor,
a Mac with an ARM one, Ubuntu and Windows.

The order, the owner, 2026-12-31: packaging for APT, Homebrew and WinGet in the dev
tools; the `jebol` command and the dev tools given out that way; the dev tools' jar and
apps on GitHub; the libraries on Maven Central; then Getting started. Goal 37 goes on
beside it, and is done before any release.

Each way of giving it out is for somebody else. The owner, 2026-12-31:

| For | What they get | From |
| --- | --- | --- |
| Somebody at a terminal | the command `jebol`: `jebol-full`, the dev tools and what they need to run | APT, Homebrew and WinGet |
| Somebody who wants the window | the dev tools' app: a `.deb`, a `.app` and an `.exe`, signed or not | a download page on `jebol.dev`; GitHub Releases holds the files |
| Somebody with a Java project | `dev.jebol:jebol-core`, `jebol-full`, `jebol-debugger` | Maven Central |
| Somebody who wants the one jar | `jebol-devtools.jar`, which is too large for Central | GitHub Releases |
| Somebody with a Gradle build | the plugin | the Gradle Plugin Portal |

- **Few artifacts.** Central limits files, megabytes and releases a month for each
  publisher. Its page gives no exact limit, only that it starts at about the
  busiest tenth: 78 MB, 1,167 files and 7 releases a month. The core and
  full jars are 3.8 and 4.7 MB, before their sources; the dev tools' jar is 35 MB
  alone. The
  optional parts are in `jebol-full` and are not published one by one.
- **A fourth number in the version.** A version on Central can never be replaced,
  and JEBOL is always 3.22.5. So 3.22.5.1, 3.22.5.2, and `system/version` stays
  R3's. The owner agreed to it, 2026-12-26, for now: once JEBOL mends the faults a
  real 3.22.5 has too, it needs another scheme. Goal 38, in `nice-to-have.md`, would
  make it 3.23.1.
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

- **Each download is made on CI from one pinned Temurin,** tried where there is no Java,
  and removed again. On Ubuntu the `.deb` is 87 MB, and 193 MB installed. Left: making them
  all on CI, the Intel one among them, and the trials on Windows and the Mac.
- **The window says when there is a newer version,** from
  `jebol.dev/assets/newest-version.txt`, and its button opens
  `jebol.dev/start/download.html`. Left: both of those, with the files, their signed
  checksums, and what to press when Windows or macOS warns.
- **`ci release` makes a release,** and only when it is asked for: the owner,
  2026-12-26. It releases what is on GitHub's main, under the number
  `JEBOL_RELEASE` gives, having built and tried it. It makes the jar alone so far.
- **The download link works,** the owner, 2027-01-01. The README, the guide's front page,
  `apps/starting.html` and `debugging/llm.html` link to `jebol-devtools.jar` in GitHub's
  latest release, and there is no release, so each answers 404. The first release puts
  the jar there, and `ci release` then asks for the address those pages give, and fails
  if it does not get the jar whose checksum it published.
- **GitHub downloads.** The GitHub release includes these builds.

  | Download | For | Built on |
  | --- | --- | --- |
  | `jebol-devtools.jar` | anyone with a JDK 25, on any system | CI's Mac, as no other makes its iOS part |
  | `.deb` | Ubuntu, x64 | CI's Linux |
  | the app's folder, zipped | Windows, x64 | CI's Windows |
  | the setup program | Windows, x64 | CI's Windows |
  | the `.app`, ARM, zipped | a Mac with an M processor | CI's Mac |
  | the `.app`, Intel, zipped | a Mac with an Intel processor | CI's Mac, with an Intel Java under Rosetta |

- **`jebol` is the command there is now, and the dev tools' commands too,** the owner,
  2026-12-31. A script, an app's folder, a web address, the switches and the console
  with no argument all work as they do today. `jebol <command>` also does what
  `java -jar jebol-devtools.jar <command>` does. So a script or an app's folder that
  has a command's name is still what runs: `jebol test` runs the file `test` if there is
  one, and otherwise the app's tests. The owner agreed to the rest the same day:
  - **`jebol --help` lists the commands** after the switches.
  - **The package manager installs the Java.** The dev tools need a JDK 25 to run, debug
    and package. Naming it as a dependency keeps the package near 40 MB, and nobody
    has two.
  - **R3's nine extensions come with it,** beside the jar as in the distribution, so that
    `import` finds them.
- **The dev tools package for APT, Homebrew and WinGet,** as they do for Android and iOS:
  the owner, 2026-12-31. Anyone's REBOL can then be installed by a package manager, and
  JEBOL's own command is made with the same three. The owner agreed to the options the
  same day:

  | Asked for | What is written |
  | --- | --- |
  | `package --apt` | a `.deb` and a repository's folder, its index signed with the maker's key, for any static host |
  | `package --brew` | a formula, for a tap of the maker's own |
  | `package --winget` | the manifests that Microsoft's repository takes, and the installer they name |

  - **`app.reb` says what the command is called,** as `command: notes`, and where its
    downloads will be, as `downloads: https://example.com/notes/:version/`, where
    `:version` stands for the app's version, as a GitHub release has it in its address.
    `licence: "MIT"` is the third new field: WinGet's manifest must name one. Plain
    `package` leaves these three packages out.
  - **The tools write the files and the maker publishes them.** A host, a tap and a
    request to Microsoft each need the maker's own account. `ci release` does that
    for JEBOL's own.
  - **Done,** and decision 113 says how: `package --apt`, `--brew` and `--winget` for
    anybody's app, and JEBOL's own command with `packageJebolForApt`, `packageJebolForBrew`
    and `packageJebolForWinget`. WinGet's install, upgrade and removal are a test on
    Windows, and APT's are one in an Ubuntu with no network, in Docker. What is left of it:
    Homebrew's, on the Mac, whose test is written and has never run (it is in
    `spikes/held/` until it has); `ci release` makes the packages and publishes them; and
    `winget install` from Microsoft's repository, which can be tried only once it is there.
  - **Tried on each system:** a fresh install, a start, an upgrade from the release
    before, and removal, all through the package manager; and beside the dev tools'
    app of another version, as the two share one service. The install command goes in
    Getting started when that channel is live.
  - **Each try is torn down,** the owner, 2026-12-31: the app is uninstalled, and the
    machine is left as it was found, also when the try fails or is stopped partway.
    The next one starts by clearing what a stopped one left. A check after each
    finds nothing of these:

    | System | What a try adds, and takes away |
    | --- | --- |
    | APT | the package, by `apt purge`; its line in `sources.list.d`, its key in `keyrings` and its index in `/var/lib/apt/lists`; the Java it brought, if it was not there before |
    | Homebrew | the formula, the tap and its trust; the Java it brought, if it was not there before; what was downloaded for it |
    | WinGet | the package, its folder, its command's link and what it added to `PATH`; the setting that allows a manifest from a folder, put back as it was |
    | All three | the app's own files, its running service, the web server the try started, and the signing key made for it, which is never one of the maker's |
- **The download page gives each file's checksum,** signed with JEBOL's key, as the apps
  may not be signed. Agreed, 2026-12-31.
- **The app says when there is a newer one.** A package manager upgrades the command, and
  nothing upgrades an app that was downloaded. Agreed, 2026-12-31.
- **The Intel Mac's app is built by CI.** `jpackage` builds for the system and processor of
  the Java it runs on, and CI's Mac is ARM. So CI builds it with an x64 JDK under Rosetta
  and starts it there, which is to be tried first. The download page says that it was
  tried only so. The owner put off trying it on an Intel Mac, 2026-12-31: goal 39, in
  `nice-to-have.md`.
- **Tried where nothing is installed.** On each system, with no Java on it: download
  and open it, make an app, run it, change it while it is open, debug it, and package it.
- **What packaging asks of the system.** On Windows the dev tools make the app's folder
  and a setup program. The setup program needs the WiX toolset, which Windows does not
  have, so the app either carries it, if its licence allows, or makes the folder alone. Android's SDK and Xcode are the makers'
  own and stay a thing to install, for those who make phone apps.
- **Nothing is paid to release JEBOL,** on principle: the owner, 2026-12-31. No
  certificate or membership is bought, so only free signing is used:

  | For | Free signing |
  | --- | --- |
  | Maven Central and APT | a GPG key of JEBOL's own, for CI, with `hello@jebol.dev` on it, as the key is public |
  | Windows | SignPath Foundation signs open source for nothing, if it accepts JEBOL, and is then named as the publisher. The Microsoft Store signs what it gives out, and an account is free |
  | macOS | none: Apple's costs 99 dollars a year, so the app stays signed ad hoc |

  What is not signed is still given out, and its download page says what to press when
  Windows or macOS warns. An app maker who has paid Apple or bought a certificate can
  name it for the dev tools to use.

The path to the rest:

1. The owner: an account on the Plugin Portal and a signing key. The account on Central
   and its user token are had; the token is with CI's other secrets.
2. The build: for each jar its sources, documentation, POM, checksums and
   signature, and a project outside this one that takes JEBOL from a local
   repository made so.
3. CI: `ci release` also makes the jars, signs them and uploads them to Central to be
   checked and not yet published, builds the outside project against them, and then
   publishes them there and on the Plugin Portal. The keys live with CI's other
   secrets.
4. **The docs are brought up to date after the packaging and the release work,** the
   owner, 2027-01-01: how to install `jebol` with each package manager, how to upgrade and
   remove it, the dev tools' app, and every page that tells its reader to download the jar
   or to install Java first. Each command in them is run on the system it is for.
5. **Getting started says how to get JEBOL, not how to build it.** The owner,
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
