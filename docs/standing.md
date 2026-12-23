# Where the port stands

The counts, the measures and the deliberate differences from a real 3.22.5 live
here and nowhere else. `README.md`, `docs/porting-guide.md`, the guide (`docs/index.html`) and
`CLAUDE.md` point here for them. What is left to do is `goals.md`.

## The measures

Measured on 2026-10-12 unless dated separately, the APK, ART and phone rows on
2026-11-18 and the web build row on 2026-11-06. The warm interpreter timings
on 2026-10-13 came from an arm64 Mac. An Intel Mac took about 122ms median
and 187ms p95. Compare each change against a baseline from the same machine.

| Measure                       | Reads                                                                                                                                                                                                             |
|-------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `fails-on-rebol-too.txt`      | 160 a real 3.22.5 also fails or never runs, and apart from them 1 JEBOL fails on purpose (`image-diff/part`, below)                                                                                               |
| `scripts/c-parity.py`         | 279 of 279 C functions match R3's surface                                                                                                                                                                         |
| `scripts/runtime-parity.py`   | 0 of 582 absent; 3 differ, all deliberate -- see below                                                                                                                                                            |
| `scripts/error-parity.py`     | 120 of Rebol's 142 error ids can be raised                                                                                                                                                                        |
| `PortingBacklogTest`          | reports `init-schemes` missing, wrongly -- see goal 5                                                                                                                                                             |
| `corpus/`                     | 1,136 of 1,136 entries pass                                                                                                                                                                                       |
| `jebol-core`                  | 3,537 KiB on 2026-12-23: the interpreter and the command line, with no dependencies and no extension inside (decision 100) |
| `jebol-full`                  | 4,429 KiB on 2026-12-23, of which the 2010 GUI is 75 KB before compression and the UTS #46 tables 56 KB. It has no dependencies and no extension inside (decision 100), and carries every optional part: R3's six Bulk compressors (decision 74) and, from its Bulk product, twelve modules, the whois and MIDI schemes, the named colours, the image codecs, fourteen natives, six checksums, two bases, thirty-six ciphers with RC4, six curves, and the window functions with the GUI (decision 99). |
| `jebol-interpreter`           | 2,990 KiB on 2026-12-22. Every platform carries it, with the UTS #46 tables out of it (decision 77) and the GIF, BMP and PNG code in `image-codecs` (decision 99). The nine extensions' jars beside it are 583 KB together, the six optional compressors' 461 KB, Brotli's 373 KB of it, and the other twenty-five optional parts' 374 KB, 139 KB of it `view`. |
| the Android APK               | 7,714 KB for the app (debug) on 2026-12-23, which carries `examples/r3-gui` and every optional part but `midi`; with three parts, as it was the day before, 7,199 KB |
| the iOS runtime               | its engine compiled natively on Linux, 2026-12-23: 54,028 KB with every optional part, 50,076 KB with the three it had, and 47,752 KB for `product: core` |
| an app of one's own           | 2026-12-23: `jebol-devtools.jar` 29,391 KB, with both desktop jars, both web programs, the eleven extensions and Android's runtime (decision 100). 2026-11-21: `jebol-devtools.jar` 15,407 KB (18,504 KB on 2026-12-19, with Postgres), carrying the shipped jar, the web runtime, SQLite and Android's runtime; `examples/an-app-of-ones-own` packaged as a `.deb` of 25,598 KB that unpacks to 93 MB with its own trimmed Java 25, an APK of 10,516 KB (debug) with its bundle 2,408 KB, and a site of 18,912 KB, nearly all of it `jebol-web.wasm` |
| the app on a phone            | Galaxy S24 Ultra, Android 16 (2026-11-20, `scripts/android-on-my-phone.sh`): `am start` 213 ms, first picture 3,102 ms after launch, tap to repaint 77 ms, a frame while dragging 49 ms (medians); taps split between 2 to 26 ms and 66 to 94 ms, and the 10 ms median of 2026-11-19 stayed at 70 to 78 ms with each of that day's changes undone in turn, so the split is the phone's rather than the app's; on 2026-11-18, before the touch work, first picture was 2,938 ms; the owner, 2026-11-17: "pretty quick" |
| the suites on ART             | 25,996 cases on 2026-11-20, none failing, 43 skipped with why: the JVM's functional cases less the corpus, the programs and JDK-only classes `docs/android-port.md` lists, with Android's own 172; the 39 end-to-end tests on each of the tablet and the phone, the site in Chrome skipped on the tablet, whose Chrome predates exnref; 76 minutes on the two emulators, the unit and end-to-end suites included; the end-to-end tests also pass on the owner's S24 Ultra, the two that reach the host through 10.0.2.2 skipped there |
| the web build                 | 16.9 MB of WebAssembly (5.1 MB gzipped) beside a 38 KB loader, a 9.6 KB worker and a 556 KB font; the whole site 17.6 MB, 5.4 MB gzipped                                                                          |
| a warm `Interpreter.create()` | 44 to 57ms median across runs (45.5ms on 2026-10-22, with the GUI carried and not loaded), 66 to 73ms p95, the first call 424 to 427ms; 16,300 of them per `./gradlew functionalTests` (`scripts/timing.py boot`) |
| the interpreter's speed       | 2026-12-20, Linux x86-64, JDK 25, `scripts/timing.py examples` (decision 97). Indexing the demo sources took 36.30 ms, exporting Material palettes 92.96 ms and building Soundex indexes 49.75 ms per batch, about 4.3 to 6.7 times as long as R3 3.22.5. |
| JEBOL's C against R3's own    | 2026-12-22, Linux x86-64, `scripts/timing.py native`: R3 3.22.5 and the C TeaVM makes of JEBOL, both built here by gcc 15.2 at `-O2`, every result checked against R3's. On whole scripts JEBOL's C takes 17 to 22 times as long as R3, on single kinds of work 20 to 31 times. The same jobs on JDK 25 take 4 to 6.5 times as long. It starts in 536 ms (R3 14 ms, the jar 1,044 ms), holds 107 MB for the example jobs (R3 15 MB) and is 49 MB on disk (R3 2.5 MB). Sampling a counting loop, 28% of the time is allocating and collecting memory, 15% small collections, 12% type tests and most of the rest the evaluator's own methods, each of which also records its references for the collector and checks for nulls. Appending to a block is among the slowest, and about half its time went on collecting memory when sampled. Link-time optimisation takes about 14% off and is not used. |

