# Goals

What is left to do on this port, in one order. A finished goal, or a finished
part of one, is deleted; what it said is in the git history.

Nothing else goes here. What has been decided is in `docs/decisions.md`, where
the port stands and where it differs on purpose is in `docs/standing.md`, and
how to work on any goal is in `docs/porting-guide.md`.

---

## The goals

Ordered by importance. The owner, 2026-12-22: the goals above the line get the
port ready to be used in earnest, so that use finds what is wrong with it. The
ones below the line wait until those are done.
Agreeing with the C comes before improving on it: a place where JEBOL answers
something a real 3.22.5 does not is a defect.

### 30. Everything only R3's Bulk product has becomes optional

The owner, 2026-12-22: this comes first, before the security goal.

The core is meant to be R3's Core product (decision 74). The rest of what R3's
Bulk adds moves to `optional/` (decision 99, which says how a part carries a
REBOL file). The six compressors have moved, and so have eleven modules: mysql,
daytime, csv, xml, html-entities, plist, bbcode, wav, ico, swf and pdf.

What `include-rebol-bulk` in `rebol3-source/make/rebol3.nest` adds to
`include-rebol-core`, still to move:

- *Protocols:* `prot-whois`.
- *Codecs:* the image codecs, and the PNG `filter` and `unfilter` natives, which
  the pdf part uses.
- *REBOL files:* `mezz-colors`, `prebol`.
- *Natives and methods:* the image natives, `delect`, `form-oid`, base 36 and
  base 85, the MD4, RIPEMD-160 and SHA3 checksums.
- *Ciphers and curves:* DES, RC4, ARIA, Camellia, ChaCha20,
  ChaCha20-Poly1305, the CCM and CBC modes, and the Koblitz and Brainpool
  curves.
- *Devices:* view, audio, midi, serial.

**The exact list is `what-only-r3-bulk-holds.tsv`,** 174 entries by which
`./r3-head` exceeds `./r3-core`, written by `scripts/what-bulk-adds.py`.
What JEBOL's core still holds is in `what-of-bulk-is-still-in-the-core.tsv`,
155 entries. Two more are in neither file's reach: `request-color` is not a
native here, and `prebol` is served by address like `httpd`, its file still in
the core jar. `WhatTheCoreHoldsOfR3sBulkFromTheSourceTest` fails if the core gains an
entry, or loses one while the list still names it, so each move takes its
lines out of that file.

R3's own Linux Core and Bulk have no view, audio or MIDI, which are for other
systems, so the transcript cannot show those three. The image file codecs are
Bulk too: R3's Linux Core reads no PNG, GIF, JPEG, BMP or QOI.

1. *The mechanism.* An optional part can carry a compression method or a REBOL
   file. It has to carry natives, a codec in Java, a cipher or a checksum as
   well, without the core naming any of them.
2. *What a script sees without a part,* read from `./r3-core`. ENBASE with base
   36 or 85 raises `feature-na`, and RC4 raises an error though its word is
   still there. An absent module is settled:
   `AModuleInAnAbsentOptionalPartFromTheSourceTest` gains a row for each.
3. *What the core itself uses.* A part that the core, the window, the web page
   or TLS depends on is found before it moves. Of the REBOL files, `r3-gui`
   uses `delect`, and `codec-der` uses `form-oid` but has its own when it is
   missing. The Java is still to be searched.
4. *The moves,* the other REBOL files next, each with its tests, and with
   Rebol's suite run both ways as the compressors' is.

The shipped desktop jar merges every part, so its scripts see no change. What
the site and the Android and iOS apps carry is written down for each part.

The other modules, `httpd`, `websocket` and `github` among them, are in
neither product: R3 downloads them. They are outside this goal.

**Done when** a test shows the core has nothing that `./r3-core` lacks, other
than what `docs/standing.md` names on purpose, and every part passes its own
tests and its share of Rebol's suite.

### 28. Look for security holes, starting where bytes come in

JEBOL reads things a stranger can write: scripts, web pages, images,
archives, certificates, database replies. Nobody has yet read it asking what
a hostile one could do. This is that review, wherever data crosses into JEBOL
or JEBOL acts on the machine.

**First, write down what is trusted.** One page in `docs/` saying who the
attacker is on each path (a server, a file, a page's visitor, a script run
with grants withheld), what each may do, and what `secure` and the host
grants promise. A finding is a broken promise from that page.
A script run at the command line is trusted by default, so what it may do
there is not a finding.

**Then each path, most exposed first:**

1. *The network.* `prot-tls.reb`, the certificate natives and
   `JavaCertificateAuthority`: chains, names, expiry, downgrade, and lengths
   in a record or a DER value that lie. The http scheme: redirects from https
   to http or to a `file:` url, credentials sent on to another host, header
   injection from a url or a field with a line break in it. `httpd.reb`:
   paths that climb out of its root, request smuggling, requests that never
   end. The Postgres and MySQL protocols: a server's own lengths, and SQL
   built from text.
2. *Decoders.* Every codec, compressor, image reader, `binary/read` and the
   scanner itself, on malformed input: a declared length past the end, a size
   that overflows an `int`, a small file that asks for gigabytes, input
   nested deep enough to exhaust the stack, a loop that never advances. Each
   must raise a REBOL error, in bounded time and memory.
