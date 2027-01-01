# Rebol's library in JEBOL, and what JEBOL changed in it

The files in this folder are Rebol's own library, from Oldes/Rebol3, under the
Apache License 2.0. JEBOL loads them rather than rewriting them: an
implementation that can only be extended in its host language cannot borrow,
and this is twenty-five thousand lines worth borrowing from. `ORDER.txt` is
the order they load in. This file says what is left out, what is changed and
why the order is what it is.

## The order

The order and the grouping are not JEBOL's invention. They are the three lists
in Rebol's own `make/rebol3.nest`, and the C runs them in this order in
`Do_Global_Block`:

    mezz-base-files   rebind 1 -- new words to lib, bind deep to lib
    mezz-sys-files    rebind 2 -- new words to sys, bind deep to lib then sys
    mezz-lib-files    run afterwards from sys-start, into lib

In `ORDER.txt`, "-> sys" after a name is the second group. The default is lib.

A file whose own header says `Type: module` overrides both and gets a context of
its own, from which only its `Exports:` escape. That is in the file rather than
in `ORDER.txt`, because the file is what declares it.

Guessing a file's group from its name is wrong, which is why the marks are data.
`sys-codec.reb` is in Rebol's sys list and carries the comment "export to lib!",
and the mechanism behind that comment is its last line:
`export [register-codec decode encode encoding?]`. EXPORT is a function in
`sys-base.reb` that copies each named word into lib. So the file loads into sys
and four of its words reach lib because it says so.

JEBOL used to interleave the three groups and put the sys files last, which is
why `base-funcs.reb` went missing for so long without anyone noticing. It is
second in Rebol's list, ahead of everything that uses FUNC, FUNCTION, APPLY,
DEFAULT, MODULE and CAUSE-ERROR, and JEBOL carried its own versions of those in
the prelude instead.

### Where JEBOL's order differs from Rebol's

- **The files Rebol imports on demand are booted.** Rebol comments them out of
  its lib list because it reaches them through IMPORT. JEBOL has no IMPORT for
  them yet, so a codec that is not booted cannot be reached at all. Each
  registers itself through REGISTER-CODEC, which `sys-codec.reb` exports.
- **An optional part's file is not in `ORDER.txt`.** The part names its file and
  the file it loads after, one of these or another part's, through `OptionalLibraryFile`, and
  `LibraryOrder` puts it there. Two that follow the same file load by name. The
  file is kept at the same path in the part's own jar, `dev/jebol/mezz/`.
- **`mezz-tail.reb` is the last of what Rebol boots, and comes before the
  on-demand imports.** It sets the three aliases the rest of the library reads
  (`codecs: :system/codecs` among them) and then calls PROTECT-SYSTEM. Sealing
  the system object first does not hurt the codecs that follow, because
  PROTECT-SYSTEM ends by unprotecting the one part they write to,
  `unprotect/values [system/options system/catalog/file-types]`, and
  REGISTER-CODEC appends to `system/catalog/file-types`. The codecs come after
  it because that is where Rebol's own imports happen: `codecs` and `keys-of`
  are its aliases, and a file loaded before it cannot see them, which is what
  stopped `codec-image-ext.reb`.
- **`codec-der.reb` before `codec-crt.reb`,** which opens with
  `der-codec: system/codecs/DER`. Rebol never has to decide, since it imports
  each on demand.
- **`codec-image.reb` before `codec-image-ext.reb`,** for the same reason. Both
  are in the `image-codecs` optional part, which states the order. The extension opens each of its blocks with `if find codecs 'png`, and
  `codec-image.reb` is what registers png, jpeg, gif, bmp, dds and tiff. The
  other way about, every guard was false and every `put` was skipped without a
  word, which left the image codecs with no `size?`.
- **`sys-ports-midi.reb` is the last sys file,** because Rebol's include-midi
  option appends it to mezz-sys-files. The `midi` optional part carries it. It ends with `append/only system/schemes
  [...]`, which only works while `system/schemes` is still a block: init-schemes,
  run just before `mezz-tail.reb`, makes `system/schemes` an object. Loaded any
  later, appending a block of set-words to the object writes each set-word in as
  though it were a scheme.

## What is left out

- **`base-collected.reb`,** generated from the C sources by Rebol's own build.
  JEBOL has no such generator, so there is nothing to collect.
- **`mezz-osx-dialogs.reb`,** macOS only in Rebol. It unsets REQUEST-DIR,
  REQUEST-FILE and REQUEST-COLOR and defines its own, each of which shells out
  to `osascript`. JEBOL serves those three through its WINDOWS service, which
  works on every platform and asks the host's grant first.