## Where JEBOL differs from a real 3.22.5 on purpose

- **`request-color`, `request-dir` and `request-file` answer `native!` where R3
  answers `function!`, on purpose.** R3 shells out to `osascript` on macOS
  only; JEBOL serves them through its own port. See `mezz/CHANGES.md` before
  changing it.
- **A TLS server must be trusted, where R3 trusts every one, on purpose.** An
  expired, self-signed, wrong-host or untrusted-root certificate reads in a
  real 3.22.5 and is refused here. The handshake is the host's own TLS, so
  what a platform's other programs read reads here too: TLS 1.2 elliptic
  curves, finite-field Diffie-Hellman, servers asking for a client certificate,
  Ed25519, 8192-bit RSA and Unicode hosts all read here and fail in a real
  3.22.5, and a chain sent out of order or with its leaf twice reads in both.
  A certificate issued for something other than a server is refused, and so is
  an RSA key under 1,024 bits, a chain of more than ten, and any TLS before 1.2.
  Whether a certificate has been revoked is not checked.
  Decisions 43 and 65, finding 222.
- **`random/secure` draws from the system's secure randomness, where R3's is
  the same numbers in every run, on purpose.** R3 passes each number of
  `random`'s own generator through SHA-1, and that generator starts from one
  fixed seed, so anybody can work out the numbers of a program that sets none.
  `random/seed` has no effect on `random/secure` here. `random` alone still
  gives R3's numbers. `RandomSecureCannotBePredictedTest`.
