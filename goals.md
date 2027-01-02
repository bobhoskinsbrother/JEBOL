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

The next new one is number 51.

### 37. The dev tools follow the life of an app

The owner, 2026-12-26, after using the app on an Intel Mac: the window is confusing and
not thought through, and JEBOL is not released until it is put right. It shows every
control at once, 39 of them with no app open, when only New and Open lead anywhere.

#### Remaining work

1. **Build an app with it.** The owner, 2026-12-31: building one on their own machine
   finds more than trying each platform by hand, which is no longer asked for. The
   app is a chat between devices, all in REBOL. Add a test that repeats each fault it
   finds, and fix it. The goal is done when the owner says so.
2. **What the chat has asked for since,** which waits until JEBOL is released. The owner,
   2027-01-02: the build and the release come first.
   - **SQLite takes the values that Postgres takes.** `sqlite/eval` refuses `ref!`,
     `email!`, `file!`, `date!`, `time!`, `url!` and `word!` with "bad parameter or other
     API misuse", and takes `string!` and `logic!`. `postgres/eval` takes a `ref!` and an
     `email!` as they are. The chat turns them into text itself meanwhile.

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
  and removed again. On Ubuntu the `.deb` is 87 MB, and 193 MB installed. `ci release`
  makes all of them round the one jar, and each has been built on the machine that is to
  build it, and opened there. A rehearsal of `ci release` made them all, 2027-01-02.
- **The window says when there is a newer version,** from
  `jebol.dev/assets/newest-version.txt`, and its button opens
  `jebol.dev/start/download.html`. The first is there, and a test holds it to
  `JEBOL_RELEASE`. The page is written, and is pushed just before the first `ci release`,
  as its links lead nowhere until then. It opens at the reader's own system, the owner,
  2027-01-02, and gives each way to have JEBOL there and when to choose it.
- **`ci release` makes a release,** and only when it is asked for: the owner,
  2026-12-26. It releases what is on GitHub's main, under the number
  `JEBOL_RELEASE` gives, having built and tried it. It makes the jar and the five
  downloads below, the `jebol` command's files for Homebrew and WinGet, and the libraries
  once there is a signing key. Once GitHub has the release it fills APT's repository and
  adds the formula to Homebrew's, `homebrew-jebol`. The keys and both repositories are
  there. `ci release rehearse` does it all but sends nothing, and passed 2027-01-02. What
  it cannot rehearse is the upload to Maven Central and to the Plugin Portal. Left:
  WinGet's manifests, which go to Microsoft's list as a pull request.
- **APT's repository is at `https://apt.jebol.dev/`,** the owner, 2027-01-02: a GitHub
  repository of its own, as each release brings a `.deb` of 82 MB. APT looks for upgrades
  where it found the last version, so the address cannot change after the first release.
  The repository, `apt-jebol`, and the domain's record are made. `ci release` replaces
  what it holds, its history too, so it never grows past one release. The
  address works over HTTPS, and the rehearsal's package was installed from its signed
  repository in a clean Ubuntu, and removed. GitHub takes no file over 100 MB, so the
  package has 18 MB left to grow.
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
    and package. Naming it as a dependency keeps the package near 82 MB, and nobody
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
    and `packageJebolForWinget`. The install, upgrade and removal of each are a test:
    WinGet's on Windows, Homebrew's on the Mac, and APT's in an Ubuntu with no network, in
    Docker. What is left of it: `ci release` publishes them; and `winget install` from
    Microsoft's repository, which can be tried only once it is there.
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
  may not be signed. Agreed, 2026-12-31. `ci release` publishes them as
  `checksums.txt.asc`, and the page says how to check a file against it.
- **The app says when there is a newer one.** A package manager upgrades the command, and
  nothing upgrades an app that was downloaded. Agreed, 2026-12-31.
- **The Intel Mac's app is built by CI.** `jpackage` builds for the system and processor of
  the Java it runs on, and CI's Mac is ARM. So CI builds it with an x64 JDK under Rosetta
  and starts it there, which is to be tried first. The download page says that it was
  tried only so. The owner put off trying it on an Intel Mac, 2026-12-31: goal 39, in
  `nice-to-have.md`.
- **Tried where nothing is installed.** On each system, with no Java on it: download
  and open it, make an app, run it, change it while it is open, debug it, and package it.
- **What packaging asks of the system.** Android's SDK and Xcode are the makers' own and
  stay a thing to install, for those who make phone apps. WiX is the same for a Windows
  setup program, and without it an app is its folder, zipped (decision 116).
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

1. The owner: an account on the Plugin Portal, whose key and secret
   `~/Code/jebol-ci/bin/keep-plugin-portal-key` asks for and keeps, and the signing key,
   which `~/Code/jebol-ci/bin/keep-signing-key` makes and keeps, showing it to nobody. Its
   public half then goes to the key servers that Central reads. The account on Central and its
   user token are had; the token is with CI's other secrets.
2. CI: `ci release` signs the libraries that `./gradlew :publishing:central:writeLibraries`
   writes, has Central check them, and publishes them once GitHub has the rest; a test
   builds an outside project against them. It also has the Plugin Portal check the plugin,
   made of the released jar, and gives it to the Portal once GitHub has the rest. Done but
   for the keys, and the Portal itself has not been asked yet, as it answers nothing without
   one. The Portal looks at a new plugin by hand, which can take a few days, so the docs
   name the plugin once it is there.
3. **The docs are brought up to date after the packaging and the release work,** the
   owner, 2027-01-01: how to install `jebol` with each package manager, how to upgrade and
   remove it, the dev tools' app, and every page that tells its reader to download the jar
   or to install Java first. Each command in them is run on the system it is for.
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
