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
clear on the path there. What follows is recommended and not yet agreed.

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
  CI is green: 3,445 files name `org.jebol`.
- **`jebol.dev` is also the documentation's address.** GitHub Pages serves `docs/`
  as it is, under a domain of one's own, with the certificate `.dev` requires.

**The dev tools come first, as an app to download.** The owner, 2026-12-26: the
installed app is self-contained, with nothing more to install, and it is
downloaded from GitHub before it goes to any system's store.

- **It needs no JDK, and does not carry a full one.** Today the installer carries a
  cut-down Java that shows the window, and running, debugging and packaging an app
  need a JDK beside it. The carried Java gets only what those use, and the window,
  the packaging and the LLM's server all run on it.
- **An installer for each system,** built by CI on that system: a `.deb`, a
  `.dmg` and an `.msi`, put on a GitHub release from a green commit.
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