- **SECURE holds a script that tries to undo it, where R3's does not, on
  purpose.** `secure [secure throw]` stops any later change, which it never did
  in R3. The policies are kept and the question of `ask` is put outside the
  script's reach, so `system/state/policies` and
  `system/state/confirm-policy` do nothing here. DELETE, RENAME (both names),
  ECHO, IMAGE's load and save, LIST-ENV, reading `dns://` and ending a process
  with `access-os/set 'pid` are checked, and R3 checks none of them. So by
  default a script can no longer delete a file outside its own folder. A name
  covers what is beneath it and not a longer name that begins the same way.
  The `net` rule judges the host and port really connected to, not the port's
  `ref`, each datagram is checked, and in a browser http asks it too. Finding 265.
- **An address in an error of the http client has no password in it, where R3's
  has, on purpose.** Opening the port takes it out of `spec/ref`; `spec/pass`
  keeps it. `APasswordInAnAddressStaysOutOfErrorsTest`.
- **On Windows each string of a block given to CALL is one argument, where R3
  joins them with spaces, on purpose.** A string in quotes means what is
  between them, so a script written for R3 still works. A batch file is refused
  an argument with a new line in it. Finding 265.
- **The websocket client believes less of a server than R3's does, on
  purpose.** The answer to the handshake stops at 65,536 bytes and a message, in
  one frame or many, at 256 MB; `max-header` and `max-content` in
  `system/schemes/ws/spec` change that. The address is sent escaped, with its
  query, which R3 leaves out; its key and masks come from `random/secure`. An
  empty frame, a fragmented message, and one sent along with the handshake's
  answer are read, where R3 raises an error, wakes too early and drops it.
  `TheWebsocketClientWithstandsAHostileServerTest`.
- **The mail clients send a password only where it cannot be read on the way,
  where R3's send it in the clear, on purpose.** Over TLS, to this machine, or
  with `clear-text: true` in the port's spec; otherwise the port fails with an
  error that says so. POP3 upgrades with STLS whenever the server offers it, and
  `smtps` and `pop3s` use TLS on every port. A line break in an address is
  refused. SMTP does not ask ifconfig.me what to greet with. It also sends without
  signing in, and returns when the server has taken the message, where R3 raises
  an error after both; findings 238 and 262.
  `TheMailClientsWithstandAHostileServerTest`.
- **The lookup clients follow a server only so far, on purpose.** `whois` goes to
  at most five servers that an answer names, where R3 goes round for ever; `rdap`
  goes only to https addresses, and to ten for one question.
  `TheWhoisSchemeFromTheSourceTest`, `ARegistryNamesOnlyItsOwnKindTest`.
- **The MySQL client believes less of a server than R3's does, and can encrypt, on
  purpose.** `mysqls://` is JEBOL's own and checks the server's certificate;
  `mysql://` is not encrypted, as in R3. A query that starts with `[` is sent as
  text, where R3 runs it as REBOL. Every value is quoted for the server it goes to.
  One query holds one statement unless the port's spec has `multi-queries: true`.
  No file is sent to a server, only `mysql_native_password` signs in, and an answer
  stops at 256 MB unless `max-content` says otherwise. The database in the address
  is used, which R3 leaves out. Finding 263,
  `TheMysqlClientWithstandsAHostileServerTest`,
  `TheMysqlClientWithARealServerEndToEndTest`.
- **A file's stated size is not believed, on purpose.** Compressed data and
  pictures take memory as their own bytes fill it, so one that states a gigabyte
  and holds ten bytes is refused or read small. `decompress/size` stops one byte
  past the size. An image past 2,147,483,647 bytes is `no-memory`. Some of these
  files end a real 3.22.5. The MSDOS dates in `binary/read` that no calendar has
  read as none, where R3 makes a date with empty fields. A string cut short by a
  byte that is not text raises `invalid-chars`, where R3 never returns.
  `AStatedSizeIsNotTrustedTest`, `InflatingStopsAtTheSizeAskedForTest`,
  `APictureStatingAnImpossibleSizeTest`, `ADamagedPictureIsRefusedQuicklyTest`,
  `BytesAfterTheValueReadNeedNotBeTextFromTheSourceTest`, finding 264.
- **A `tls` server closes a client that has not shaken hands in 30 seconds, when
  the next one arrives, on purpose.** `handshake-time` in its spec changes that.
  `ATlsServerLetsGoOfIdleClientsTest`.