- **`sys-ports-audio.reb`:** JEBOL serves no audio port.

## What is changed from Rebol's copy

- **`prot-tls.reb`** is JEBOL's own, not Rebol's: R3's tls scheme as a script
  sees it, with the handshake done by the host's TLS through five natives. Do
  not take Rebol's copy over it.
- **`codec-zip.reb`** compares an entry's checksum with the low 32 bits of the one
  it works out. CHECKSUM gives a signed number, so Rebol's copy logs "CRC check
  failed!" for about half of all sound entries.
- **`prot-http.reb`** takes the password out of `spec/ref` when a port opens, so that
  no error or log has it. APasswordInAnAddressStaysOutOfErrorsTest.
- **`prot-http.reb`** writes the Host line from ASCII-HOST of the host, so a
  host written in Unicode is asked for by the name it is registered as. It is also
  hardened against a hostile server: keep the edits when taking a newer copy.
  TheHttpClientWithstandsAHostileServerTest and ARedirectNeverLeavesHttpsTest pin
  them.
  - **Limits:** `max-header` and `max-content` in the spec; at most ten interim
    replies; a Content-Length or a chunk's size that is no number is refused, and
    so is a reply with no status line. Only gzip, deflate and br are unpacked,
    since those are what is asked for.
  - **Chunks** are read whatever two bytes the data is cut between, where a size
    line in two pieces was an error.
  - **Redirects:** DO-REDIRECT keeps its count, the timeout and the limits when it
    opens another connection, closes that one after a READ, sends another server
    only HEADERS-ANY-SERVER-MAY-HAVE, and refuses https to http.
  - **Requests:** MAKE-HTTP-REQUEST checks the method and each header, and adds
    the cookies to a copy, so they do not follow a redirect.
  - **The path** is sent as the url writes it, by REQUEST-PATH and URL-PATH in
    `sys-ports.reb`, which the websocket client uses too. Rebol's copy sends it
    decoded and escaped again, so `%20` became `+` and `%3F` a `?`. A redirect's
    path is kept the same way. APathIsSentAsItsUrlWritesItTest.
  - **Cookies:** SET-COOKIES and GET-COOKIES gain /SECURE, and obey `Secure`,
    `Path` and `Domain`.
  - **What is left on a connection** after a reply is dropped, so that it cannot
    answer the next request.
  - **A reply of no declared length** is an error over https when the TLS port's
    `cut-short` says the connection went before the server ended the session.
- **`prot-smtp.reb`, `prot-pop3.reb` and `prot-mail.reb`** are hardened against a
  hostile server and a hostile address. TheMailClientsWithstandAHostileServerTest
  and UpgradingAConnectionToTlsFromTheSourceTest pin the edits.
  - **Addresses, commands and `ehlo`** with a control character are refused, and
    so is an address for SMTP with an angle bracket. SEND-EMAIL writes an
    attachment's name in base64, so that it cannot add a header.
  - **A password** goes only over TLS, to this machine, or with `clear-text: true`
    in the spec. CRAM-MD5, which does not send it, needs none of these. POP3 uses
    STLS whenever the server offers it. `smtps` and `pop3s` begin with TLS on any
    port.
  - **Replies** are gathered until whole and up to 65,536 bytes; a POP3 message up
    to `max-content`, 268,435,456 bytes. LENGTH? of a POP3 port reads the server's
    two numbers without LOAD.
  - **SMTP greets** with `ehlo`, or `system/options/domain-name`, or
    `[127.0.0.1]`, and does not ask ifconfig.me for an address. It sends without
    signing in when no user is given, ends every line with CR LF, doubles a line's
    first dot, and returns once the server has taken the message.
  - **A Message-ID** is written in base 16, since base 36 is in the full build
    alone.
- **`prot-rdap.reb`** follows only https addresses that a registry's answer names,
  and at most ten for one question. ARegistryNamesOnlyItsOwnKindTest.
- **`prot-whois.reb`,** in the `whois` optional part, follows at most five servers
  that an answer names, and refuses a question with a control character.
