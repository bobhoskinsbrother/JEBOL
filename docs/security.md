# Security: what JEBOL protects, and what it does not

This page says who is trusted, what JEBOL does about the rest, and what stays
your job. A hole is a case where JEBOL does not do what this page says.

## Who is trusted

- **The script you run.** At the command line a script may do what you may do.
- **The jar, and its folder.** JEBOL loads every `jebol-*.jar` beside its own, and
  a `rebol.reb` there. Keep them in a folder that other people cannot write to.
- **`~/.rebol`.** `user.reb` there runs at every start, and modules are kept there.
- **The host,** a program that embeds JEBOL. It decides what a script may reach.

Everything else is not trusted: a server's reply, a visitor to your server, a file
or picture from somebody else, a database's answer, and a script run by a host that
withheld a grant or by a SECURE rule that you locked.

## Confining a script

There are two tools, and they are not equal.

**A host's grants** are the strong one. A service that is not granted, such as
files, the network or programs, cannot be used by anything the script does.
`--root folder` keeps every file name inside that folder, links included.

**SECURE** works inside what was granted.

- **The default policy guards against mistakes, not against a hostile script.** It
  lets a script read your home folder, start programs and read the environment, and
  the script can change it.
- **A script from an https url** gets the default policy without a folder of its own.
  To write in the folder the command was given in it asks you, or is refused where
  there is no terminal. Files beside it at its url are read under the `net` rule,
  not the `file` rule.
- **To lock it,** set your rules and then `secure [secure throw]`. No later SECURE
  changes anything, and a script cannot reach the rules by any other way.
- **CALL allows everything.** A program that a script starts is not confined. Deny
  `call` whenever you deny anything else.
- **Allow, do not deny.** A server has many names and addresses, so a list of
  forbidden hosts can be got round. Write `net throw` and then the hosts you allow.
- **Not checked:** asking whether a file exists, its size and its date; work set
  with `scheduled-job` and `alarm`, which runs later under the default policy; and
  the clipboard, camera, location, notifications and windows, which only a host's
  grants cover.
- **A port already open stays open** when the rules are tightened, for the file and
  the access it was opened with.
- **In a browser** the page cannot see a redirect, so SECURE judges only the first
  address of a request.

## Data from somebody else

- **LOAD runs nothing,** nor do TRANSCODE, CONSTRUCT and DECODE. But LOAD can return
  a live function, written `#(function! ...)`, and it runs if your script then
  evaluates it. Do not `do`, `reduce` or `compose` what you were given.
- **DO, IMPORT and DO-THRU run what they fetch,** and check no checksum unless you
  give one. PREBOL runs `#do` in its input.
- **Names in an archive are not cleaned.** `decode 'zip` and `decode 'tar` return
  `../../x` and absolute names as they stand. Check them before you write a file.
- **A damaged zip entry is reported in the log only.** A damaged gzip is an error.
- **Set a limit before you unpack.** `decompress/size` stops at the size you give: an
  error for zlib, gzip and deflate, and data cut at that size for `br` and `lzma`.
  `codecs/png/size?` reads a picture's size without decoding it.
- **DER and certificates that are damaged** return what could be read of them.
- **An address from somebody else** can lead to `localhost`, to a private network or
  to a cloud's metadata service. The http client refuses none of these. Check the
  host yourself, or allow only the hosts you need with SECURE.

## The network

- **https:** the certificate's name, dates, chain and authority are checked, and a
  failure is an error that a script can catch. Revocation is not checked. SHA-1 is
  accepted from an authority that you add yourself.
- **Redirects:** from https to http is refused. A redirect to another server loses
  the headers your script set.
- **Cookies** obey Secure, Path and Domain. There is no list of public suffixes, so
  a server at `a.co.uk` could set one for `co.uk`.
- **Limits:** a reply stops at 256 MB and its headers at 64 KB, both settings.
- **`serve-http` listens on this machine only.** `listen: 0.0.0.0` opens it to the
  network. It speaks http, not https: put a web server in front of it.
- **Mail, Postgres and Vault** do not send a password or a token without encryption,
  except to this machine or when told to. `mysql://` is not encrypted and somebody listening can
  try to guess the password; `mysqls://` is.
- **On iOS** a reply that is cut short and gives no length cannot be told from a
  whole one.

## Settings for the limits

Each goes in the block that opens the port. `none` for a size means no limit.

| Setting | Of | Without it |
| --- | --- | --- |
| `listen` | `serve-http`, `tls` servers | 127.0.0.1 for `serve-http` |
| `max-header`, `max-content` | `serve-http` | 64 KB and 10 MB |
| `header-time`, `content-time` | `serve-http` | 15 seconds and 5 minutes |
| `origins` | `serve-http`: the other sites whose pages may open a websocket | none |
| `max-header`, `max-content` | http and the websocket client | 64 KB and 256 MB |
| `max-content` | POP3 and MySQL | 256 MB |
| `clear-text: true` | SMTP and POP3: send the password without encryption | refused |
| `auth=cleartext` | the address of a Postgres database: the same | refused |
| `multi-queries: true` | MySQL: several statements in one query | refused |
| `handshake-time` | a `tls` server | 30 seconds, and always that on iOS |