- **`do-thru` keeps its cache in the data folder, where R3 prefers `TEMP`, on
  purpose,** since it runs what it finds there.
  `TheThruCacheFunctionsFromTheSourceTest`.
- **R3's listening TLS server answers clients here, and answers none in a real
  3.22.5.** Finding 237.
- **The command line trusts the machine's authorities, and a certificate with
  a GeneralizedTime validity reads here, on purpose.** The keychain, the
  Windows root store and the Linux bundle are added to the JDK's, and
  `--cafile` adds a bundle of its own; the verdicts above still hold. The
  borrowed DER/CRT codecs now decode GeneralizedTime, which X.509 permits, so
  a server behind a company's TLS inspector reads here and stops a real
  3.22.5 at "Missing public key in certifiate". The nine github assertions
  that came off `fails-on-rebol-too.txt` for that reason are this divergence.
  Decision 47.
- **A file is judged by where it really leads, where R3 judges the path as
  text, on purpose.** A symbolic link in a script's own folder pointing out
  of it reads in a real 3.22.5 and is a security violation here, naming where
  it leads; a link leaving a host's `--root` is refused even with every policy
  at allow. Links that stay inside are followed. `AFileIsJudgedByWhereItReallyLeads`
  in `spec/natives.allium` and `ALinkLeavingTheRootIsRefused` in
  `spec/embed.allium`.
- **`httpd` listens on this machine alone and puts limits on a client, where
  R3's listens everywhere and has none, on purpose.** `listen: 0.0.0.0` in
  `serve-http`'s spec opens it to the network, which a server for a phone has to
  set. It refuses a request whose length is not sure, is chunked, or passes
  `max-header` or `max-content`; closes a client that is too slow; serves no file
  that a link puts outside its root; and refuses a websocket to another site's
  page. The settings are listed under `modules/httpd.reb` in `mezz/CHANGES.md`.
  A `tcp` or `tls` server takes `listen` too, and without it listens everywhere,
  as in R3. `HttpdWithstandsAHostileClientTest`.
- **An http or https port believes less of a server than R3's does, on
  purpose.** A reply's header stops at 65,536 bytes and its body, packed or
  unpacked, at 256 MB; `max-header` and `max-content` in the port's spec, or in
  `system/schemes/http/spec` and `https/spec`, change that, and `none` is no
  limit. A redirect loop stops at `system/options/http-redirects` even when the
  server closes each connection. A redirect from https to http is refused, and
  one to another scheme, host or port gets no `Authorization`, `Cookie` or other
  header that could be a secret. A line break in a header's value is refused. A
  cookie's `Secure`, `Path` and `Domain` are obeyed. An https reply of no
  declared length ends when the server ends the TLS session, where R3 waits and
  then fails, and is an error if the connection goes without that, where R3 takes
  it as whole; on iOS the two cannot be told apart, so it is taken as whole.
  `AReplyOverHttpsIsWholeTest`. Rebol's suite asserts none of it. There is no
  list of public suffixes, so a server under `co.uk` can still set a cookie for
  `co.uk`, and no limit on a slow reply's whole time, only 15 seconds between two
  arrivals. `TheHttpClientWithstandsAHostileServerTest`,
  `ARedirectNeverLeavesHttpsTest`.
- **A module the build carries is read from the build at every import, where
  R3 saves a copy at the first and runs that from then on.** So a file of its
  name in `system/options/modules` is not run in its place; `import` of a file
  name still takes any version. `AModuleTheBuildCarriesIsReadFromItTest`,
  decision 51.
- **A GIF's frame is the frames before it composed by their disposal methods,
  and a GIF of more than 256 colours is dithered, on every platform, on
  purpose.** JEBOL has its own GIF codec (decision 77), so frame 2 of
  an animation is what a browser shows of it; R3's Windows and macOS codecs
  hand back each frame on its own. Rebol's suite asserts three frames of an
  animation whose frames all keep what came before, and those agree.