- **`prot-mysql.reb`,** in the `mysql` optional part, is hardened against a hostile
  server and hostile values. TheMysqlClientWithstandsAHostileServerTest and
  TheMysqlClientWithARealServerEndToEndTest pin the edits.
  - **`mysqls://`** is new: it encrypts the connection before signing in, through a
    port of its own scheme, `mysql-wire`, that stands between the driver and TLS.
  - **New settings** in the spec: `max-content`, 268,435,456 bytes, for the answer
    to one command; `multi-queries`, without which several statements in one query
    are refused by the server.
  - **Signing in** takes only the server's OK. Another sign-in, a server from before
    4.1 and the old password are refused. The text is always UTF-8, and the
    database is the address's TARGET, which was left out.
  - **A query** that starts with a bracket is sent and not run. TO-SQL quotes every
    value that is not a number, a logic or a plain name, and doubles a quote for a
    server whose NO_BACKSLASH_ESCAPES is on. TO-SQL-BINARY declares its word.
  - **An answer** is read a packet at a time from its own bytes, so no field runs
    into the next packet. Wrong lengths and column counts are refused, and so is a
    request for a local file, which the client no longer says it accepts.
  - **OPEN** of a port that is already connecting returns it, where it made a second
    connection; CLOSE lets the port be opened again; a failed query no longer leaves
    its request at the head of the queue; FIELD-LIST lists the first column too.
- **`prot-daytime.reb`,** in the `daytime` optional part: CLOSE closes the
  connection, where it returned without doing so; READ of an open port uses the
  connection it has, where it made a second; and OPEN returns the port itself.
- **`mezz-secure.reb`** reads and changes the policies through two natives of
  JEBOL's, POLICIES-IN-FORCE and CHANGE-POLICIES, in place of
  `system/state/policies`, and has no CONFIRM-POLICY: the interpreter checks
  that the change is allowed and asks the person itself, so a script that takes
  SECURE apart gains nothing. The block that was to refuse a change under
  `secure [secure throw]`, and never did, went with them. REAL-PLACE names a
  file or folder that is not there by its nearest folder that is; Rebol's own
  has no name for it then and sets the policy for every file.
- **`mezz-control.reb`:** LAUNCH's quoting of an argument on Windows doubles the
  backslashes before a quote and at the end.
- **`mezz-banner.reb`** identifies the JEBOL port and links to JEBOL's
  source. Keep these edits and the upstream copyright and licence notices
  when taking a newer copy.
- **`sys-start.reb`** runs a script given as an https url through the same path
  as a file: header, `system/script`, NEEDS, module or script, QUIT. It runs in
  the directory the command was given in, and `FilesBesideUrlScript` lays the
  files at its url under that one, so changing directory and checking for a
  local file are the file's alone. Keep the edit, or `jebol https://...` stops
  being a script. Its first SECURE call also gives a script this machine serves
  over http the folder the command was given in, as it gives a local one. A
  script over https gets no folder.
- **`codec-der.reb`, `codec-utc-time.reb` and `codec-crt.reb`** decode
  GENERALIZED_TIME as well as UTC_TIME, which X.509 permits for a certificate's
  validity. A real 3.22.5 stops at the first GeneralizedTime and loses
  everything after it, which stopped a certificate from a company's TLS
  inspector being read at all. Keep all three edits.
- **`sys-load.reb`:** DOWNLOAD-EXTENSION checks a module's bytes against the
  SHA-256 in `system/options/module-digests` before it decompresses, writes or
  loads them, refuses an address outside the build that has none, and lets a
  mismatch or a refused network escape its TRY rather than become "module not
  found". The table is declared in JEBOL's `sysobj.reb`. Keep the edit, or
  every fetched module goes unchecked. IMPORT of a word looks in
  `system/options/modules` only when it is set: JEBOL leaves it none where the
  data folder is absent, and the path to it would otherwise fail as
  invalid-path rather than "module not found". A module whose address is
  `bundled:` is read from the build every time, neither looked for in that
  folder nor saved to it (`in-this-build?`): a saved copy would outlive a fix to
  the module, and a file put there under its name would run in its place. IMPORT
  of one of JEBOL's own extensions (`jebol-extensions`) whose jar is absent adds
  the jar's name to "module not found".
- **`view-funcs.reb`,** which the `view` optional part carries with the two GUI
  files it loads, adds LOAD-GUI, which loads `bundled://r3-gui.reb` once,
  then `bundled://jebol-material.reb`, answers the GUI's VIEW, and VIEW hands a
  layout block to it. Rebol 3.22 carries no VID, and this is where VIEW would
  otherwise call a LAYOUT nothing defines. Keep the edit. It also adds
  SIZE-CLASS?, Android's three size classes for a window's width.