3. *The confinement.* Every native and port that reaches the machine, against
   `secure` and the grants: `..`, symbolic links, a check made on one path
   and an open made on another, `call`'s shell quoting on each system, an
   extension or module loaded from a folder someone else can write, and any
   way for a confined script to reach the loader's or the system's words.
4. *Native memory, where a buffer really can overflow.* Java checks its
   arrays; these do not: the desktop's foreign calls that `reinterpret` a
   pointer to a length the system gave (`WinRt`, `ObjC`, `LinuxLibc`, the
   cameras, `WindowsToasts`), several of them to `Long.MAX_VALUE`; the C under
   `ios/src/main/c`; and TeaVM's generated C, whose own bounds checks need
   confirming as switched on. Run the C under AddressSanitizer and UBSan.
5. *The page and the apps.* Text that reaches the page as markup, messages
   from another origin, what is kept in the browser's storage; Android's
   exported components, intents and deep links; `AppActivation`'s socket and
   who may write to it; the text put into toasts, timers and service files.
6. *Secrets and randomness.* Passwords and keys in error messages, logs,
   molded ports and temporary files; `random/secure` really secure on every
   platform; comparisons of digests that stop at the first difference.
7. *What is built and shipped.* Known vulnerabilities in the extensions'
   and Android's dependencies, the ported C against its projects' published
   fixes since the version ported, and the checksum of everything the build
   downloads.

**Checked against OWASP.** The Top 10 for web applications and for mobile,
with ASVS and MASVS as the detailed lists, add these to the paths above:

- *Requests to places the caller should not reach.* A url from outside, or a
  redirect, that lands on `localhost`, a private address or a cloud's metadata
  service, and a name that resolves differently between the check and the
  connection.
- *Data that becomes code.* What `load`, `import`, `do` and `decode` run or
  bind when the text came from outside, and whether there is one documented
  safe way to read untrusted REBOL data.
- *XML entities.* `codec-xml` and `codec-plist` on a DOCTYPE: external
  entities, and entities that expand into each other without end.
- *Archive names.* A zip, tar or ar entry called `../../x`, an absolute path,
  or a link out of the folder.
- *Integrity of what is fetched and run.* `import` of a url, `upgrade`, the
  thru cache: is a checksum there, checked before anything runs, and who can
  replace the cached copy?
- *Unsafe defaults.* Which address `httpd` listens on, whether its error
  pages and folder listings show paths or unescaped names, the headers it
  leaves out, and whether `websocket` checks the origin.
- *Failing open.* Every catch on a security path: a certificate, a grant, a
  `secure` rule or a signature that cannot be read must refuse, not allow.
- *Logs.* Secrets in `httpd`'s and the ports' logs and in Android's logcat,
  and a line break in a request that forges a log line.
- *Data at rest on a phone.* What an app keeps, whether backups copy it, and
  whether other apps can read it.

Accounts, sessions and login limits are left out: JEBOL has none of its own.

**How it is checked.** Reading finds the logic faults; a fuzzer finds the
decoder faults. Goal 15's sweep already mutates values, and the same shape
over bytes, seeded from the suite's own files with a time and memory limit
per case, covers path 2 without a new dependency. Everything runs against
servers and files the tests make, never a live site.

A hole is fixed when it is found, with a test that fails without the fix. One
that R3 has too is still fixed, and goes in `docs/standing.md` as a
difference on purpose.

**The plan, agreed by the owner on 2026-12-22.** Each step goes spec, failing
tests, fix, then the note in `docs/standing.md` where JEBOL now differs from
R3.

1. *The trust page*, `docs/security.md`. With it, correct
   `docs/access.html`, which says SECURE can only restrict access further. A
   script can undo its own `secure [file throw]` with `secure [file allow]`,
   as in R3, unless it also sets `secure [secure throw]`.
2. *The network.* Close the holes listed below, `httpd`'s request limit first,
   since one request ends the server. Then review what has not been read yet:
   the TLS session, the rest of the certificate code, Postgres, the other
   protocols and the `websocket` client. MySQL is last, in `optional/mysql`,
   where goal 30 will have put it.
3. *Decoders.* The GIF below, then the byte fuzzer.
4. *The confinement.* Every native and port that reaches the machine, each
   checked against `secure`, the grants and `--root`.
5. *Paths 4 to 7*, in their order above.

**Three behaviours the owner chose, 2026-12-22.** Each differs from R3, and
Rebol's own suite asserts none of them.

- `secure`'s file rule covers `delete` and `rename`, as writes. Both of
  `rename`'s names are checked.
- `httpd` listens only on this machine unless its spec opens it to the
  network. What serves to a phone has to set that.
- A redirect from https to http is refused with a catchable error.

**How the network fixes are tested.** Every server is one the test starts.

- *Https to http:* the local TLS server
  `UntrustedServersAtTheCommandLineEndToEndTest` uses, with a certificate from
  the test root, redirects to a plain http server in the same test. The script
  gets the error, and the http server receives no request. No Docker.
- *Credentials across a redirect:* two servers in one test, reached as
  `127.0.0.1` and `localhost`, so that they are two hosts.
- *Hostile database replies:* a fake server, since a real one never sends
  them. `hostile_mysql.py` holds the packets.