- **An Android app's script cannot start a program, reads the clipboard only
  while the app is in front, and cannot send plain http where Android's
  policy forbids it, on purpose.** CALL refuses as a page's does and
  `system/options/boot` is none; a clipboard read from the background is
  none; `read http://` to a host the app's network security config does not
  name is `access no-connect` naming the policy. Decision 77 and
  `docs/android-port.md`, "Ports".
- **An Android app's script reaches the user's files only through Android's
  picker, at `%/picked/N/name`, on purpose.** R3 has no Android build. The
  path is the page's, so a script that picks and reads runs unchanged on
  both. What it reaches is the user's own document, not a copy. What a
  provider allows limits it: a write at a position is refused where the
  provider hands back a pipe rather than a file, as cloud drives may. A
  rename moves a file between folders only inside one picked folder, and
  only where the provider can move. A save the script never writes leaves
  the empty file Android made when the user tapped Save. `request-color` is
  a dialog of JEBOL's own, since Android has none. Decision 80 and
  `docs/android-port.md`, "The user's own files".
- **A finger's pointer event says `touch` in `event/flags`, and the 2010 GUI
  reflows, scrolls by finger and raises a soft keyboard, on purpose.** `touch`
  comes after R3's `double`, `control` and `shift`, and MAKE EVENT! sets it no
  more than R3 sets any flag. `size-class?` is JEBOL's own word, and
  `show-soft-keyboard`, which R3 declares and neither of its hosts serves,
  raises a keyboard where the screen has one. `zoom-window` is JEBOL's own
  too: a pinch no face takes zooms the window, as a phone browser does, and
  Ctrl with the wheel is a `zoom` that is R3's page of the wheel where no
  face takes it. The GUI's `layout-panel`
  shrinks a column towards its minimum where 2010's only grew it. Decision 79
  and the guide (`docs/index.html`), "Every screen".
- **An app has a history, and `system/catalog/event-types` has 53 types where
  R3 has 47, on purpose.** `back`, `forward`, `job`, `alarm`, `zoom` and
  `rotate` come after the C's last, so no index the C fixed moves; `zoom` and
  `rotate` carry their factor and angle in `event/data` beside the window,
  where R3 has one slot for both (decision 88); `go`, `go-back`, `go-forward`,
  `current-place` and `unsaved-work` are JEBOL's own words, and so are
  `foreground-service`, `scheduled-job`, `alarm`, `cancel` and `scheduled`
  (decision 81). Decision 50 and `spec/nav.allium`.
- **GUI-METRIC/SET arranges a window, where R3 answers `command-fail`, on
  purpose.** `gui-metric/set 'minimize win`, `'maximize`, `'restore` and
  `'activate` act on an open window gob and answer it; without `/set` the four
  are still `command-fail`, as in both hosts. In a browser they act on the
  page's surface, and `minimize`, `maximize` and `restore` reach a script
  there as events, as on the desktop. `spec/screen.allium`, decision 72.
- **DRAW's `effect` is `feature-na` at SHOW and `to image!`, where R3 paints
  nothing, on purpose.** No Rebol 3 paints an effect; JEBOL says so rather than
  show a picture missing something. An effect gob still shows and paints
  nothing. `spec/draw.allium`, decision 72, goal 16.
- **Shift held over the wheel scrolls nothing in a window, where R3 scrolls a
  line, on purpose.** Java on Windows and macOS hands a sideways scroll over
  as a wheel turn with Shift held, and cannot tell the two apart; R3 posts
  nothing for a sideways scroll, so JEBOL posts nothing for either.
  `ASidewaysTurnInAWindowPostsNothing` in `spec/screen.allium`, decision 50,
  finding 250.
- **A task's body runs, where R3 never runs it, on purpose.** R3 makes a
  task and DO answers it, but nothing ever starts the body: an obvious bug.
  JEBOL runs it where a host supplies a way to: on a thread of its own in a
  fresh interpreter on the JVM, which the console and the command line wire.
  The body crosses as a deep copy the child owns, made when DO is called.
  A browser runs none. `TheFateOfATasksBodyIsTheHostsToDecide` in
  `spec/natives.allium`, decisions 30 and 70.
- **No Java PDF implementation in the interpreter jar.** The borrowed codec is
  what Rebol has; more than that is a library the caller adds, which is goal 12.