And six outside this folder, because nowhere else records a borrowed file that
differs from Rebol's:

- **`modules/unicode-utils.reb`:** the checkout's copy closes its
  `make vector!` specification one bracket short, so no interpreter reads it;
  the bundled copy adds the missing bracket. Upstream's master had the same
  fault on 2026-10-20. SuiteSelectionTest names the
  bundled modules allowed to differ. Check upstream before taking a newer copy.
- **`modules/websocket.reb`,** version 0.3.0, hardened against a hostile server.
  TheWebsocketClientWithstandsAHostileServerTest pins the edits.
  - **New settings** in the scheme's spec: `max-header`, 65,536 bytes, for the
    answer to the handshake, and `max-content`, 268,435,456 bytes, for a message
    and for what is waiting to be read. Passing one closes the connection and
    gives the port an `error` event, with the error in its context.
  - **WS-DECODE** reads a frame with nothing in it, which raised an error, waits
    for a masked frame that has only partly come, and refuses a length whose
    first bit is set.
  - **The request** escapes the path and query, sends the query, which was left
    out, and refuses a host with a control character. The key is sixteen bytes
    and each mask four, all from RANDOM/SECURE, where the key was the time's
    checksum.
  - **A message in fragments** wakes its reader once it is whole, and one that
    came with the answer to the handshake is kept.
- **`modules/httpd.reb`,** version 0.9.4, hardened against a hostile client.
  HttpdWithstandsAHostileClientTest pins the edits.
  - **New settings:** `listen`, 127.0.0.1 unless given; `max-header`, 65,536
    bytes; `max-content`, 10,485,760 bytes, for a body and for a websocket frame;
    `header-time`, 15 seconds; `content-time`, 5 minutes; and `origins`, the
    other sites whose pages may open a websocket.
  - **A request is refused, and its connection closed,** with 400 when a header
    line is malformed or the length is not sure, 413 or 431 when it is too long,
    and 501 when it is chunked, which this server does not read.
  - **Its time is fixed when it begins,** and no longer starts again at each
    byte. The end of a header is looked for only in what is new.
  - **A second request that arrives before the first is answered** closes the
    connection after the first, where it used to be dropped without a word.
  - **A file is served only if its real path is inside the root,** and a folder's
    listing writes names as text.
  - **What a client sent is written in the log as %XX** where a byte is not a plain
    character, so that it cannot add a line or send the terminal a command.
  - **A websocket** is refused to another site's page, and closed on a frame that
    is unmasked or too long. A frame that has only partly arrived is waited for,
    and a reply of 126 bytes has the right length, which it did not.
  - **A client that leaves while the server writes to it** no longer ends the
    server. The write's WROTE event can arrive after the connection was closed,
    and the server then read from the closed port.
  - **A page that sets `ctx/done?`** ends SERVE-HTTP however late its request
    came: the server's CLOSE goes through the system port, so WAIT sees it, where
    calling the awake function left SERVE-HTTP waiting on a closed port.
- **`modules/spotify.reb`** makes the sign-in's `state` and PKCE verifier from 32
  bytes of RANDOM/SECURE each, sends a `state` with a client's secret as well as
  without one, shows the browser nothing that it sent, and logs no part of the
  token. It calls SERVE-HTTP through the imported module, whose word was not
  visible to it. TheSpotifySignInTest.
- **`modules/thru-cache.reb`** keeps its cache in the data folder, and in `TEMP`
  only when there is none: DO-THRU runs what is in the cache, and others may write
  to a shared `TEMP`. TheThruCacheFunctionsFromTheSourceTest.