- *MySQL in ordinary use:* a real server in Docker, beside the Postgres tests:
  sign in, query, read the rows. The client knows only `native_password`,
  which MySQL 8.4 turns off by default and 9.0 removed, so the image has to be
  8.0 or a MariaDB. No test connects it to a server today.
- *Request smuggling:* a real nginx in Docker in front of `httpd`, since it
  takes two servers that disagree about where a request ends.

**Holes known and open.** Found on 2026-12-22 by running JEBOL against hostile
servers and files on this machine, except where marked as read only. The
probes are in `spikes/security`, which git ignores: `hostile_http.py`,
`hostile_httpd.py`, `hostile_mysql.py`, `decoders.py` and `second.py`. Each
becomes a test with its fix.

- `httpd` puts no limit on a request. One whose header never ended used up a
  256 MB heap after about 6 MB and 18 seconds, and the server exited. Not tried
  in R3. The whole buffer is searched again at each read.
- `httpd` listens on every address. Seen with `ss`.
- *Read only:* `httpd` gives a client fifteen more seconds at each read, so
  one that sends a byte at a time holds its connection for ever.
- *Read only:* `httpd` ignores `Transfer-Encoding`. A request with both that
  and `Content-Length` was answered 200 where it should be refused.
- *Read only:* `httpd`'s websocket takes a frame of any declared length up to
  64 bits, takes unmasked frames, and never looks at `Origin`. The
  `websocket` client puts no limit on a frame either.
- *Read only:* the http client puts no limit on a reply's header, body or
  chunks.
- `httpd` serves a file outside its root through a symbolic link inside it.
  Not tried in R3.
- A GIF that claims 65535 by 65535 pixels ends JEBOL with an uncaught
  `NegativeArraySizeException` from `LzwDecoder`: the width times the height
  overflows an `int`, and `try` does not catch it. R3 segfaults.
- A redirect to another host is sent the first request's headers,
  `Authorization` and API keys included. R3 does the same. *Read only:* the
  first host's `Cookie` goes with them, since `make-http-request` puts it into
  the same headers.
- `system/options/http-redirects` does not stop a redirect loop when the
  server closes each connection: `do-redirect` opens the port again, which
  sets the count back to nought. One `read` made 9,985 requests in ten
  seconds. R3 does the same.
- A line break in a header's value adds a header to the request. One in a
  url's path is escaped. R3 does the same.
- A cookie's `Secure` and `Path` are stored and never applied, so it is sent
  over http and to every path. R3 does the same.
- `secure [file throw]` allows `delete` and `rename`. R3 does the same.
- *Read only:* `set-cookies` takes any `Domain`, so one site can set another's
  cookie.
- *Read only:* `httpd`'s folder listing writes file names into the page
  unescaped.
- *Read only:* `JavaCertificateAuthority` does not check that a certificate
  was issued for a server.

*In `prot-mysql.reb`*, R3's own client, put to a fake server on 2026-12-22:

- A query string that starts with `[` is loaded and evaluated as REBOL, so
  text from outside passed to `send-sql` can run code. R3 does the same.
- `to-sql` leaves a `char!` unescaped, so `#"'"` reaches the query as a bare
  quote. Seen in R3; JEBOL hung before it sent the query.
- It tells every server it accepts `LOAD DATA LOCAL`, which lets a server ask
  for any file by path. Nothing is sent today, in JEBOL or R3, only because
  `file-name` is never declared and the reply raises `not-defined`. Refuse the
  request and stop offering it, rather than declare the word.
- *Read only:* it never uses TLS, so queries and rows cross the network in the
  clear, and it offers several statements in one query, which makes an
  injection worse.
- It takes any sign-in reply but an error as success. A server that asked for
  `caching_sha2_password` was reported as connected, in JEBOL and R3.
- *Read only:* it puts no limit on a reply made of several packets, and a
  field's declared length can run on into the packets after its own.

*Read only, in the other protocols:* `prot-smtp.reb` puts addresses into its
commands with no check for a line break, and can fetch `http://ifconfig.me/ip`
for the name it greets with, which tells a stranger's site and trusts its
answer. `prot-pop3.reb` runs `load` on the server's replies, and what `load`
does with a hostile one is to be checked. `do-thru` runs a cached script with no
checksum.

**The bundled REBOL files that do input or output**, each to be reviewed:
`prot-http`, `prot-tls`, `prot-smtp`, `prot-mail`, `prot-pop3`, `prot-mysql`,
`prot-whois`, `prot-rdap`, `prot-daytime`; and the modules `httpd`,
`websocket`, `webdriver`, `github`, `spotify`, `thru-cache`, `upgrade`,
`scheduler`, `prebol` and `identify`. Of the protocols, a search found tests
that talk to a server for http, TLS and SMTP alone.

Defects that turned up beside them, not holes in themselves:

- Of two `Set-Cookie` headers in one reply JEBOL keeps one, and R3 keeps both.
- JEBOL's MySQL client sometimes hangs after it connects, before the first
  query is sent: two of six runs, one at a time. R3 never did.
- The zip codec reports a CRC failure for a sound file whose CRC is above
  2^31, comparing a signed number with an unsigned one. R3 does the same.
- `read` of a gzip reply too big to unpack returns the packed bytes and raises
  nothing. Not tried in R3.
- An http reply with no status line raises `cannot compare`, not a protocol
  error. R3 does the same.