- **bzip2 answers where its C never does.** Decision 62.
- **An operator with nothing on its left takes NONE here where R3 reads a
  cell it does not own.** `reduce next [5 <> 0 7]` is `[#(true) 7]` here and
  `[7]` there, `print <> 0` prints `true` here and the PRINT native there, and
  `reduce/into next [5 + 1] []` refuses `none!` here and `block!` there.
  An operator value met on its own is the same: `do reduce [1 :+ 2]` is refused
  in both, but `reduce reduce [1 :+ 2]` is `[3]` there.
  Everywhere R3's answer is deterministic, including the `missing-arg` its
  own suite asserts for `do next [1 <> 0]`, JEBOL answers the same.
  Decision 66.
- **On Windows the console's modes change nothing, and `read-key` reads no
  key.** R3's Windows device turns the console's own echo off and reads keys
  through the console API; JEBOL accepts `echo`, `line` and `error` there and
  does nothing, and answers none for a key. Linux and macOS answer as R3's
  posix host does. Decision 64.
- **A password past ASCII is read as UTF-8, where R3 makes one character per
  byte.** `aéb` is three characters here and four there. Decision 64 and
  finding 236.
- **SQLite is a jar beside JEBOL's, not inside it.** `jebol-sqlite.jar` serves
  Rebol-SQLite 3.46.0.0 on the command line and in a site built with it; without
  it `import 'sqlite` fails. It asks SECURE where the C never does, and answers
  where the C crashes. Decision 63 and `docs/sqlite-port.md`.
- **Postgres is a jar beside JEBOL's too.** `jebol-postgres.jar` has SQLite's
  commands and Rebol-Postgres's `postgres://` scheme over pgjdbc, on the desktop
  alone. Where it differs from the scheme is in `extensions/postgres/README.md`.
  Decision 63.
- **Vault is a third.** `jebol-vault.jar` reads secrets and short-lived database
  logins from HashiCorp Vault or OpenBao, on the desktop alone. It is REBOL and has
  no library. It has been run against a stand-in made from the server's API pages,
  and never against a real one. Decision 102.
- **The brotli module refuses what CVE-2026-111497 lets through.** Rebol-Brotli
  0.1.0 is built from a Brotli before the fix, so a real 3.22.5 that imports it
  waits for more input on a stream it should refuse, and overruns a buffer
  doing so; JEBOL refuses it, as Brotli 1.2.1 does. It also finishes a level 0
  or 1 stream given `none` where the C crashes. Decision 58 and
  `docs/brotli-port.md`.
- **The zstd module refuses damaged frames that 1.5.7 reads or waits on, on
  purpose.** One cut inside its header is an error, where the C never returns; one
  that reaches past its window is refused, where it could show data unpacked
  before; and one that holds less than it states is refused. The last two are
  zstd 1.6.0's own fixes. `docs/zstd-port.md`.
- **`check` on a vector or an image answers it, where R3 may raise.** The C
  walks the series' own memory a byte at a time, so `check make vector! [1 2
  3]` raises `bad-series` on the zero byte inside the first number, and
  `check make image! 2x2` the same. A JEBOL vector holds numbers, not bytes,
  so there is nothing to walk. CHECK is a debugging native that asks about
  memory rather than data, and the owner dropped a byte-exact one.
  `CheckAnswersTheSeriesItWasGiven` in `spec/natives.allium`.
- **`find` and `select` in a binary find every byte, where R3 finds none above
  127, on purpose.** `Find_Str_Char` gives up on any number above `0x7F`
  before it looks, so `find #{00FF} 255` and `select #{FF01} 255` are none in a
  real 3.22.5, under every refinement. A char or a binary needle finds 255 in
  both. Decision 71; `FindingAByteInABinaryFindsEveryByte` in
  `spec/natives.allium`.