- **`modules/r3-gui.reb`,** the 2010 R3 GUI, version 0.2.1, from the body of
  http://www.rebol.com/r3/gui.r. It is not a module and is not in
  `system/modules`; LOAD-GUI reads it. TheGuiTheBuildCarriesFromTheSourceTest,
  TouchAndLayoutOnEveryScreenFromTheSourceTest, TheLookIsSaidInVidTest and
  EachStyleIsDrawnInItsLookTest pin the edits.
  - **To run on 3.22:** a REBOL header replaces the block and its A70 version
    check; the face object's trailing set-word is given none; GET-FACET
    converts a set-word before SET, which refuses one;
    `system/view/event-port` is the word `gui-event-port`, to which
    `system/ports/event` hands on what is the GUI's, and a port's LOCALS
    is its EXTRA; the show queue is shown a gob at a time, because 3.22's SHOW
    of a block shows nothing; the key dispatcher and the text face take CONTROL
    events as they take KEY, since 3.22 reports named keys that way; the eight
    colours written with four numbers have the fourth inverted, 2010's
    transparency becoming 3.22's opacity, and SPAN-COLORS scales a transparency
    as 2010 did; RESET with no name resets the panel the button is in, which
    the guide's survey expects; PARSE-DOC, which draws the message of REQUEST
    and ALERT, calls PARSE without /ALL, which 3.22's has not got; SAVE-CLIP-TEXT
    gives ENLINE a copy of the text,
    where 2010's gave it a binary, which 3.22's ENLINE refuses.
  - **Touch and every screen:** LAYOUT-PANEL shrinks a panel's columns towards
    their minimum widths when it is narrower than their natural ones; the
    window keeps its top panel as tall as its layout and shows what fits; a
    finger's drag past an 8 dp slop that no face takes scrolls a text area or
    the window (SCROLL-BY-FINGER), and the press it began with is undone; a
    finger in text scrolls where a mouse selects; FOCUS on a face that edits
    text calls SHOW-SOFT-KEYBOARD/ATTACH with its gob; a wheel turn no face
    takes scrolls the window the same way (SCROLL-WINDOW-BY, from the
    SCROLL-LINE handler); a group whose layout named no column count wraps what
    does not fit onto further rows (WRAPS?, WRAP-GRID, RECOLLECT-SIZES,
    GUIE/WRAPPED, called from RESIZE-PANEL and the WINDOW style's ON-RESIZE);
    COLLECT-SIZES sums its column widths from the head. A window given a new
    size first puts every wrapped group back in one row (UNWRAP-PANELS), and a
    panel's natural size is that of the faces in it, not the size it was last
    laid out at (NATURAL-SIZE?, NATURAL-WIDTH?), so panels that stacked in a
    narrow window are beside each other again in a wide one. SCROLLER's
    ON-RESIZE no longer writes the size it was given into its SIZE facet, which
    made a list that had once been tall as tall by nature; FACE-AXIS? reads the
    size a face is laid out at instead.
  - **Texts:** the TEXT style gains an ON-SET, so SET-FACE changes what a text,
    a title or a label shows; 2010's kept the value and drew the old text.
  - **Gestures:** TOUCH-SELECTION, JEBOL's own, takes a finger's long press in
    a face that edits text before the GUI's handlers do, selects the word and
    adds handles and a menu to the window; a scroll event while a finger is
    down starts from the face the finger pressed and undoes the press; a text
    face with no scroll bar of its own passes a scroll event on to what holds
    it; HANDLERS gains ZOOM and ROTATE, JEBOL's own events, which go to the
    first face under their point with ON-ZOOM or ON-ROTATE, and a zoom no face
    takes zooms the window if a finger made it and is R3's page of the wheel if
    Ctrl did; the IMAGE style gains PICTURE-ORIGIN and PICTURE-ZOOM in FACED,
    an ON-ZOOM that zooms its picture about the fingers from one to five times,
    and an ON-ROTATE that turns it about the face's centre with PICTURE-ANGLE;
    INIT-VIEW-SYSTEM's AWAKE sends an event with no window, as Back and Forward
    are, down HANDLE-EVENTS' handlers but the GUI's own, and then shows what
    they changed.
  - **Looks:** GUIE keeps LOOKS, a map of each look's styles beside the 2010
    STYLES, and LOOKING, the look a layout said; a face records its LOOK when
    made, and every lookup of a face's style goes through STYLE-OF, which reads
    that look's style and falls back to the 2010 one; the dialect takes LOOK
    and a word, which holds for the faces after it and inside panels made after
    it; an unknown look is a GUI error; each window starts from
    `system/options/app-look`. REQUEST, and so ALERT, opens Material's own
    requester in the material look (MATERIAL-LOOK/OPEN-REQUESTER) and 2010's in
    the other, and gives its window its title in both; PARSE-DOC takes Material's
    fonts in the material look. ARequesterIsDrawnInItsLookTest.
  - **Quiet:** GUIE/HANDLER no longer prints "handler added" as it is made, which
    every app that opened a window printed.
  - **Touch targets:** a face whose style has ON-CLICK (TAKES-A-PRESS?) is at
    least 48x48 under `system/view/touch-target 'layout`: COLLECT-SIZES counts
    its ROOM-FOR-TOUCH, LAYOUT-PANEL places that room and GIVE-ROOM-FOR-TOUCH
    grows the gob to it, keeping the face's own size for ON-RESIZE and
    recording `facets/touch-inset`; DRAW-FACE starts its block with TRANSLATE
    by that inset, and the pointer handlers subtract it (MAP-FACE-EVENT). Under
    `'reach`, a press and its release on no face that takes one move onto the
    nearest that does whose box, grown to 48x48 about its centre, holds them
    (REACH-PRESS).
  - **Long lists:** TEXT-LIST-BOX draws the rows in view and as many on either
    side (CHOOSE-LIST-ROWS), and draws again when ON-SCROLL has gone past those,
    where 2010's drew every row; it moves back to its last row when it is given
    fewer; and FIND-LIST-CELL works out the row from the place, because an
    event's place is 16 bits and a press past 32767 found no row.
  - The 2010 styles otherwise look and behave as they did.
    **`modules/jebol-material.reb`,**
    JEBOL's own, which LOAD-GUI runs after `r3-gui.reb`, adds MATERIAL-LOOK.
    Its DRESS builds a look's styles in a copy of `guie/styles` and keeps them
    in `guie/looks`, and `guie/looks-of-styles/styles-in` calls it the first
    time a face of that look is made: `material` in light colours,
    `material-dark` in dark ones. SETTLE there turns `material-auto` into one
    of the two by COLOUR-SCHEME?, asked once for each window.
  - STYLIZE, once the GUI is loaded, makes a style in every look as well as in
    `guie/styles`, its parent being that look's, and keeps its definition in
    `guie/app-styles` for a look made later. MAKE-EACH in
    `guie/looks-of-styles` is STYLIZE as it was. The GUI's words are the
    script's own, so what JEBOL adds goes in a context, where it cannot take
    a name an app has.
  - **More controls:** `modules/jebol-controls.reb`, JEBOL's own, which
    LOAD-GUI runs before `jebol-material.reb`, adds the styles `tab-bar`,
    `drop-down`, `switch`, `outline-button`, `compact-list`, `code-list`,
    `status-text` and `password-field`, and COLOUR-SOURCE. GUIE/HANDLER offers each event to a
    drop-down's open menu first. RESET counts `switch` with the other faces
    that are on or off.
  - **Hidden text:** a text face whose `hidden` facet is true has dots in its
    gob, which GUIE/TYPED puts there; a place in the gob's text is turned into
    one in the text typed wherever the pointer or the caret gives one. Such a
    face is neither copied nor cut, and counts as one word. FOCUS calls
    SHOW-PASSWORD-KEYBOARD for it. APasswordFieldHidesItsTextTest pins it.
  - **Tab and Enter** go to the next face of the window that takes the keys, into
    a group or a panel and out of one, and Tab with Shift to the one before
    (GUIE/KEYS, NEXT-FOCUS/BACK). 2010's looked only among the faces of the same
    panel, and went forward with Shift too. TheKeysMoveAmongFieldsAndWithinThemTest
    pins it.
  - **The keyboard works every control.** Tab stops at each face that takes a
    press, in the order the layout is written or the one TAB-ORDER gives, a new
    word of the dialect, and goes round; a TAB-STOP facet of false leaves a face
    out. The face with the keys is outlined, Space and Enter press it, and the
    arrows choose in a radio, slider, tab bar, drop-down and list (GUIE/KEYS). A
    key goes to no face of another window. SET-FACE marks the row of a list that
    it chooses. TheKeyboardWorksWhatTheMouseDoesTest pins these.
  - **A false** that a style's actor gives is a false to DO-STYLE, and so to
    GET-FACE, to the action of a check, a toggle or a switch and to REQUEST/ASK
    when No is pressed, where 2010's gave none. GET-FACE/FIELD gives a field's `hidden`. A text or label is drawn in its
    `text-color`, which 2010's took and ignored. TITLE is 24 high, where 2010's 20
    cut off the letters that hang below the line.
    AFaceGivesWhatItHoldsAndWearsItsColourTest pins these.
  - **Control and X** cuts the selection to the clipboard, where 2010's deleted
    it, and does nothing with no selection, where 2010's deleted a character.
  - **Layout:** COLLECT-SIZES takes a face's natural size where its maximum is
    less, as a scroller's -1x-1 for no maximum is; a list was given more width
    than its panel had. The `valign` facet takes `line` too, the middle of the
    row's first 56, which Material's labels, texts and buttons have.

BorrowedFilesLoadWholeTest fails if any file stops partway, and its list of
known stops is empty. A file that stops defines nothing below the line it
stopped on and says so nowhere else.