- XML nested 200,000 deep, and a DOCTYPE with entities, answer differently in
  JEBOL and `./r3-head`. Not looked into.

**Tried and held:** `..` out of `httpd`'s root, plain, escaped once and
escaped twice; a negative `Content-Length`; an oversized chunk; blocks, JSON
and XML nested 200,000 deep; a 1 GB gzip bomb; and XML's external and
expanding entities. Each still needs its test. Those `httpd` paths were tried
on Linux alone, so a backslash on Windows is still to try. `decode 'zip` and
`decode 'tar` return `../../x` and absolute names as they stand, so the trust
page has to say that the caller checks them.

**Tried and proved nothing, so still open:** a PNG of 60,000 by 60,000 pixels
and a BMP of 2^30 by 2^30 were refused for having no codec before their sizes
were read, because the files were not sound enough to be recognised. A DER
length past the end gave a warning and a partial result where it may need to
be an error.

**Done when** the trust page is written, each path above has a list of what
was checked and by which test, the byte fuzzer runs from `scripts/` and finds
nothing new in a full round, and no known hole is open.

### 24. Stepping and breakpoints

R3 does not have them. Three things to
decide first: what drives it (the Debug Adapter Protocol, text here since
the jar takes no dependencies); what a paused script does to the deadline and
grants it runs under; and whether a script may debug itself. The question
moved here from `spec/eval.allium`: evaluation state lives on the heap, so a
running evaluation could be paused, resumed, or moved to another thread --
say which of those JEBOL promises, and at what step a script can be stopped.

### 29. Hot reload, and a script's own files from its url

The dev server serves and watches a script's files, the checksum is the change
detector, and a changed file is re-parsed into the live session. The same
reload serves the session, the browser page and the desktop app, since all
three run one interpreter; nothing survives a reload at first.

**A script's own files come from where it came from, and it cannot leave its
root.** The owner, 2026-12-22: the dev server hands a script and its files over
by url, so loading remote code is settled here rather than on its own.

A script given by url runs today in the directory the command was given in, so
`do %my-alt-vid.rb` inside `https://raw.github.com/myresources/main.rb` reads
a local `./my-alt-vid.rb` or nothing, and never the file beside the script.
That is the current contract and not an accident: `AScriptMayComeFromAUrl` in
`spec/repl.allium` says relative paths count from the command's directory, and
`do*`'s change-dir guard (`sys-base.reb:117`) fires only for a file.

What it should do instead: a relative path inside the script resolves against
the script's own url. `%my-alt-vid.rb` is
`https://raw.github.com/myresources/my-alt-vid.rb`, and every way a script
reaches another file takes it - `do`, `load`, `read`, `import` and a `needs:`
header naming a file.

**The root is fixed and may not be left.** The directory the first script was
fetched from is the root, and every fetch resolves under it: a relative path
may descend into the root, and one that climbs above it (`%../x.rb`) is
refused with a catchable error naming the url, the way a link leaving a host's
`--root` is refused (`ALinkLeavingTheRootIsRefused`, `spec/embed.allium`). A
script fetched under the root resolves its own relative paths against its own
url, still under the same root, so nothing a run fetches widens what it can
reach. An explicit url - `read https://other/x.r3` - is the script choosing,
as DO of a url is, and is left alone.

The spec changes first: `AScriptMayComeFromAUrl` gains the new answer, with
the root rule beside it.
`AScriptGivenByUrlAtTheCommandLineEndToEndTest` grows two cases through the
local TLS server it already builds: a relative include fetched from the
served tree, and a `%../` refused with nothing requested. `CHANGES.md`'s note
on `sys-start.reb` says a url has no directory to run in, and stops being true
the day this lands.

### 27. Postgres sign-ins from a secret store

A script can already read a login from HashiCorp Vault with `https`,
`decode 'json` and an `Authorization: Bearer` header, and open Postgres with
it; that was tried against a stand-in Vault and a real Postgres 18.7. Two things
make that awkward, and they are small:

1. *The login apart from the address.* `postgres/open` and the scheme take
   the user and password only inside the url, so a script has to
   percent-escape every byte of a password and the password sits in a url.
   A refinement such as `postgres/open/with address [user password]`, and the
   same for the scheme's spec, takes them as strings and overrides the url's.
   It works with any secret store, and `secure` still sees no password.
2. *A `vault` module in REBOL*, carried like `github.reb`: sign in by token
   or AppRole, read a KV v2 secret and a database engine's short-lived login,
   and renew or replace the lease before it ends. Its tests run against a
   stand-in Vault the test starts itself, never a live one.

**Done when** both are in the guide and the Postgres README, each with tests,
and a script holds a Postgres connection open past its first login's lease.

---

## Below the line

### 15. Find where JEBOL's answers differ from R3's by mutating real code

The sweeps so far are a grid per feature, answered by `./r3-head`:
`make-to-sweep.py` (every MAKE and TO), `near-and-where-sweep.py` (every
native refusing every argument), and `sweep.py` (each suite assertion as a
probe). They are boundary analysis feature by feature, and they work. But
they cannot find a difference that only appears when two features combine.
The proof: `print + 1` raised `cannot-use` in R3 and
`missing-arg` in JEBOL until it was fixed, and no grid over `print` or over
`+` would ever write it. A one-token mutation of `print 1 + 1` does.