- **`make image!` reads a block of tuples, where R3 refuses every block, on
  purpose.** `Create_Image` reads the block and never steps past it, so
  `make image! [2x1 [1.2.3 4.5.6]]` is `malconstruct` there. The block means
  what `Tuples_To_RGBA` makes it mean in APPEND and CHANGE: one tuple a pixel,
  a fourth byte as transparency (alpha 255 less the byte). A block holding
  anything else is `invalid-arg` naming that value, where R3's points past the
  block and names nothing. Decision 71; `ABlockOfTuplesIsOneTupleAPixel` and
  `ABlockOfTuplesHoldingAnythingElseNamesIt`.
- **`image-diff/part` clips a rectangle at the edge, where R3 answers 0%, on
  purpose.** `n-image.c` subtracts the size twice, so any rectangle running
  past the right or bottom compares nothing. A corner past the far edge is
  refused exactly as R3 refuses it. Rebol's own `image-test.r3` asserts the
  0%, and that one assertion is under "Assertions JEBOL fails on purpose" in
  `fails-on-rebol-too.txt`. Decision 71; `ARectanglePastTheEdgeIsClippedToIt`.
- **A second OPEN of MIDI or the clipboard is `already-open`, on purpose.** R3's
  MIDI actor connects again and drops the first connection without closing
  it; its clipboard on Linux refuses every action after the first OPEN with
  `expect-arg`. File, directory CREATE and crypt already refuse in both, and
  checksum, dns, console and event answer the port in both. Decision 71;
  `OpeningAnOpenMidiPortIsRefused` and `TheClipboardRefusesToBeOpenedAgain`.
- **Bytes R3 decodes to a string by its surrogate-pair bug hold U+FFFD for each
  invalid sequence, where R3 holds the raw bytes.** Which bytes are a string
  is R3's decision exactly (decision 71, finding 249); a JEBOL string is code
  points and cannot hold a byte that is not one. R3's LENGTH?, its walk and
  its MOLD of such a string disagree with each other and are not matched.
- **TO STRING!'s `invalid-utf` names the binary where the accepted run ends,
  counted from the binary's own position.** R3 counts from wherever its last
  joined pair left the decode and lays that on the binary's head: one byte
  early on a binary not at its head, negative after a pair. Rebol's suite
  asserts only the id. `BytesThatDoNotDecodeAreInvalidUtfToString`.
- **`decode 'text` of bytes that do not decode is `bad-media` wherever they
  fail.** R3 raises it when the failure is past the first byte and crashes when
  it is at the first, or straight after a joined pair. Finding 249.
- **DETAB and ENTAB work from a series' position to its tail, where R3 loses
  the tail, on purpose.** `detab next "ab^-c"` is "b   c" here and "b   " in a
  real 3.22.5. Decision 71; `TabbingWorksFromThePositionToTheTail`.
- **ENTAB keeps leading spaces pending at the end, where R3 drops them, on
  purpose.** `entab "  "` is "  " here and "" in a real 3.22.5. Decision 71;
  `EntabKeepsSpacesPendingAtTheEnd`.
- **BREAK, CONTINUE and THROW leave as soon as they run, where R3 can run on
  with the signal as a value.** As an operator's left side or in a `make
  error!` block, R3 hands the unwinding signal to what comes next:
  `loop 1 [break > 2]` is `invalid-compare` there and ends the loop here.
- **SELF outside any object is an object, where R3 hands back a `frame!`.**
  `type? :self` is `frame!` there: R3's own internal type, which has no value
  a script can use, so `reduce reduce [:self]` is `no-value`.
- **PICK of place 0 is none in every string.** R3 gives none for `pick "ab" 0`
  but raises `out-of-range` for `pick "áb" 0`: which one depends on whether
  the string has ever held a character past ASCII.
- **`encode 'jpeg` and `encode 'gif` answer on every system.** R3 on Linux has
  no encoder for either, so a test of the pair stops at the first step there
  and reaches the picture here.
- **MAKE of a string or a binary too large for the heap is `no-memory` at
  once.** R3 asks the system for the memory and Linux grants it before it is
  used, so `make "" 1632142002` succeeds there.
- **The mutation sweep's JEBOL keeps its files in memory.** Its SET-USER writes
  a new user's file there, where R3 is refused the home folder with
  `security`. This is the sweep's set-up, not the language's.
- **The mutation sweep cannot compare clocks and call stacks.** `delta-time`,
  a folder's date and `stack` give each side's own time, files and harness.
- **Text with letters past ASCII is compared by its characters.** R3's
  comparison stops at the shorter text or misreads the case of a letter past
  ASCII: `"" = "é"` and `"a" = "aé"` are true there, `"če" = "Če"` is false
  and `find [1 "če"] "Če"` finds nothing. Rebol's own suite expects accented
  text to be found by its characters, and it is here.
- **/PART counts characters, not octets.** R3 cuts UTF-8 text at an octet when
  the count is of one character or runs backwards: `append/part "" #"é" 1`
  is empty there and `"é"` here, and `insert/part "" ["ááá"] 2` leaves half a
  character. The two agree for ASCII. A string construct's position in the
  middle of a character moves to the next whole one here.