## Secrets

- **`random/secure`** uses the system's secure numbers. Plain `random` can be
  predicted and must not make a password, a token or a key.
- **An http error** does not contain the password of its address. The port itself
  still holds it, in `spec/pass`, so do not print a port.
- **What you package can be read by anyone,** a site or an app alike. Keep keys out.

## On a phone

- Other apps cannot read an app's files.
- Android copies them to the user's own backup, and so does iOS, so keep a secret
  encrypted or fetch it again.
- Another Android app can start yours, and can imitate a tap on one of its
  notifications. It cannot hand over a script, a file or an address.

## What was checked, and by which test

Each path was read for faults, tried with hostile input, and fixed with a test that
fails without the fix.

| Path | Tests |
| --- | --- |
| The http client | `TheHttpClientWithstandsAHostileServerTest`, `ARedirectNeverLeavesHttpsTest`, `AReplyOverHttpsIsWholeTest` |
| Certificates and TLS | `ACertificateAuthorityJudgesChains`, `ATlsServerLetsGoOfIdleClientsTest`, iOS's `run-tls-checks.sh` |
| `serve-http` | `HttpdWithstandsAHostileClientTest`, `NoRequestIsSmuggledPastNginxToHttpdEndToEndTest` |
| Websocket client | `TheWebsocketClientWithstandsAHostileServerTest` |
| Mail | `TheMailClientsWithstandAHostileServerTest`, `UpgradingAConnectionToTlsFromTheSourceTest` |
| Databases | `TheMysqlClientWithstandsAHostileServerTest`, `APasswordIsNotSentInTheClearTest` |
| Whois, rdap, daytime, Spotify, thru-cache | `TheWhoisSchemeFromTheSourceTest`, `ARegistryNamesOnlyItsOwnKindTest`, `TheDaytimeModuleFromTheSourceTest`, `TheSpotifySignInTest`, `TheThruCacheFunctionsFromTheSourceTest` |
| Decoders and the scanner | `scripts/fuzz-bytes.py`, `DeepNestingIsAnErrorTest`, `ACutZstdFrameEndsInAnErrorTest`, `APictureStatingAnImpossibleSizeTest`, `BytesAfterTheValueReadNeedNotBeTextFromTheSourceTest` |
| SECURE and the grants | `APolicyCannotBeLiftedByWhatItConfinesTest`, `SecurityPoliciesFromTheSourceTest`, `ImageIsHeldToThePolicyTest`, `WhatAScriptMayTouchEndToEndTest` |
| Arguments of programs | `AnArgumentOnWindowsStaysOneArgumentTest`, `AnArgumentReachesTheChildWholeTest`, `ALongClassPathKeepsEachArgumentWholeTest`, `ABatchFileGivenTooMuchRunsNoneOfItTest` |
| What the system is given: notifications, timers, the app's socket | `TheLinuxNotificationsTest`, `AScriptKeepsRunningAndIsRunLaterTest`, `AFiringReachesTheRunningAppThroughItsSocketTest` |
| Randomness and passwords in errors | `RandomSecureCannotBePredictedTest`, `APasswordInAnAddressStaysOutOfErrorsTest` |
| The C on iOS | `nativeRuntimeTests`, which runs JEBOL's own C under the address and undefined-behaviour sanitizers on Linux |
| Libraries that ship | `gradle/verification-metadata.xml`: a build stops if one is not the file Maven Central publishes |

**The code ported from C** was compared on 23 December 2026 with what its projects had
changed since the version ported:

| Project | Ported | Compared with | Found |
| --- | --- | --- | --- |
| Brotli | 1.2.0 | 1.2.1 | CVE-2026-111497, which JEBOL already refused |
| Zstandard | 1.5.7 | 1.6.0 | a frame could show bytes of data unpacked before it, and two kinds of false frame were accepted; fixed (`AZstdFrameIsHeldToWhatItStatesTest`) |
| zlib-ng | 2.3.2 | its `stable` branch | nothing in the code ported |
| libdeflate | 1.25 | its `master` branch, by the titles of its changes | nothing |
| LZ4 | 1.10.0 | its `dev` branch, by the titles of its changes | bounds that Java checks |
| bzip2 | 1.0.8 | no later release was compared | - |
| LZMA | the copy R3 has | public advisories only | none for this decoder |
| R3's image codecs | the copy R3 has | R3's own changes to those files | nothing |

**Not covered.**

- The desktop's calls into the operating system trust the lengths that the system gives.
- Test tools and Gradle plugins are fetched over https with no checksum of ours. They
  never reach what is shipped, and the list would change with every update.
- Nobody outside the project has reviewed any of this.