So this is differential testing: real Rebol code, mutated a token at a time,
run through both interpreters, with every disagreement made into a test.
The case that matters most is the one where R3 answers a value and JEBOL
raises, or the reverse. That is a difference in logic, not in reporting.

**The seeds are real code, not invented code:**

- the `--assert` expressions of Rebol's own suite (10,144 of them;
  `sweep.py` already turns each into a probe), read from
  `rebol3-source/src/tests/units/`;
- the `code` entries of `corpus/*.corpus`;
- the top-level expressions of the library JEBOL borrows,
  `rebol3-source/src/mezz/`, run only where they define nothing and have no
  side effects (the filter comes first, see below).

**The mutations work on values, not text.** Rebol code is a block, so a
seed is loaded, one value is changed, and the block is molded back. One
mutation per mutant, so that a difference has one cause. The operators:

- delete a value; duplicate a value (`1 + 1` becomes `1 + + 1`); swap two
  neighbours;
- replace a value with one of a fixed set chosen to sit on boundaries:
  `none`, `true`, `false`, `0`, `-1`, `1`, `""`, `[]`, `#{}`, `0.0`,
  `1x1`, `'a`, `#"a"`, `%f`, and the word of an operator;
- wrap a value in a paren, or in a block; unwrap a paren or block of one
  value;
- turn a word into its set-word, get-word or lit-word, and back;
- insert an operator word before or after a value.

**Each case's outcome is put on a ladder,** and a difference is ranked by
the highest rung where the two disagree:

1. **value against error.** One answers, the other raises. Always a defect
   unless the allowlist names it.
2. **different values.** Compared by `mold/all`, after the normalisation
   below.
3. **different error id.**
4. **same id, different arg1, arg2 or arg3.** The datatype is compared as
   well as the spelling, so `add:` is not `add`.
5. **same id and arguments, different `near`.**