- **TO INTEGER! of text reads the whole number.** `to integer! "3.02961E+11"`
  overflows thirty-two bits in R3 and is `-2147483648`; here it is
  `302961000000`.
- **REPEAT over nothing is none.** R3 hands back whatever its result cell last
  held: `repeat x [] [x]` is `[]` there and another value the next time.
- **EXISTS? of the root folder is `dir`.** `exists? %/` is none in R3 on Linux,
  though `dir? %/` is true there.
- **JEBOL loads images on every system.** `image/load` is `feature-na` in R3 on
  Linux, and R3's build there has no `tiff` or `dds` codec. Bytes that are no
  image are `no-codec` with a zero, as the C's IMAGE has it; R3's Linux codecs
  say `bad-media`, and take a GIF that is only a header for an image of no
  size.
- **EXIT leaves as soon as it runs.** `try/all [attempt [exit and 'x]]` hands
  the unwinding signal to AND in R3, as BREAK does.
- **A struct layout is checked every time.** R3 files a layout under a hash that
  ignores how its words are written, so `make struct! [:a [uint8!]]` is
  `malconstruct` until `[a [uint8!]]` has been made, and then succeeds.
- **`++` and `--` never make a character that cannot exist.** `++` past the last
  code point and `--` past the first are `invalid-char` here, as adding is in
  both; R3 leaves a character no text can hold.
- **PARSE names the rule TO and THRU refuse.** `parse "<a>" [thru false]` is
  `parse-rule` in both, but R3 gives as its argument a cell it has already
  written over, `unset!`, where the argument here is `false`.
- **DECODE of `utc-time` leaves its input alone.** R3's codec rewrites the text
  it is given, so the `near` of a later error shows the rewritten text.
- **SORT leaves its series alone when its comparator raises.** R3 has already
  moved some of the values by then.
- **DO reads its text itself.** R3's DO calls LOAD, so the `where` of an error
  in `do {"}` starts `transcode case load either -apply-` there; here it starts
  at `do`. `load {"}` has the same `where` in both.
- **COLLECT keeps its place.** R3 loses values, or puts them in another order,
  when one COLLECT is inside another or KEEP takes a paren, PICK or COPY at the
  end of the input, and one such rule crashes it.
- **Bytes that are not UTF-16 or UTF-32 are named from the bad place.**
  `to string! #{FEFFD800}` is `invalid-utf` in both, but R3 works out the place
  wrongly, and it reads past the end of `#{FEFF00}`.
- **SORT/CASE of characters puts them in order.** R3 subtracts one unsigned
  character from another and never sees a negative answer, so
  `sort/case [#"b" #"B" #"a"]` is `[#"a" #"B" #"b"]` there and
  `[#"B" #"a" #"b"]` here.
- **A set operation with `/skip` reads a short last record as far as it goes.**
  R3 reads past the end of the block, so what `union/skip [1 2] [3 4] 3` gives
  there depends on what the memory held.
- **The image codecs are script codecs with no native `entry`.** `codecs/png`,
  `jpeg`, `gif` and `bmp` have `decode`, `encode` and `identify` here, where a
  real 3.22.5 has one `entry` handle for `do-codec`, so `codecs/png/entry` is
  `invalid-path`. Rebol's own suite allows for both forms: it checks
  `select codecs/png 'entry` before it calls `do-codec` on one.