**The allowlist is what keeps the output readable.** It is a checked-in
file under `src/testFixtures/resources/org/jebol/`. Each line pairs a
pattern (an error id, a native's name, or the shape of the source) with
the entry in `docs/standing.md` ("Where JEBOL differs from a real 3.22.5
on purpose") or the decision number it is the consequence of. The four
fixes JEBOL makes to Rebol on purpose (decision 71) are the first entries. A
difference the allowlist names is counted, not reported. A line the
allowlist has that no case matches anymore is reported too, so the list
cannot go stale silently.

**Shrink every difference before reporting it.** Delete values from the
mutant, from the outside in and from both ends, as long as the two
interpreters still disagree on the same rung. Stop when one more deletion
would make them agree. What is reported is that smallest source, its seed
and the mutation applied to it, and both answers. CLAUDE.md asks for this
of a codec ("shrink the input until the smallest failing case is one
line"), and it is what makes a difference fixable rather than just
counted.

**A probe is never thrown away.** Every shrunken difference becomes a row in
a checked-in transcript, the same shape as `make-and-to-as-r3-answers.tsv`:
source, R3's answer, rung. Once it is fixed, the row moves into a
`*FromTheSourceTest`, standing on its own as CLAUDE.md requires, and the
transcript row stays as the regression. The generator script is checked in
under `scripts/` beside the other sweeps and follows their conventions:
find the repository and the JDK from where the script stands, run
`./r3-head` (never a release binary), and write the TSV that the test
reads.

**What has to be settled before the first run:**

- **Answers that change from run to run.** `now`, `random`, `checksum` of
  anything holding a time, `stats`, molded handles, ports and events, and
  anything that prints an address are either normalised (a date becomes
  `<date>`) or excluded by name. A list of excluded natives is checked in,
  and each entry gives its reason.
- **Side effects.** Each batch runs in a fresh, empty working directory
  under `build/`, with a timeout per case. Mutants that would reach `quit`,
  `halt`, `q`, `wait`, `call`, `browse`, `write`, `delete`, `rename`,
  `make-dir`, `secure`, or a network scheme are dropped before they run, by
  checking the mutant's words against that list. Network scheme means
  `read` or `open` of a url other than a `file:` one. Never test against an
  external site (see the memory on this).
- **R3 crashing.** A few cases segfault a real Rebol (`make event! [[x]
  [x]]` is one; `make-to-sweep.py` says so). The existing sweeps run one
  process per case, which is too slow for tens of thousands of mutants.
  Run cases in batches, each case under `try`, with one line of output per
  case. When a process dies, rerun what is left of the batch from the case
  after the last line written, and record the crash itself as a finding
  for `docs/rebol-findings.md`.
- **JEBOL's boot.** At about 54ms an interpreter, give each batch one
  interpreter, as `SweepRunner` does. A case runs inside its own
  `do`-of-a-copy, so a mutant that redefines a word cannot leak into the
  next. Redefining a word from the library (`print: ...`, `+: ...`) is a
  mutation in its own right, but it is excluded at first, because it
  poisons the rest of the batch on both sides.

**Then measure what the cases reach in the C.** Build a second
`./r3-head` with gcov (`--coverage` on the compile; add it as an option of
`scripts/build-r3.sh` rather than a copy of the script), run the seeds and
the mutants through it, and list the branches of
`rebol3-source/src/core/` that nothing reached. Those branches are the
boundaries that per-feature boundary analysis wants, read from the C
instead of guessed. CLAUDE.md says the same for compressors: the
boundaries that matter are where the implementation changes what it does.
Keep any mutant that reaches a branch nothing before it reached as a seed
for the next round. That is coverage-guided fuzzing, the simplest version
of it, and the uncovered list becomes the stopping rule: a round that adds
no new branch and no new difference ends the search for that seed set.

**The order:**

All five rungs are built and run over the suite's seeds:
`scripts/mutation-sweep.py`, with every difference left on them named in
`mutation-allowlist.txt`. What was found is in `scripts/edge-cases.txt` and
its transcript, read by a test. What is left:

1. Shrinking.
2. The corpus and the library as seeds. Each new kind of difference is either
   fixed under the zero-bug rule or, if it is deliberate, given an allowlist
   line that names its reason.
3. gcov on `r3-head`, the list of unreached branches, and coverage-guided
   seeding.

**Done when** a full round over every seed set has no unexplained
difference on any rung, every difference found is either fixed with its
test or named in the allowlist with its reason, the transcript is checked
in and read by a test in `allTests`, and the list of unreached C branches
is in `docs/standing.md` beside the other measures.

### 6. Make `trace` agree with R3

**Before anything in JEBOL: a debugger on the reference.** The stack drift
of decision 66 was found from about forty black-box probes on
`./r3-head` and a reading of `Push_Func`. A watch on `DSP` across `Do_Next`'s
operator case would have shown it in one run. Have `scripts/build-r3.sh`
build a second `./r3-head-debug` with symbols and no optimisation, and check
in a gdb command file under `scripts/` that runs a one-line script and prints
`DSP`, `DSF` and the top cells at each `Do_Next`, `Push_Func` and `Do_Blk`
exit. A probe is never thrown away, so each question it answers is checked in
as a transcript beside the test that uses it.

**Then `trace`.** For `x: 1 + 2` R3 prints the operator
(`+ : op! [value1 value2]`), its call (`--> +`) and its result
(`<-- + == 3`); JEBOL prints none of the three. The two also differ in how
they space the line numbers and how they write a native. `trace/back`,
`trace/function` and `stack` with its refinements are unchecked.

**Trace startup with `--trace`.** R3 starts tracing before it runs the boot
code. Compare `./r3-head -q --trace --do 'print 1'` with JEBOL, which
currently prints just `1`. Include the boot calls in JEBOL's trace.

### 5. Each value answers its own paths

`Evaluator.writeThroughLastSegment` (cc 48) and `Evaluator.selectWith`
(cc 38) still chain through time, bitset, error, string, gob, handle, event,
struct, image, vector and block, and `BlockPath`, `GobPath`, `HandlePath`,
`ImagePath`, `EventPath`, `StructPath` and `VectorPath` are statics taking the
value as argument one. Each value should answer through `PathTarget`, as
objects, maps, dates, pairs and tuples already do. An event's path reads the
host's ports, which `PathTarget` does not pass, so how it gets them is settled
first.

**Tooling to fix on the way:** `PortingBacklogTest` reads R3's function list
from source files and JEBOL's from what is a function at run time, so
`init-schemes` -- which sets its own name to `'done` once run, in both
interpreters -- reads as missing.

### 4. A real MIDI device through `javax.sound.midi`

The `midi` scheme is registered and its actor is `MidiSchemeActor`, behind
the `MidiDevices` host port. The web and iOS have an adapter; the desktop
starts with `NoMidiDevices`, which lists nothing. What is left is an adapter
behind `MidiDevices` over
`javax.sound.midi`, wired by the command line as the clipboard is. Input
arrives on another thread and reaches the port's `awake` through the
interpreter's postbox, as a `read` event; the C sends one for each message
that arrives. Opening a port that is already open raises `already-open`
rather than connecting twice (decision 71), and the adapter must keep that.

### 10. WebP as an image format

A real 3.22.5 has no WebP codec, so this goal improves on the C rather than
agreeing with it, and it comes after the agreement work for that reason. Every
browser reads and writes WebP, phones take pictures in it, and a script that
loads a picture from the web meets it often.

What it needs:

1. **The codec.** `codec-image.reb` is borrowed and stays as it is, so the
   `webp` codec -- suffix `.webp`, identified by `RIFF`, four bytes of length
   and `WEBP` -- is registered by a file of JEBOL's own, loaded after the
   borrowed one, decoding and encoding through `lib/image/load/as` and
   `lib/image/save/as` with `'WEBP` like the six beside it.
2. **The page.** Nothing beyond the page's `BrowserImages` (decision 49): `createImageBitmap`
   reads it and `OffscreenCanvas.convertToBlob` writes it.
3. **The desktop.** Java's own image library has no WebP, and the shipped jar
   takes no dependency, so the desktop needs a port: VP8L, the lossless form,
   and VP8, the lossy one, decoding first. It is byte-exact work and the rules
   in `CLAUDE.md` for a codec apply in full -- libwebp compiled into a probe
   before the port, the boundaries read from its C, and libwebp's own test
   images as the corpus. Whether the desktop also encodes, and in which form,
   is to be settled before the spec: the browser's encoder is lossy, and a
   lossless encoder alone is a much smaller port.
4. **Android and iOS** already do their side through the system. Android reads
   and writes it and iOS reads it, through `image/load/as` and
   `image/save/as`; iOS has no encoder. Only the codec of step 1 is missing
   there.

A host that cannot do one side refuses it the way a page refuses dds: a
catchable error naming the format and the host. The spec first, as everywhere:
the codec and each host's answer go in `spec/web.allium` and its desktop
counterpart before any test.

### 17. The system's own settings, on every platform

The owner, 2026-11-17: what a user sets for the whole system is to be
thought about for every platform at once, not for Android alone. Each
applies to at least two of the three.

- *Text size.* Android's font scale, the desktop's scaling, and a
  browser's zoom and minimum font size.
- *Dark mode.* Android's night mode, the desktop's dark theme, and
  `prefers-color-scheme` in a browser.
- *Right-to-left languages.* Android's layout direction, the desktop
  locale's, and a page's `dir`.

The 2010 GUI ignores all three today. This goal decides once what a
script is told and what the GUI does with each:
- how a script reads them, for which Rebol's suite and the C are searched
  first;
- whether the GUI follows them by itself;
- how a change while running reaches a script, as a resize does.

It belongs with the owner's later thought of one layout across every
platform, as Flutter does layout. The layouts that scale to the screen
(decision 79) are the first piece of that.

**Done when** each setting is read on the desktop, on Android and in the
page, a script can ask for it, and the GUI's examples follow text size and
dark mode on all three.

### 21. The camera's live preview

`camera://` already works on every platform (decisions 78 and 85, the rules
in `spec/camera.allium`). `read camera://` starts the camera and returns the
first whole frame after it has settled, as an `image!`. An opened port keeps
only its newest frame: each frame replaces the last, and a `read` event is
queued only when none for the port is already waiting, so frames never pile
up. `copy` takes the newest frame as an `image!` of its own. Recording, and
anything beyond pictures (sound, focus, zoom, the torch), was left out.

Run by hand on Linux on 2026-12-11, a 640x480 stream at 30 a second showed
how little of the stream had been looked at:
the window drew one frame, because a camera event is not a GUI event and
nothing called `show-now`; every frame was turned into a picture one pixel at
a time, about 600 MB a second of garbage; and stopping the camera ended the
app, because the frame already queued reached a handler that read the closed
port. Those three are fixed in the example, the guide and `Java2DSurface`.
This goal is the rest of it: a live preview at the camera's rate, on every
platform, without stutter, measured rather than watched. Recording is goal 26.

1. *A measure first.* A test that drives a camera at a known rate -- the
   emulated cameras CI already reads -- and counts the frames that reach the
   screen, not the ones that reach the script. Frames drawn a second, and the
   gap between frames, on Linux, Windows, macOS, the web and Android. Each
   fix below is judged by it.
2. *Each frame's cost from camera to screen.* Today a frame is copied from
   the platform into the port, copied again by `copy`, converted again for
   the toolkit, and the whole window repainted with every shape
   antialiased. Find which copies can go, whether the preview can repaint
   only its own gob, and what each platform's renderer costs for a full
   frame (XRender's mask uploads were the hottest call on Linux).
3. *How a script should show a stream.* Whether the image face should take
   a camera port directly and redraw itself on each frame, so a script never
   writes the `awake` handler, `open?` check and `show-now` the example
   needed. The guide teaches whichever is settled.
4. *Streaming out.* Whether "streaming" also means sending the frames
   somewhere -- to a server, or between two apps -- is to be settled with
   the owner before the spec.

**Done when** the preview keeps the camera's rate on every platform by the
measure in 1, and the guide shows how a script shows a stream.

### 7. Dev tools

JEBOL's side is 1 and 2. The rest is one executable jar taking JEBOL's jar as
its one dependency, in a project of its own beside `devtools/`, which is the
Gradle plugin that packages apps (decision 78).

**The manual and an example**

1. **`--manual` prints the guide, `docs/index.html`, to standard output as text.** The file is
   copied into the jar's resources at build time. Today it prints the usage
   that `--help` prints.
2. **One worked dialect with a test**, stating that DELECT matches by type in
   any order where PARSE matches by position, and written so a rule that does
   not match raises rather than answering false and being dropped. This is the
   example an AI author copies.

**The server an editor or an AI tool talks to**

3. **The session.** JSON-RPC over stdio, one long-lived interpreter session, so
   an editor or an AI tool starts it once and keeps talking to it.
4. **`run`.** Evaluate a script under a scope the call declares - granted
   services, file root, limits, nothing granted by default - and report every
   service the script asked for, so the caller learns everything it wanted
   rather than where it first failed.
5. **Every dialect's schema, generated from a booted interpreter.**
   `system/dialects` holds draw, effect and text, and each is written out with
   a checked-in file of descriptions beside it. Written for the AI to read: the
   types say what fits, the descriptions say what it does. The generator is a
   test in this project in `SurfaceReportTest`'s shape.
6. **`match`.** Where a block stopped against a dialect's grammar, built on the
   schema.
7. **`word`.** What a word takes and whether it is reliable here, meaning it
   answers as the C does; the declaration parity and the runtime parity's three
   deliberate differences are where reliable comes from.

### 26. Recording from a camera

Video from a camera into a file, R3 having nothing to follow:

1. *What a script writes.* How a recording starts and stops -- a field in
   `open`'s spec block, a `write` to the open port, or a scheme of its own --
   what it records into (a file, or a binary), and whether sound comes with
   it, which needs the microphone and its own permission on every platform.
   Settled with the owner, then the spec.
2. *The format.* One container and codec every platform can write: MP4 with
   H.264 is what phones and browsers read, though which formats the
   browser's `MediaRecorder` writes differs between browsers and is to be
   checked in each. Whether a script may
   choose, and what a platform that cannot write the choice answers.
3. *Each platform's encoder.* Android's `MediaRecorder` or CameraX's
   `VideoCapture`, macOS's `AVAssetWriter`, Windows' Media Foundation sink
   writer, the browser's `MediaRecorder`. Linux has no encoder of its own;
   GStreamer and FFmpeg are LGPL, so whether calling a system's copy through
   FFM is allowed is a licensing question to settle before anything else
   there, and the shipped jar takes no dependency.
4. *Tests.* A recording read back: its length, size, rate and a frame's
   pixels against what the emulated camera gave, on every platform.

**Done when** a script can record a clip on every platform that has an
encoder and gets a catchable error where none is, the guide shows it, and
the decision that replaces 78's exclusion is written.

### 12. PDF as an optional extension

**The borrowed `codec-pdf.reb` stays as it is.** It reads a file into its
objects and writes them back, which is all a real 3.22.5 does, and `load` and
`save` answer the same with or without this goal's jars. What the codec cannot
do is say what a document contains: its text, or what a page looks like.

**An extension jar as SQLite's is (decision 63, `docs/writing-an-extension.md` section 11)**, `jebol-pdf`, built here
over Apache PDFBox, which no script sees by name. JEBOL's own jar never names
PDFBox.

**Without the jar the commands are still there and answer none,** unlike
SQLite's (decision 63). `pdf` in `system/modules` is already the codec's module,
so these commands join that module and the codec stays reachable through it
either way.

R3 has no such extension, so no C decides these answers and this goal does:

| Command                       | What it does                                        |
|-------------------------------|-----------------------------------------------------|
| `version`                     | the implementation's version                        |
| `open` `/password`            | a handle on a document, from a file or a binary     |
| `close`                       | releases the handle                                 |
| `page-count`                  | how many pages                                      |
| `read-text` `/pages`          | the document's text, or that of a range of pages    |
| `render-page` `/dpi`          | one page as an `image!`                             |
| `merge`                       | several documents as one binary                     |
| `extract-pages`               | a range of pages as one binary                      |

Settle this table in `spec/` before building: it is a proposal until then.

**What the tests compare against.** Rebol's own six fixtures, under
`src/tests/units/files/`, each checked by length and digest before it is trusted.
Text is compared with what each file is known to say, read independently of
PDFBox. A rendered page is compared by size and by chosen pixels, not byte for
byte, because PDFBox's output depends on the JVM's rasteriser and fonts. The
boundaries include an empty document, a damaged and a truncated file, a wrong and
a missing password, a page number either side of the range, and a closed handle.

**Done when** every command in the settled table has a standalone test, the
codec's answers are shown not to change, and an end-to-end test runs the command
line with and without the jars on the classpath and gets each answer.

### 16. The effect dialect, ported from REBOL 2

No Rebol 3 paints an effect. 3.22 builds no DRAW at all, the 2010 builds
compiled DRAW's `effect` out, and the `FX_*` routines `host-effect.c` calls
are not in the tree. The behaviour lived in REBOL 2's View: `box effect
[gradient 0x1 ...]`, which `clock.r`, `diagram.r`, `effect-lab.r` and the
other R2 programs in `corpus/sources/` use. So this is a port from R2, and
it serves both doors in: DRAW's `effect pair pair block`, which runs a chain
over what is already painted in that rectangle, and a gob whose content is an
effect block. Until it lands, DRAW's `effect` refuses, as decision 72 says.

1. **Find the reference before writing anything.** R2 is a closed binary,
   and running a downloaded one is ruled out. Look for the AGG effect sources
   in the later Saphirion and Atronix forks of R3, and check their licence
   against JEBOL's before reading a line. Without them the authority is R2's
   View documentation, and the claim the tests can make is "as R2's docs
   describe", not "as the C computes". Say which, in a decision.
2. **The 31 commands** of `dial-effect.reb`, which `host-effect.c`
   dispatches with its defaults: per-pixel colour (invert, grayscale, luma,
   tint, contrast, colorize, colorify, hsv, key, alphamul), two images
   combined (add, mix, multiply, difference), geometry (flip, crop, extend,
   rotate, reflect, tile, tile-view), the 3x3 kernels (blur, sharpen,
   emboss, convolve), the gradients (gradient, gradcol, gradmul),
   resampling (fit, aspect, with nearest, bilinear, bicubic and gaussian),
   and shadow.
3. **Written once, in the domain.** An effect works on pixels already
   painted, which a paint instruction cannot carry. Each renderer gains two
   primitives, read back a rectangle and put pixels back, and the domain
   runs the chain on the pixel array, so the desktop and the browser still
   decide nothing.

**Done when** all 31 are rules with tests against the reference chosen in
step 1, DRAW's `effect` and an effect gob both paint, and the renderer
comparison covers an effect.

### 20. An architecture review in CI

The owner, 2026-11-24: further stages that review a change's design and can
reject a build that every test passed. The rules already exist, in CLAUDE.md
and `docs/decisions.md`; they move into a skill the stage runs over the
change, and a rejection is a failure like any other.
