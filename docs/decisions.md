# Decisions

What was decided, when, and what it rules out. Newest last.

## 0. Why this exists

To write REBOL against the JVM's libraries, and to run it in an ordinary
web production environment while doing so: an ordinary jar on any JDK,
deployed down the pipeline that already exists, watched with the tools
the operations team already has, in the containers everything else
already runs in.

**Interoperability is the point.** REBOL against a Java postgres driver,
and the rest of the ecosystem behind it, instead of reimplementing each
of them again in a language whose own library is small and whose
maintained ports are few. A language on the JVM that cannot reach the
JVM's libraries is a language that has to build everything twice.

And REBOL is an unusually easy language to write dialects in, because a
dialect is a block interpreted by a function rather than a grammar and a
generator. That makes a light translation from an allium spec to a
dialect worth aiming at, which is a thing this project wants and no
other REBOL runtime is placed to give it.

This matters because it decides arguments that otherwise go in circles:

- **It settles the workload question.** A web production environment
  means many short, request-scoped scripts rather than a few long ones.
  Warmup dominates and per-instance cost is the number that matters, so
  an interpreter wins and a compiler would never amortise.
- **It is the real case against Truffle**, and a better one than the
  argument first made here about runtime distribution, which has since
  expired: Truffle languages have been ordinary Maven artifacts on a
  standard JDK since 23.1. The objection that survives is operational.
  A polyglot context is a heavyweight thing to hold per request, and what
  a profiler shows you is the framework's frames rather than yours.
- **Embedding and interop are still two things**, and both are wanted.
  Embedding is a Java application creating an interpreter, running a
  script and getting a value back, under a time and memory bound it sets.
  Interop is REBOL code calling Java. Keeping them apart is how the bounds
  stay meaningful; it is no longer a claim that one of them is optional.

**Corrected.** This entry used to say the opposite: that interoperability
was *not* the point, that building a whole REBOL implementation so REBOL
could call Java would be a poor trade, and that two-way interop was in
scope only because it is useful once you are here. It is the reason for
coming.

The rest of the entry survived the reversal unchanged, which is worth
noticing: the workload argument and the Truffle argument never depended
on the interop question, and decision 6 had already reached the opposite
conclusion by a different route -- "a language on the JVM that cannot
reach the JVM's libraries is a language that has to reimplement them".
Two entries in one file disagreeing for months, and neither one wrong on
its own terms.

## 1. Target R3-Alpha, not REBOL 2 or Red

Unicode strings natively, which suits the JVM, and it is the version with
the most surviving reference material.

Rules out matching REBOL 2 output where the two differ.

**Corrected.** This entry used to give decimal printing as an example of
such a difference, claiming R3 molds the shortest form that reads back
while REBOL 2 gives fifteen digits. That was reasoning, not evidence, and
it was wrong. Running a real R3 (Oldes 3.22.1, arm64 macOS) shows
`mold 10 / 3` giving `3.33333333333333` and `mold 0.1 + 0.2` giving `0.3`.
The Core guide was right and this repo was wrong for several days.

Worth naming the shape of the mistake, because it was a comfortable one:
the wrong answer was more interesting than the right one, arrived with a
JDK probe attached that made it look verified, and the verification was of
Java rather than of REBOL.

## 2. Gradle, Java 21, no runtime dependencies

`./gradlew check` runs the spec gate as well as the tests, so the
specifications are validated by the same command as the code.

## 3. An interpreter, with its own evaluation stack on the heap

Not a compiler to JVM bytecode, and not GraalVM Truffle.

**Why.** REBOL resolves arity at evaluation time from a word's current
binding, so `foo 1 2` cannot be turned into a call tree until you reach
it. Blocks are mutable and programs build their own code at runtime;
`corpus/sources/color-names.r` appends to a block in a loop and then
evaluates it. Anything compiled ahead of time is a guess that needs a
guard and somewhere to fall back to, and that somewhere is an interpreter.
So the interpreter is needed whichever path is taken. It is the semantic
reference, the cold path, and the fallback.

Truffle was ruled out on ecosystem grounds rather than technical ones. A
Truffle implementation only performs on GraalVM; on a stock JVM it
degrades to a plain interpreter. That hands whoever operates it a runtime
requirement instead of a jar, in exchange for a performance benefit not
yet shown to be needed.

**The stack is the part that cannot be retrofitted.** Evaluation state
lives in heap structures the interpreter owns, not in JVM stack frames.
That is what makes a running script interruptible, bounded in memory, and
suspendable, and those follow from JEBOL being meant to run server-side.
An evaluator that recurses on the JVM stack cannot be given any of them
later without being rewritten.

**What this does not settle.** Whether an interpreter instance may be used
from more than one thread, what may cross between instances, and whether
interruption is promised to scripts at all. Those are still open questions
in `spec/values.allium` and `spec/eval.allium`, and they are spec
decisions rather than consequences of this one.

**What stays available.** Compiling blocks into a tree of executable
objects with inline caches, if measurement asks for it. That keeps the
heap stack and stays plain Java. JVM bytecode generation stays a third
step, for code proven hot and stable, and is not planned.

## 4. One interpreter instance, one thread

An instance is single-threaded and owns every value reachable from it.
Concurrency comes from running many instances, not from sharing one.

This is what makes the value model tractable. Series values share mutable
storage by design, so aliasing is observable; confine that to one thread
and it needs no synchronisation at all. Sharing storage across threads
would mean synchronising nearly every operation, for a gain nobody has
asked for.

Rules out shared mutable state between concurrently running scripts. Two
scripts that need to talk do it through whatever the host provides, not by
holding values into the same series.

**Which is what governs every toolkit listener in the adapters.** Swing calls a
listener on its own event thread, so each one in `DesktopScreen` does exactly
one thing: it puts an event on a queue and returns. Nothing there runs a
handler, evaluates a block or touches a series, because anything more would be
a second thread inside the interpreter -- and two threads appending to one block
corrupt it without either of them failing.

The other direction waits: work handed to the toolkit goes through
`invokeAndWait`, because SHOW answers when the window is there rather than when
it has been asked for, and a caller that opened a window and then measured it
would otherwise measure nothing.

## 5. Infix operators and path evaluation are in milestone 1

Without them milestone 1 can read real REBOL and cannot run it. The
fourteen demo programs use operators 205 times across 10 files and paths
478 times across all 14. The Core guide's first example is `1 + 2`.

Makes milestone 1 larger. Makes it able to run the corpus, which was the
point of gathering one.

## 6. Two-way Java interop

REBOL code can call Java and hold Java objects. Java can hold and inspect
REBOL values.

This is the largest of the four decisions and the one with consequences
the specs do not yet carry. It puts a new datatype in the value model for
a Java value, which means every rule that dispatches on datatype has a
case it did not have, and MOLD has to print something for a thing that has
no REBOL spelling. The boundary is a surface to be specified, not an
implementation detail.

Chosen over embedding-only because the ecosystem argument that ruled out
Truffle cuts the same way here: a language on the JVM that cannot reach
the JVM's libraries is a language that has to reimplement them.

## 7. The lexical types stay lexical

`email!`, `url!`, `tag!`, `issue!` and `tuple!` are syntactic shapes, as in
R3-Alpha. A tuple will hold `999.999.999` and an email is not checked
against RFC 5322.

Accepts every source R3-Alpha accepts and keeps the reader simple.
Validation is a library concern.

Worth naming the tension: this is the one decision that runs against the
no-primitive-obsession rule in the global instructions. The types still
carry meaning and cannot be confused with each other, which is most of the
benefit; what they do not do is reject nonsense at construction.

## 8. money! is a BigDecimal with a currency designator

R3-Alpha's `money!` is a 128-bit type with 26 significant digits, an
exponent from -128 to +127, and no normalisation, so `$1.50` keeps its
trailing zero. A currency designator of up to three characters sits
alongside. Earlier notes in this repo said it was a lossy decimal; that
was REBOL 2 being described, and it was wrong.

BigDecimal maps onto that closely: 26 digits is a `MathContext` and
BigDecimal preserves scale, which is what non-normalised means.

Integer minor units, which the global instructions give as the reference
model for money, would have been wrong here twice over. Twenty-six
significant digits do not fit in a long, and a bare `$1.50` names no
currency whose minor unit could be looked up. That rule is about modelling
a domain; this is implementing a language whose money type is already
specified as a wide decimal.

Two consequences are recorded as open questions rather than assumed:
whether `$1.50` equals `$1.5` under `=` and under `==`, since BigDecimal
answers differently for `equals` and `compareTo`; and what precision and
rounding division uses, since `$10 / 3` does not terminate.

## 11. Five choices the implementation made, now ratified

These were decided while building milestone 1 and were working before they
were text down. Recorded here so they are decisions rather than
accidents, and so reversing one is a visible act.

**Incomplete console input is detected by asking the reader, not by
counting brackets.** The console offers the text to TRANSCODE and treats
`missing-close` and `unterminated-string` as "want more" and everything
else as a mistake. Counting delimiters gets a brace inside a braced string
wrong, and a braced string is exactly what spans lines.

**The console prints `==` before a value**, as R3-Alpha does. Presentation
rather than behaviour; the corpus asserts on the molded value either way.

**Arithmetic widens integer to decimal to money.** `add 1 1.5` is a
decimal, `add $1.00 1` is money. Integer division that does not divide
evenly gives a decimal, so `divide 10 3` is not 3.

**`=` ignores case and `==` does not**, for strings and for words. Java's
`equals` is the strict one, so `equals` is `==` and the looser comparison
is a named method. Whether that extends to `file!`, `url!` and `tag!` is
still open.

**Nesting is bounded twice**: the evaluator refuses more than 10000 nested
evaluations, and the reader refuses source nested deeper than 1000. The
reader's limit is the one that actually fires, which is a consequence of
the evaluator still recursing for nested blocks. See the note in README.

## 12. Two-way interop: what crosses and how

**`integer!` becomes a `long`. `block!` becomes a `List`.** The obvious
mappings, taken rather than agonised over. Everything without an obvious
counterpart stays a REBOL value the host must ask about.

**Every host throwable becomes an `error!`.** No exception crosses into
REBOL as an exception, which keeps the promise that a script can catch
anything a script can cause. A host exception caught by REBOL and rethrown
arrives back at the host as an error value rather than the original
throwable; that is a real loss and it is the price of the guarantee.

**Mutability of host objects is the caller's problem, and must be
documented as such.** An interpreter instance is single-threaded and owns
its REBOL values, but a Java object it holds may be shared and mutated by
anyone. JEBOL makes no promise about it. This is the one place the
isolation story has a hole, and it is deliberate: closing it would mean
copying or freezing everything crossing the boundary, which would make
interop useless for the things people want it for.

That last one is not a footnote, and it is no longer only a note. A script
calls into the host only through an extension the embedder adds to the
bounds, and the bounds carry none by default. A host that has not thought
about what a script may reach has not thereby decided it may reach
everything. (This was a `HostAccess` policy until extensions replaced
`defineFunction`; the policy gated only that, so it went
with it.) Mutability of an object
that does cross remains the caller's, and `InteropTest` has a test that
demonstrates it rather than a comment that warns about it.

## 10. Java 25, not 21

**Back for the desktop, 2026-11-21 (decision 78): `desktop/` and the shipped
jar are 25, for the Foreign Function and Memory API, and every suite runs on
25; the core, the web, the extensions and Android stay at 21.**

**Reversed entirely, 2026-11-17 (decision 76): every JVM the build uses is
21.**

**Reversed for what runs, 2026-11-14 (decision 73).** Every source set is
compiled at `release 21` and the jar runs on any Java from 21; the launcher
refuses 20 and older. The toolchain stays 25 (decision 55). The reason below
never came to anything: nothing uses `java.lang.foreign`. Android's ART and
TeaVM both stop at 21, so holding everything there keeps a newer call from
creeping into code a phone or a browser runs.

Asked for as "Java 22, for the memory reasons": the Foreign Function and
Memory API, which `struct!`, `routine!` and `library!` need and which is
final from 22 onward.

Set to 25 rather than 22 because 22 is not an LTS release and was
superseded in September 2024, so it has been out of support for nearly two
years. 25 is the current LTS and carries the same finalised API. One line
in `build.gradle.kts` if that judgement is wrong.

Only Java 21 is installed on this machine, so `settings.gradle.kts` adds
the foojay toolchain resolver and Gradle downloads what the build asks
for. Version 0.9.0 of that plugin is incompatible with Gradle 9.6 and
fails on a missing `IBM_SEMERU` field; 1.0.0 works. Resolved toolchain is
25.0.4+7-LTS.

## 9. Graphics are in scope, and the target is markup

**Reversed in part by decision 52.** Graphics stay in scope; markup is no
longer the target. A layout block is read by the 2010 R3 GUI into gobs, and a
browser is one more screen that paints them.

Reverses an earlier note in this repo that put View and VID permanently
out of scope. That note assumed the render target had to be a window,
which would indeed be useless server-side. It does not.

VID is a dialect: a block of data describing a layout, not a sequence of
draw calls. `banner 140x32 effect [gradient 0x1 0.0.150 0.0.50]` is a
declarative description, and rendering it to HTML, CSS and SVG is more
natural than rendering it to a window. A pair is a width and a height, a
tuple is an `rgb()`, and the `draw` dialect maps almost directly onto SVG
paths.

This is what makes the language useful in a web context, which was the
stated goal. It needs the evaluator and objects and nothing exotic beyond
them, because a dialect is just a block interpreted by a function.

Static rendering and interactive rendering are separated into two
milestones, because seven of the fourteen demo programs carry no event
handlers and seven do. The interactive half needs an event model that
survives a browser round trip, which REBOL's own model never had to.

## 10. The target is Rebol 3.22.1, the maintained fork

The corpus began as claims read from the REBOL/Core User Guide. A guide
describes an implementation and is not one, so every entry was a belief nobody
had checked. For a while two scripts checked them by running a real binary, and
the first sweep found nineteen wrong entries, including nine in PARSE and a pair
of quoting sigils specified exactly backwards.

**That binary and those scripts are gone, on purpose.** A build answers what
one build of one fork does on one machine; the C says what the language is. Both
scripts and the binary were deleted, and what replaced them reads Rebol's own
source instead:

- `scripts/c-surface.py` records the C surface -- the datatype table, the
  declared specs of all 224 C functions, and which actions each typeclass
  actually implements -- into `src/testFixtures/resources/r3/c-surface.txt`.
- `scripts/c-parity.py` compares that against JEBOL's registry.
- `ActionParityTest` multiplies the datatype table by the arms table and calls
  every pair, which is how a missing arm is found at all.

The corpus entries that were confirmed against the binary stay as evidence. They
are not authority, and a new entry is traced to a line of C.

**Which REBOL.** This said R3-Alpha for most of the project, and briefly
said so in writing here, before the dates settled it: `rebolsource/r3`
last had a commit in **July 2015**, while `Oldes/Rebol3` is worked on
weekly. A target nobody maintains is a target whose bugs are permanent and
whose binary will not build on a current machine, which we had already hit
once. So the target is Rebol 3.22.1, pinned to that version so a new
release cannot silently redefine what correct means.

The two agree almost everywhere. Across nineteen checked divergences from
the documentation, exactly one was a real difference between the fork and
R3-Alpha: PARSE used to take a string, character or NONE as delimiters and
return the pieces, with `/all` to hold whitespace out of that set. 3.22.1
removed both and `split` does that job now. Following the fork is also the
better design, because one name was doing two unrelated things.

R3-Alpha's source stays useful as a reference for **why**, since it is the
origin of nearly everything the fork still does. It is not the arbiter of
**what**.

**Read the source. There is nothing else to read.** Boundary analysis against
a black box means guessing where the boundaries are. `to-integer` on a
string fails in three distinguishable ways, and the third was found by
chance rather than by design. The branches are all in the C, and
`src/boot/errors.reb` lists all 158 error ids in one file where JEBOL
reaches 18. A good deal of REBOL is also text in REBOL, in `src/mezz/`,
which reads directly as a specification of what those functions do.

The fork also ships `src/tests/units/`: 77 files, 3,290 named tests and
11,899 assertions, text by the people who maintain the implementation.
That is a far better source of cases than boundaries we invent. Sixty-eight of
those files are now imported under `src/testFixtures/resources/rebol-suite/` and run on
every build as `RebolSuiteTest`: 10,144 assertions, every one run -- 10,132 by
every build and 12 by `./gradlew networkTests`.

The C is a reference, not a thing to translate. Its `REBVAL` is a tagged
union, its series are pointer arithmetic, its errors are `setjmp` and its
memory is a hand-rolled collector; none of that survives the move to the
JVM, and a transliteration would carry a C runtime's shape into the
environment this project exists to run well in.


**Port from the C, not from the failure report.** Two ways of working
were tried and they find different things. Working down the failure
report finds functions that are present and wrong. Working the porting
list finds functions that are absent, which usually produce no failure at
all. Only the second is the goal, and the first is how a port gets
checked.

The method that works, four steps in order: read the whole C function;
copy its structure into Java, branch for branch; write the tests by
reading the C again rather than by reading the port; then run Rebol's own
suite. Step three is the one that is easy to skip and the one that pays.
Tests text by reading the port only prove that the port agrees with
itself.

The C carries rules that no amount of probing will show. Four found in a
single day, each of which had been implemented plausibly and wrongly:

- A tuple keeps a length **and** twelve octets, and the octets past the
  length are zeros rather than absent. That one fact decides why `1.2.3`
  equals `1.2.3.0` but is not strictly equal to it, why `length?` never
  answers below three, and why writing NONE through a path is the only
  way to shorten one. Modelled as a plain list of three to twelve
  segments, none of that is reachable.
- Refinement arguments are read in the order the **path** wrote them, not
  the order the function declares them, so `sort/compare/skip s 1 3`
  gives 1 to the comparator. `Do_Args` resequences the specification walk
  to whichever refinement the path names next, under a comment saying so.
  Declared order agrees whenever the two happen to match, which is most
  calls, so the defect hides.
- A refinement text as `f/:flag` and turned down still takes its
  arguments out of the block and drops them. It has to: the values are
  already text down and something must consume them, or everything
  after the call shifts by one.
- A REBOL comparator handed to SORT need not behave like one. A plain
  predicate such as `[a < b]` answers false for a pair either way round,
  which is a contradiction as far as a sort is concerned. The C's merge
  takes from the left run whenever the comparison is at or below zero, so
  that contradiction leaves the order alone; TimSort reads it as a
  descending run and reverses it. The merge sort is therefore text out
  rather than handed to the JVM, and the difference shows up only as
  equal keys coming back shuffled.

**Do not write JEBOL's own answer down as R3's.** Three corpus entries
and one unit test asserted behaviour that R3 does not have, each citing
JEBOL's own specification as its origin -- exactly what `corpus/README.md`
warns against. An entry is worth nothing unless it says where the claim
came from, and "the implementation does this" is not a source.

## 13. Only Rebol's C functions may be text in Java

Rebol implements its library in two layers. About a third is C, in
`src/core/*.c`. The rest is REBOL, in `src/mezz/*.reb`, and it is twenty-five
thousand lines.

**A function Rebol writes in C is text in Java here. A function Rebol
writes in REBOL is imported from its own file and loaded as a resource. It is
never rewritten and never copied into `prelude.reb`, not even verbatim.**

The test is mechanical and there is no judgement in it: find which R3 file
defines the function. `src/core/*.c` means Java. `src/mezz/*.reb` means copy
that file into `src/main/resources/org/jebol/mezz/`, add it to `ORDER.txt`,
and fix whatever native it turns out to need.

### Why a verbatim copy is still wrong

A copy is a fork. The moment JEBOL holds its own `size?`, Rebol's own
`base-files.reb` can no longer be loaded over the top without colliding with
it, and the borrowing this whole design exists for stops being available for
that file. `prelude.reb`'s own header says as much about the functions already
copied into it: they are "something Rebol's own library silently replaces the
moment that file is borrowed".

The second reason is the one that costs time. A REBOL function that will not
load is naming a native that is wrong, and that failure is the best work-list
this project has -- better than any inventory, because it is driven by what
the language actually needs. Rewriting the function in the prelude throws the
signal away and leaves the native wrong.

### What this cost before it was text down

`mezz-shell.reb` opens with `ls: dir: :list-dir`. LIST-DIR lives in
`mezz-files.reb`, which was not imported. So the file raised `not-defined` on
its first statement and every one of its twelve definitions was lost --
`pwd`, `rm`, `mkdir`, `cd`, `more`, `su`, `set-user`, `wait-key`, `user's` and
`file-checksum` among them, all of which had their dependencies present and
would have worked.

Following the chain down: LIST-DIR is `closure/with`, CLOSURE with `/with`
lives in `mezz-func.reb`, which was not imported either -- the prelude had
`closure: :func`, a copy, and `/with` was therefore absent. And LIST-DIR's own
body asks QUERY for three fields at once, and QUERY is a C native
(`p-file.c`) that nobody had text.

One unwritten C native hid three unimported REBOL files, which hid nineteen
functions. `PortingBacklogTest` counted every one of them as missing and could
not say why, because it measures `Interpreter.create()`, which loads none of
the borrowed library at all.

### The consequence for the prelude

`prelude.reb` currently holds JEBOL's own version of several dozen functions
Rebol writes in REBOL -- `empty?`, `does`, `rejoin`, `also`, `unique`,
`forever`, `comment`, `join`, `collect`, `split-path`, `funct`, `clos`, the
`-of` family and the `to-x` family among them. Each is a fork by the rule
above. Replacing them with the R3 files that define them is outstanding work,
and it is listed in `goals.md` rather than done here, because each replacement
needs the natives underneath it to be right first.

## 14. A module's private words never reach the library

A file whose header says `Type: module` loads into a context of its own, and
only the words its `Exports:` field names are copied into the library.
Everything else stays where the file put it.

JEBOL loaded all thirty-six borrowed files into one context. That is not a
smaller interpreter, it is a wrong answer, and the wrongness is silent.
Rebol's JSON codec is a module holding a parse rule named `exp` and another
named `stack`. Loaded flat, both replaced the library functions of those
names, and nothing reported it: the word still answered, it just answered a
block. `PortingBacklogTest` counted both as missing and could not say why.

The split follows Rebol's own three lists in `make/rebol3.nest`, carried in
`ORDER.txt` as a mark against each file rather than guessed from the name.
Guessing from the name is wrong in a way worth recording: `sys-codec.reb` is
in Rebol's sys list and its last line is
`export [register-codec decode encode encoding?]`. EXPORT is a real function
in `sys-base.reb` that copies each named word into the library, so the file
belongs in sys and four of its words reach lib because the file says so.

The sys files get Rebol's two-pass bind, and both passes are load-bearing.
Their own top-level set-words go to sys; every other word binds to the
library; and then sys wins again wherever sys holds the word, which is what
lets one sys helper call another. Leaving the third pass out bound EXPORT to
the library, where there is no such word, and stopped all fourteen codec
files on their first line.

### What it cost to find out

Nine natives were wrong and had to be fixed before a module would build. They
are listed in `goals.md`, and two patterns account for most of them: a
refinement declared in a native's spec and then never read in its body
(`assert/type`, `switch/all`, `construct/with`, `protect/lock`), and a rule
walked in pairs where the C walks one value at a time (`switch`).

The largest of them is that `bind` always copied. The C copies only for
`/copy`; without it, BIND binds the caller's own block and answers it.
MAKE-MODULE* binds one body four times over and then evaluates that body, so
with every bind answering a copy nobody kept, `do body` ran an unbound block
and the module came out holding a slot per word and a value for none of them.
Changing it moved no suite assertion either way, which says the suite does not
cover in-place binding rather than that nothing depends on it.

## 15. MAKE MODULE! and MAKE PORT! both call back into loaded REBOL

Neither builds its value. Each hands its spec to a REBOL function in the
borrowed library: MAKE-MODULE* in `sys-base.reb` and MAKE-PORT* in
`sys-ports.reb`. Rebol's C does the same in the same place -- `Make_Module` is
four lines and one of them is
`Do_Sys_Func(SYS_CTX_MAKE_MODULE_P, spec, 0)`.

So the seam runs both ways: Java calls REBOL as readily as REBOL calls Java.
Writing MAKE-MODULE* in Java instead would fork ninety lines of Rebol's own
code, and those ninety lines are where the EXPORT and HIDDEN keywords in a
module body are handled, where the header is checked, and where the choice
between a shared and an isolated namespace is made. Every one of those is
behaviour a script can observe, so a second copy of them is a second set of
answers. See decision 13.

The consequence worth knowing: `make module!` works only after
`sys-base.reb` has loaded, and `open` only after `sys-ports.reb` has. Both
answer `not-defined` on the helper before that, which is the right failure and
not a graceful one.

## 16. The load order is Rebol's, and it is text down in Rebol's own build

`make/rebol3.nest` holds three ordered lists -- `mezz-base-files`,
`mezz-sys-files`, `mezz-lib-files` -- and `Do_Global_Block` runs them in that
order with a different rebind for each. `ORDER.txt` is now those three lists,
in that order, with `-> sys` marking the middle group.

JEBOL had invented its own order: base and mezz files interleaved, sys files
last. That is why `base-funcs.reb` was absent for so long without anyone
noticing. It is second in Rebol's list, ahead of everything that uses FUNC,
FUNCTION, APPLY, DEFAULT, MODULE and CAUSE-ERROR, and JEBOL carried its own
versions of all six in the prelude instead. Nothing failed, so nothing pointed
at it.

Nineteen files became thirty-two. Seven were not on disk at all:
`base-funcs.reb`, `mezz-secure.reb`, `mezz-types.reb`, `mezz-control.reb`,
`mezz-help.reb`, `mezz-banner.reb`, `mezz-tail.reb`.

### What that cost, and what it says about the method

Every one of the following was found by a borrowed file stopping on it. None
was found by reading a catalogue, and none would have been:

- `collect-words` refused none for /IGNORE and had no /AS at all. Ten files.
- `apply` refused a block shorter than the function's argument list. The C pads
  it with none: `for (; n < len; n++) DS_PUSH_NONE`.
- A function's `/local` words held UNSET at entry. In R3 they are the arguments
  of the /local refinement, so they hold NONE. Rebol's LOAD is one CASE/ALL
  whose fourth clause is `none? body [body: source]`, and CASE/ALL evaluates
  every clause -- so reading a local before writing it is ordinary REBOL.
- `/local` was not a refinement at all, so its own word held unset. LOAD opens
  with `assert/type [local none!]` to check nobody passed /local.
- `assert/type` ignored /TYPE and just tested truthiness.
- `length?` refused an object. INTERN opens with
  `index: 1 + length? usr: system/contexts/user`.
- `to string!` of a binary printed the bytes as hexadecimal instead of decoding
  them as UTF-8. The url-parser works on a binary throughout.
- `utf?` was a codepoint-range predicate beside ASCII? and LATIN1?. R3's
  answers which byte order mark a binary carries.
- A loop body's context hung off the system context rather than the caller's
  frame, so a loop inside a function could not see the function's own words.
- `system/options` and `system/state` were missing most of `sysobj.reb`'s
  fields, and a set-path cannot create a field. Absent fields do not degrade,
  they stop the file that writes to one.

### Two things about binding that the order alone does not give you

**A sys file needs two binds, not one.** R3 runs these with rebind 2, which is
`Bind_Block(Sys_Context, ..., BIND_SET)` followed by `Bind_Block(Lib_Context,
..., BIND_DEEP)`: the file's own set-words go to sys and everything else goes
to lib. Two rather than one, because a sys file can use the same spelling for
both. `base-defs.reb` declares `decode-url: none` with the note "set in sys
init", and `sys-ports.reb` sets it with `set 'decode-url` from inside a nested
block -- that lit-word has to reach the library while the top-level
`decode-url: none` on the next line has to reach sys. Loading them into the
library instead is what made DECODE-URL none: the two became one word and the
none, being last, won.

**Every sys word is declared before any sys file is bound.** A file is bound as
it is loaded and a word with nothing to bind to stays unbound for good, so a
sys file calling a helper defined in a later sys file gets a word that never
resolves. That is not a load failure and says so nowhere: the file loads, the
function is defined, and it raises the first time anybody calls it. `sys/do*`
in `sys-base.reb` calls `do-needs`, defined in `sys-load.reb` three files
later, so every script run through it stopped on `do-needs has no value`. R3
has no such ordering because the sys context is built from a boot list before a
line of it runs; JEBOL does the same thing in two passes, which is cheap
because `LibrarySource` reads each file once for the whole process.

## 17. A function body is bound to its own words, and to nothing else

`Bind_Relative` in the C. A call rebinds the function's arguments,
refinements and locals; every other word in the body keeps the binding it was
text with.

JEBOL rebound the whole body through the frame chain at every call, and that is
wrong in a way that only shows up through one door. FUNC is itself a REBOL
function, so `make function!` runs inside FUNC's frame. A body rebound through
that chain resolves its free words in the library rather than where they were
text.

Rebol's own COLLECT is exactly that shape. It creates its KEEP function inside
itself, and KEEP writes to COLLECT's own OUTPUT:

    unless output [output: make block! 16]
    do func [keep] body func [value [any-type!] /only] [
        output: insert/:only output :value
        :value
    ]

With the body rebound, KEEP's OUTPUT was a different slot from COLLECT's, and
it held none. So did SPLIT, which is text on COLLECT, and so did every
corpus case that uses either.

The fix is `Binder.bindOnly`, which takes the set of names the function owns.
It is the smaller operation and the correct one: binding is not something a
call does to a body, it is something the body already has.

### A word that escapes its call still means the innermost call

Rebol binds a function's body once and stamps the *function* into every word
there, never a call. So a word in a body has no frame of its own, and `Get_Var`
finds one at the moment it is read - the C's comment says it plainly: "a
negative index indicates that the value is in a frame on the data stack, so now
we must find it by walking back the stack looking for the function that the word
is bound to". It walks from the innermost call outwards and stops at the first
frame of that function, so a word a function wrote always means the innermost
call's copy.

JEBOL binds a body to the frame of the call running it, which is a different
object each time and almost always the innermost one anyway. The exception is a
word that escapes: a function hands a value holding one of its own words to a
call of *itself*, and that word is read while the inner call is running. Rebol
reads the inner call's value; the straightforward port reads the outer call's.

So an outer frame carries a pointer to the call that has superseded it, and
points back at nothing when that call ends.

Rebol's own ARRAY is built on this. Each level of a multi-dimensional array puts
the word `block` into a list of index expressions and passes the list down, and
every level's copy of that word has to read the level that is running when the
innermost one finally evaluates it.

Two related facts fall out of the same design. A function's declared words are a
context that holds nothing when no call is running - a body shared between two
functions belongs to whichever was made last, and calling the other one has to
fail rather than read the wrong frame. And the C reuses a returned function's
stack frame, so a word still bound into one answers whatever call took the frame
over; under DO, that is DO.

### A declaration *is* a spec, and Rebol keeps them in three places

The docstring, the parameters with their types and their own docstrings, and the
refinements in the order they were text with their arguments after them. That
is what SPEC-OF and WORDS-OF answer out of - not something rebuilt from the
native registry, which knows the types and not the order, not the documentation,
and not which refinements take no argument at all.

`actions.reb` declares the sixty actions and `natives.reb` the hand-text
natives. The rest are text as comments beside the C that implements them, and
Rebol's build collects those into `generated/gen-natives.reb`. Missing that third
file left 45 functions - `gcd`, `access-os`, `compress` and the like - still
answering a rebuilt spec with no refinements in it.

### `system/platform` names the operating system, not the runtime

Six files in the borrowed library branch on that word, and every branch is about
local conventions: which character separates the entries of PATH, how a shell
argument is quoted, whether a filename comparison minds case, where an
application keeps its own files. A JVM on Windows has Windows conventions, so the
answer has to be Windows - and a word true of no operating system at all sends
all six down the arm meant for something else.

The host supplies it, through the machine it hands the interpreter
(`MachinePort`), because only something outside the domain may ask the machine.
A host that supplies none gets `JavaMachine`, which reads the JVM's own answer and
falls back to `JVM` - the C's own name for a build that knows nothing about where
it is - only when the JVM reports no operating system at all. The same machine
answers the home and start directories, the separator TO-LOCAL-FILE writes, the
process number ACCESS-OS reads, and the launcher behind `system/options/boot`, so a
host describing Windows gets a script that sees Windows throughout.

### Control-flow signals stop being signals at the outermost walk

BREAK, CONTINUE, RETURN and THROW travel as Java exceptions, which is how a loop
catches one without every native in between having to hand it back. When there is
no loop and no function, the signal arrives at the top - and the C has an error for
each: `break: {no loop to break}`, `continue:`, `return:` and `throw:`, the whole
of the Throw category in `boot/errors.reb`.

So the outermost walk is where they are turned into those errors. `spec/embed.allium`
says nothing a script does may reach the host as a throwable, and `do reduce [p 7]`
with a BREAK path in P throws `LoopSignal` out of the interpreter otherwise.

TRY does **not** do this itself, and that is deliberate: the C's TRY traps errors and
lets a thrown value past, so `try [break]` still ends the script. Only TRY/ALL disarms
one, and it makes the same four errors.

### NEAR and WHERE are fill in on the way out, once

Both fields exist because a script reads them, and they cannot be fill in where the
failure happens - a native raising `zero-divide` has no idea what block it is in. So
they are attached at the one place that has the frames: the walk's own catch.

NEAR is the fragment from where the *innermost call* began, which is why the pending
call records that - by then the block has moved past it. WHERE is the chain of names
those calls were reached through, innermost first.

Once, and only if nothing has said already, because that catch sits in a loop every
enclosing frame also runs: the innermost answer is the true one and the outer passes
must leave it alone.

It is not R3's answer exactly and cannot be. R3 fills both from its own data stack, so
WHERE runs on down into the console's frames - `[/ try do either either if -apply-]` -
and NEAR points at the *caller's* block whenever a failure happens before the callee
gets a frame, which is where its argument checking runs. What matches is the part that
is about the script rather than about the interpreter.

### The record of open calls is a field, and the walk's frames are not

The frames are local and go when the walk returns, however it returns. The record of
which calls are open is a field, so a raise that unwinds past the loop leaves every
call it passed through still recorded - which makes STACK/DEPTH climb by one for every
error a script catches and never come back down, and those same entries are what DS
prints. Closing the record in the walk rather than where a frame is popped covers the
exceptional way out as well as the ordinary one.

A paren and a function body push a frame rather than recursing, so a script that
recurses a thousand deep costs a thousand small objects on the heap instead of a
thousand JVM frames. That is what lets the depth limit be a promise rather than a
hope, and why `forever: func [n] [forever n]` reports an error instead of killing the
process.

## 18. No runtime dependencies. The JDK, or write it out

A function with no direct equivalent in Java is text in Java. It does not
acquire a library.

`build.gradle.kts` has four dependencies and all four are `testImplementation`:
JUnit, jqwik, AssertJ, ArchUnit. The interpreter itself is compiled against the
JDK and nothing else, and that is a property to keep rather than a coincidence
to notice. A REBOL interpreter that needs a jar fetched from a repository to
read a PNG or hash a string is not portable, and the whole point of putting it
on the JVM was that it would run wherever the JVM does.

What that has meant in practice, all of it in `Encodings.java`:

- **Bundled and used**: `java.util.zip` for deflate and the CRC-32,
  `java.security.MessageDigest` and `javax.crypto.Mac` for the digests and
  their keyed forms, `java.nio.charset` for ICONV.
- **Written out** because the JDK has no equivalent: gzip's ten-byte header and
  eight-byte trailer (the JDK only offers them wrapped in a stream, and a
  stream is `java.io`, which the dependency rule keeps out of the domain),
  CRC-24 as OpenPGP defines it, the sixteen-bit one's complement TCP sum, base
  36 and base 85, Rebol's own CLOAK scrambler, and the five PNG delta filters
  with their Paeth predictor.

The rule has a second effect worth naming: writing it out forces the port to be
read out of the C rather than delegated to a library that is nearly right. The
Paeth predictor's tie-breaks are ordered -- left, then above, then above-left --
and a library that broke them differently would corrupt flat colour and pass
every casual test.

## 19. The library may read the clock while it loads. A script may not, unless the host said so

`Interpreter`'s constructor grants `HostService.CLOCK` for the duration of the
boot and then narrows to exactly what the host granted:

```java
Set<HostService> duringTheBoot = EnumSet.of(HostService.CLOCK);
duringTheBoot.addAll(bounds.grantedServices());
...
natives.grantOnly(bounds.grantedServices());
```

Rebol's own `prot-mysql.reb` opens with `last-activity: now/precise` inside a
top-level MAKE OBJECT!, so the file cannot load at all without a clock. Refusing
it means a host that granted nothing gets a language with no MySQL scheme in it,
and the grants exist to confine what a *script* can reach rather than to decide
which of Rebol's own files exist. Loading the library is building the
interpreter; running a script is the thing the grants are about.

**The clock and nothing else.** Reading it cannot leak anything and cannot change
anything outside the process, which is not true of files, the network or starting
another program. If a borrowed file ever wants one of those at load time, that is
a decision to take with the file in hand rather than a precedent this sets.

`natives.forgetStartupState()` follows for the same reason: what the library's
own loading caught is not what the script did, and `system/state` is the script's
view.

## 20. An image's bytes are RGBA here, whatever the platform stores

**Rebol's own pixel byte order is per-platform**, and this is the one place so
far where copying the C byte for byte would be the wrong port.
`include/reb-c.h` picks a layout at compile time:

```c
#ifdef ENDIAN_BIG
#define C_A 0   //ARGB pixelformat used on big endian systems
#define C_R 1
#define C_G 2
#define C_B 3
#else
#ifdef TO_ANDROID_ARM
#define C_R 0   //we use RGBA pixelformat on Android
#define C_G 1
#define C_B 2
#define C_A 3
#else
#define C_B 0   //BGRA pixelformat is used on Windows
#define C_G 1
#define C_R 2
#define C_A 3
```

So the same image is ARGB, RGBA or BGRA in memory depending on where Rebol was
built. That matters here more than it does there, because **the plan is desktop,
the web and Android**, and Android is exactly the platform Rebol treats
differently. Three builds of JEBOL that stored pixels the way each host prefers
would be three languages.

**JEBOL stores red, green, blue, alpha in that order, everywhere, and translates
at the edges.** The edges are few and all of them are already fixed by the
language rather than by the platform:

- **Molding** writes `RRGGBB` per pixel and appends a second binary of one alpha
  byte per pixel, and only when some pixel's alpha is not `0xFF`.
  `Mold_Image_Data` composes each pixel through `TO_RGBA_COLOR(pixel[C_R],
  pixel[C_G], pixel[C_B], pixel[C_A])` -- it reads the platform's order and
  writes a fixed one. That fixed one is the language.
- **A pixel as a value** is a tuple, `r.g.b` or `r.g.b.a`, in that order.
- **MAKE from a binary** reads `RRGGBB` triples, and the alpha binary one byte a
  pixel.

Which is to say Rebol's own observable behaviour is RGBA on every platform; only
its storage moves. Storing what it observes removes a whole class of
platform-dependent defect and costs nothing, because nothing outside the value
class sees the bytes.

**The shape when a renderer arrives: one port, three adapters, chosen by the
runtime.** Each surface wants a different native order -- an `int[]` in
`TYPE_INT_ARGB` for `BufferedImage` on desktop, an RGBA byte buffer for a canvas
on the web, `ARGB_8888` for a `Bitmap` on Android -- so the conversion is exactly
the kind of thing this codebase already puts behind a port:

```
domain/eval/PixelSurfacePort      what the domain asks for, in RGBA
adapter/host/DesktopPixelSurface  BufferedImage, BGRA/ARGB int[]
adapter/host/WebPixelSurface      canvas buffer, RGBA bytes
adapter/host/AndroidPixelSurface  Bitmap, ARGB_8888
```

Same arrangement as `FilePort` and `FileSystemPort`, `WindowPort` and
`DesktopWindows`. The host chooses the implementation and hands it in, which is
what it already does for every other service, and `Bounds` is where a host that
has no surface says so.

The dependency rule makes this mandatory rather than advisory.
`DependencyRuleTest` forbids `java.io..`, `java.nio.file..` and `java.net..`
inside `org.jebol.domain..`, and forbids the domain depending on adapters at all.
`java.awt.image.BufferedImage` belongs on that forbidden list the day a desktop
surface exists: reaching for it inside `ImageValue` is the mistake this decision
exists to prevent, and the linter should be the thing that says so.

**Not built yet, and not to be built speculatively.** There is no renderer and no
second implementation, so the port is a plan rather than code -- the rule about
patterns earning their name applies. What is fixed today is the half that costs
nothing: the value stores RGBA, and nothing above `ImageValue` ever sees a byte
order. If that holds, adding the three adapters later is additive. If it does not,
the language has become three languages.

## 21. What ImageIO gets wrong, and what is text by hand because of it

The JVM's own image codec arrives with the runtime and reads and writes PNG,
JPEG, GIF and BMP everywhere Java runs, so the "only on Windows and macOS so
far" the C says of its own shim is not a limit this platform has. Four of its
behaviours are wrong for this port, and each cost a real defect before it was
understood. They are recorded here because `JavaImage` now reads as ordinary
code and nothing in it says why.

**The BMP writer refuses every thirty-two-bit picture it is offered**, under
every compression type: "Image can not be encoded with compression type BI_RGB
and 32 bits per pixel". Going through it means writing twenty-four bits and
losing the transparency, or not writing a BMP at all. A real 3.22.5 loses
nothing, so the file is text out directly instead. The fifth version of the
header is what makes the alpha possible -- `BITMAPV5HEADER` carries a mask per
channel, so the file says which bits are which rather than leaving a reader to
assume. The runtime reads that back perfectly; only writing it is missing.

**Left to itself the GIF writer sets the interlace flag**, and its own reader
then hands back a picture with the rows in the wrong order. A two-by-two of four
colours came back as three, and JEBOL could not read a GIF it had just text
even though a real 3.22.5 read it perfectly. A real 3.22.5 writes those flags as
nought, so the writer is driven directly and progressive mode is disabled.

**Handed a full-colour image, the GIF writer picks a palette by quantising**,
and quantising merges colours that sit close together -- two dark reds a step
apart came back as one. A picture with no more colours than the table holds
needs no quantiser: it gets an entry apiece and every colour survives. Past two
hundred and fifty-six there is no room and something must go, so the picture is
left as it was and the writer quantises after all. Which colours it loses is its
own business, and pinning that would pin a version of ImageIO rather than any
behaviour of the language.

**JPEG has no alpha channel**, and handing ImageIO a picture that still has one
gives back a picture with its colours rotated. The channel comes off before
writing and a JPEG comes back opaque, which is what it would have been anyway.

One more that is not a fault, only a shape: `ImageIO.read` takes the first image
in a stream and an animated GIF holds several, so reading goes through a reader
that is asked for its own count first. Every frame up to the one wanted is
drawn, not just that one -- a GIF frame after the first is usually a patch
rather than a picture, a small rectangle placed at an offset covering only what
changed, so reading it alone gives that patch on its own. What a viewer shows is
the patch laid over what was already on the canvas, and that is what the
checksums a real 3.22.5 answers are taken of.

## 22. The library is read once per process, and never shared

Rebol's own library is six hundred thousand characters and every interpreter
was reading all of it. That was most of the sixty milliseconds a new
interpreter cost, and a suite that builds sixteen thousand of them spent most
of its afternoon on it. The text does not change between interpreters, so
neither does what it reads as -- `LibrarySource` reads each file once for the
whole process.

**What does change is what happens to it afterwards, and that is the whole of
the risk.** A block loaded from source is the block a function's body *is*, so
a script that appends to a literal inside one is changing that literal for
good. Within one interpreter that is REBOL behaving as it should; across two it
is a disaster. So nothing shared is ever handed out: every series in the cached
reading is copied on the way to the caller.

**A reading holding a series the copier does not know how to copy is not cached
at all.** Construction syntax can put a map, a bitset, a vector or an image into
a source, and each has mutable storage of its own. None appears in the files
JEBOL borrows today; the day one does, that file drops out of the cache rather
than sharing storage between every interpreter in the process. Refusing to cache
is slower and always right, where guessing that some other datatype is safe to
share would be faster and wrong in a way no test would name.

**Two things made from the reading are kept too, because every start made them
again and always got the same result.** The first is a file's outline: its
header and the words it sets, which a start asks for before it loads the file.
The second is the text of a module that waits in `system/modules` until a
script imports it. The first interpreter writes that text with MOLD, and each
interpreter after it stores its own copy, so a script that changes one changes
nothing for the next. Neither the outline nor the text can be changed by a
script, so sharing them is safe.

This was done on 2026-12-24, when the optional parts had made a start half as slow
again. A warm start with every part went from 42 ms to 30 ms, which is what the
core alone took before, and the core alone from 29 ms to 23 ms. The other way,
running a part's file only when a script first uses it, was not needed: it would
have had to keep the names in `system/codecs`, `system/schemes` and
`system/modules` right for files that had not run.

## 23. The boot order, and why each step sits where it does

`Interpreter`'s constructor runs eight steps and the order of five of them is
forced by something. The code now reads as a plain list of calls, so the
reasons live here.

**The prelude before anything else.** The standard function set is two layers:
natives text in Java because they reach something the language cannot, and
`prelude.reb`, text in REBOL because it can be. Loading it in the
constructor rather than lazily means its functions see the natives and each
other, and that nothing can observe an interpreter without it. A failure there
is a defect in JEBOL rather than something a script did, so it raises rather
than leaving an interpreter half-built -- which is true of every step below.

**`system/modules` before the borrowed library, not after.** A module that
loads replaces its own address in the same object: `repend system/modules [name
module]` is the last thing LOAD-MODULE does. So that table is both the list of
what may be fetched and the record of what has been, and filling it in
afterwards would write the addresses back over the modules.

Each address names the `bundled:` scheme rather than `src.rebol.tech`, so a
module is read out of this build and cannot change under a running system.
Rebol evaluates what comes back from that host with no signature, no checksum
and no pinned version between the wire and the evaluator. DOWNLOAD-EXTENSION
does `content: read source` either way and never learns the difference. Only
the thirteen modules this build has no other way to reach are listed: Rebol's
table also names fourteen compiled shared libraries, which nothing here can
load, and nineteen modules this build already vendors.

**The schemes partway through the borrowed library, not after it.** Exactly one
borrowed file forces this. `view-funcs.reb` ends by calling INIT-VIEW-SYSTEM,
which reads `system/ports/event/extra` on its ninth line, so the event port has
to be open before that file runs -- and opening it needs MAKE-SCHEME, which
comes from `sys-ports.reb`, loaded earlier in the same walk.

The event port is opened even where no host supplied a screen, and a real
3.22.1 does the same: its console build has a whole event port with a default
AWAKE that prints and no graphics behind it.

**`system/ports/system` is the one queue everything goes on.** Its STATE is the
events waiting and its DATA is the ports that have woken, and WAIT is nothing
but a loop over its AWAKE. Without it a protocol has nowhere to put an event
for a port other than the one the event arrived on -- which is exactly what TLS
needs, because its caller waits on the TLS port while the events come from the
TCP port underneath.

**`system/ports/output` exists even though nothing writes through it.** The
output port does the writing; REBOL code asks the console port how wide the
terminal is, and HELP asks on its first line. Left as none, a script calling
HELP got `query does not allow none!` instead of help.

**JEBOL's own boot steps are REBOL files, not Java text blocks.** They live in
`/org/jebol/boot/` because a scheme's INIT is a function and a table of
addresses is a block, and neither reads as either when quoted inside another
language. Writing any of the six scheme registrations in Java would be a second
implementation of a rule REBOL already states once. A missing one is a broken
build rather than something a script did.

**MD4 and RIPEMD-160 are text out, because the catalogue lists them and
`java.security` has not got them.** The shipped jar takes no dependencies, so the
alternative to writing them is not offering them, and a name in
`system/catalog/checksums` that cannot do anything is the one thing a catalogue
must not be. MD4 is thoroughly broken as a cryptographic hash and has been since
the nineties; it is here because file formats and protocols text when it was
new still carry MD4 sums, and reading one of those means computing one.

**A `string!` is stored as codepoints, not as the host language's string type.**
REBOL strings are mutable series indexed by character with constant-time access.
Java's `String` is immutable and indexed by UTF-16 code unit, so `"a😀b".charAt(1)`
is half an emoji. Neither property is negotiable for a `string!`.

**SHAPE is read directly rather than through DELECT**, because its arguments are
all pairs and numbers in text order - ten commands, each with a relative form
text as a lit-word. Specified in `spec/draw.allium`.

## 24. Two renderers are held to the paint list exactly, and to each other only where it is physical

**The paint list is the one representation, and it stays that way.** A DRAW
block is read once into a list of instructions carrying absolute positions;
Java2D executes it for a window and a canvas executes it for a page. Neither
decides anything. That is why thirty-four commands cost one reader rather than
two renderers' worth of dialect.

**No SVG.** A DRAW block is a run of orders with state carried between them --
set the pen, set the transform, draw, push, pop -- and Canvas 2D and Java2D are
that same model, near enough one to one. SVG is a document you assemble, so
`push` and `matrix` would become nested groups with transforms on them: a
conversion that can be wrong, kept in step with two renderers that do not need
it. It would also buy nothing for agreement, because a browser rasterises SVG
with the engine it rasterises canvas with.

**What no toolkit has is worked out in the domain**, and reaches both
renderers as something they already draw identically. Gouraud shading becomes
a mesh of flat triangles; a conic gradient becomes a fan of wedges; a diamond
one becomes rings; a two-colour dash becomes two paths; a keyed image becomes
a copy with a colour made see-through; a warped or scaled image becomes a
resampled copy. The alternative -- each renderer approximating separately --
is two pictures, and no reference anywhere to say which is right.

Scaling is the clearest case. How a rasteriser resizes a picture is its own
business and the two disagree, so IMAGE-FILTER resamples here and hands both
the finished pixels.

**The renderers share one primitive beyond the instruction list: clipping to a
path.** Both toolkits have it natively. It is what makes a conic gradient fill
a circle rather than the square the circle sits in.

### The comparison is exact inside a shape and tolerant on its edge

The browser gate demanded zero differing pixels, and passed for as long as
every shape in its picture was an axis-aligned box. A box has no part-covered
edge, so both engines answer the same thing. The first curve, sloped stroke,
gradient or letter ends that -- two rasterisers disagree about how much of an
edge pixel a shape covers, and no care in either port removes it.

So the gate was split rather than loosened:

- a pixel away from any edge must match exactly, because a difference there is
  one renderer executing the instruction differently;
- a pixel on an edge may differ by up to 24 of 255, and at most a fortieth of
  the picture may be edge that uses the allowance.

Both numbers live in `spec/screen.allium`, so widening one is a change to the
specification rather than a number somebody nudged in a test. "On an edge" is
decided from the picture and not from the geometry: a pixel is on an edge when
the eight around it are not all one colour. A deliberate twelve-by-twelve
patch differing by seven is still caught.

**Text is out of the raster comparison on purpose.** Java2D and a browser
measure and hint glyphs differently, so the same string at the same size lands
on different pixels. The words, the place, the size, the weight and the colour
are decided in the domain; the shapes of the letters are the toolkit's.

## 25. The web build compiles the core as it is, and substitutes only what the browser lacks

**There is one copy of the interpreter.** The web build compiles `src/main`
with TeaVM exactly as the JVM compiles it. `src/teavm` holds the web's own
additions and nothing else: the entry point the page calls, one substitution
policy, the classlib stand-ins for the JDK classes the browser does not have,
and the resource list. No core class is forked, and no library file is text
twice. Where TeaVM cannot compile a construct at all, the construct is rewritten
in place to one it can, and the rewrite is answer-preserving rather than a
switch: for example two guarded `case Whole(long magnitude) when ...` arms of one
switch become bare patterns with the accessor in the guard, which both compilers
take. The JDK gate is what proves those rewrites change nothing: the whole
suite runs against them on the JVM.

**What the browser lacks is substituted, never branched on.** One policy class
names every substitution, so a reader can see the whole list in one place.
`ProcessHandle` answers that only
this process exists; `PhantomReference`, which the classlib lacks, is a weak
reference with a null `get()`; `File.setExecutable` is behind one class whose
web form answers true without touching the file. Nothing tests a runtime flag to
decide which platform it is on.

**Crypto is refused, not faked.** Every `javax.crypto` and `java.security`
algorithm class the core reaches for is a stand-in whose methods throw an error
naming the method. A page that asks for a signature gets a refusal rather than
an answer invented in the browser. Digests and HMACs came later, through the
browser's own WebCrypto -- decision 34 -- and how TLS is checked is decision
43's.

**The web compile lives in the second gate.** `browserCheck` depends on
`buildWasmGC` and then runs the page the way a reader would, in a real Chrome;
`check` stays a JDK-only gate. The trial's script is now a fixture: the Rebol
sits in a `<script type="text/rebol">` tag on a real page, one test runs that
tag's script on the JVM and pins the seven lines it prints, and one drives the
same page through the WebAssembly build and reads the same seven lines out of
the DOM. The TeaVM faults met on the way, and the numbers the trial measured,
are in `docs/web-port.md`.

## 26. The process opens no window unless a window is asked for

**JEBOL runs headless, and `--screen=window` is what turns the display back
on.** A page draws its own window, so the JVM serving it has no use for
macOS's window server - but measuring a letter to answer SIZE-TEXT loads
`java.awt`'s fonts, and the moment AWT initialises macOS gives the process a
Dock icon. Someone who opens the page and sees a stray app appear beside it
reads that as a fault in the page, and they are nearly right.

So the CLI chooses `java.awt.headless` from the switch before anything else
runs: true for a page, and for the bare console, and false only when
`--screen=window` was asked for. The launcher script a child is started from,
and the JDK start scripts the build produces, carry the same flag. Headless
AWT still measures text, so nothing about layout changes; the Dock entry goes.

## 27. WAIT's pause is a port, and the screen's queue holds no lock

**The two pieces of blocking code the web port named are gone.** They were
WAIT's `Thread.sleep` and the `synchronized` methods on `ScreenEventQueue`,
and both are gone: the first is a port and the second is the adapter's job.

**The pause is a port.** `PausePort` (`org.jebol.domain.host`) has one method,
`pauseFor(long milliseconds)`, and answers whether the slice happened. WAIT
asks for one fifty millisecond slice at a time and checks its own reason to
stop between them, so the length and the deadline stay the interpreter's and
only the pause crosses. Every interpreter is built with `ThreadPause`
(`org.jebol.application`), which stops the thread the script runs on, so `wait`
works with no host at all; a host with its own supplies it when the interpreter
is built. The web build
gets its own when the worker arrives, which is why the seam exists: a worker
can be stopped outright, and a page's main thread cannot.

**The pause is not a grant.** A host that granted nothing still gets a working
`wait 1`, because waiting for time is the interpreter's own act rather than a
service; what a host may refuse is a wait on a screen or a port, and those
refusals are already there. A platform that will not let the time pass answers
false, and the wait ends there rather than failing - the same path an
interrupted thread takes, which `isEndedByAnInterrupt` in
`BrowserScreenFromTheSourceTest` was already pinning.

**The queue is plain.** `ScreenEventQueue` is now an `ArrayDeque` with no
`synchronized`, because only the interpreter's own thread touches it. The
crossing belongs to the adapter: `GobScreen.posted` leaves an event in a
`ConcurrentLinkedQueue` from whatever thread the toolkit calls on, and
`acceptNextEvent` moves what was posted into the interpreter's queue when the
interpreter asks for one. `BrowserScreen` already worked this way; a desktop
window now does too. The cross-thread tests in
`ScreenInvariantsFromTheSourceTest` exercise the crossing, including an event
posted while the interpreter is inside `do-events`.

**Measured while doing this: TeaVM's `Thread.sleep` works in a browser.** A
page script that waits prints its later lines once the fiber is resumed by
`setTimeout`. But `teavm.exports.main` returns at the first suspension, so the
page harness must be told when the script has really finished rather than
writing its output when `main` returns; that is the worker's business, text
down next.

## 28. The interpreter runs in a worker, and the run loop lives on main's fiber

**A page's worker runs the WebAssembly interpreter and owns the canvas; the
page's own thread only paints what arrives and posts what the operator does.**
The worker's shell (`src/teavm/js/jebol-worker.js`) loads the module, calls the
boot, and speaks for the page. Java's side is `WorkerInterpreter`
(`src/teavm`): `main` boots and then runs the loop - await a script from the
page, run it, report, repeat. Paint lists cross to the page as the same JSON
the server arrangement writes, so the page paints with the existing renderer;
decision 35 replaced that renderer afterwards, and the page now replays the
same surface calls the desktop draws.

**Events go by postMessage and TeaVM's pause-and-resume, not by shared
memory.** The shell buffers the page's postings in a plain JavaScript array;
Java pulls them on the interpreter's own thread, before each run and whenever
the wait asks for an event. Nothing re-enters the module while a fiber is
suspended, and the page needs no cross-origin isolation. Latency is the wait's
ten millisecond poll.

**The run loop has to live on main's fiber, and this cost a day to learn.** A
script's `wait` suspends through TeaVM's fiber machinery, and that machinery
only exists on the path that enters through `main`: a call arriving from a
page callback - an exported method invoked from `onmessage` - runs with no
fiber armed, and the first suspension throws
`IllegalStateException` from `Fiber.suspend`. So the page's call does not run
the script; it hands the script to a `JSPromise` the run loop is awaiting, and
the script runs inside main's fiber where suspension is legal. `JSPromise.await`
(`org.teavm.jso.core`) is the sanctioned pause-and-resume from Java.

**Three smaller lessons.** A method a page calls as a function wants
`@JSExport`, not `@Export`: the first is a JS-facing export the runtime
registers where `teavm.exports` can see it, the second is a raw wasm export
nobody wraps. JSBody classes substitute by whole class and static method -
`DefaultFont` became a factory class because the constructor-call
substitution of `JavaTextMeasure` never applied, while the same shape as a
static call applies fine. And the classlib lacks `ConcurrentLinkedQueue`, so
the web build carries `TConcurrentLinkedQueue` at the classlib's own mapped
name and the classlib's policy finds it; the JVM keeps the real thing.

**The worker says when it has failed.** A worker that died quietly would leave
a page waiting forever, so the shell reports load failures, boot throws and
unhandled rejections to the page, and the browser gate treats any `failed` or
`worker error` line as the end of its wait.

## 29. The page's measurement is taken, not applied

**`BrowserScreen.theBrowserMeasures` queues; the interpreter takes.** The
posting used to write the root gob's size from the thread that carried it,
racing the script that may have been reading that very size. Now the
measurement joins a queue like a click, and the interpreter takes it on its own
thread at two moments: before a run starts, and whenever the wait asks for an
event. A script sees the new size from the moment the interpreter takes it,
and never mid-expression; a window opened after the take centres against the
new size.

**Events are left where they were.** The run-start take takes measurements
only. A click posted between two runs is still judged when the interpreter
takes it inside a wait, which is what
`judgeAClickWhenTaken` in `BrowserScreenFromTheSourceTest` pins - taking
events at run start as well broke that, and the take was narrowed until it
did not.

**A posting that cannot be a size is dropped** - a negative side, or a
missing one - the same rule the event postings already followed: what cannot
be delivered whole is not delivered at all.

## 30. A task's body runs where the host gives it a thread, and nowhere else

**In a browser, never.** A worker has one execution context and the script's
run occupies it; a task's body would be the second thread inside an
interpreter the domain model says one thread owns. `DO` of a task there starts
nothing, which is also what a real 3.22.5 does with it, and the suite's
assertion (`do make task! [1 / 0]` answers the task) stays green.

**On the JVM, by a fresh interpreter on a thread of its own.** The seam is
`TaskPort` (`org.jebol.domain.host`), wired by the host like the file system
and the screen; every interpreter starts with the port that starts nothing.
`ThreadTasks` (`org.jebol.adapter.host`) runs the body in a fresh
interpreter on a daemon thread: the parent's output, none of the parent's
contexts, no deadline, and what it raises stays at its own edge. The console
wires it; the web build does not.

**Decided while building the web worker**, which is what showed what a
platform can give the interpreter. The spec rule is
`TheFateOfATasksBodyIsTheHostsToDecide` in `spec/natives.allium`, replacing the
open question that stood there.

## 31. A host that lacks a service is a different fact from one that did not grant it

**The browser is the host that forced the distinction.** The service model
already had three refusals -- `not_granted`, `not_present`, `never_portable`
-- but nothing could produce the middle one except a window port that was
absent. A page can offer some of what a machine offers and cannot offer the
rest at any price: it has no raw connection for TCP, UDP or DNS, no way to
start a program and no environment it was launched with.

A working directory turned out not to belong in that list. It is the
interpreter's own -- which directory a relative path counts from -- and costs
the page nothing, because it lives inside the store the host already has, so
a browser offers it and grants it. Building the examples with no server is
what showed it: the examples' layouts are loaded by name, and a page
without a working directory cannot `load %sliders.r` at all.

**So `Bounds` carries a second set beside the grants.** `markUnavailable(NETWORK)`
says this host has no such service at all, and `grant` refuses a service
the same bounds mark unavailable, because a host that could change its mind
should have left it ungranted. A refusal picks its reason from the two sets:
in the unavailable set, it
is `not_present`; merely ungranted, it stays `not_granted`. The sentence
names the host, which names itself once with `calls("a browser")`, because
the domain knows nothing about browsers and should not learn.

**The two are refused before anything is attempted**, so a script cannot
learn whether a host exists by timing a name lookup it was never allowed to
make. The web build's three are `NETWORK`, `PROCESSES` and `ENVIRONMENT`;
the spec rule is `ABrowserOffersWhatItsPageCan` in `spec/embed.allium`, and
the tests that pin the sentences are `ABrowserHostFromTheSourceTest`.

## 32. A host that fetches owns the http and https schemes' actor

**CALL is not the only thing a browser does differently with a URL.** Rebol's
`prot-http.reb` implements HTTP over a TCP connection it opens itself, so on
the web it could only ever be refused. The browser has its own fetching, with
its own names, certificates, redirects and cookies, and the goal for the web
is that `read http://...` uses it.

**The seam is the scheme's actor, not the scheme.** `HttpPort`
(`org.jebol.domain.host`) is a new port: one exchange in, one answer out.
A host that supplies one with `HostPorts.withHttp(port)` gets the actor of
`http` and `https` swapped for
`HttpSchemeActor`, a native that answers OPEN, READ and CLOSE through the
port and declines everything else. Rebol's protocol stays loaded and the
scheme keeps its spec and its `info`, so `query http://x none` answers the
same three extra fields as before, `system/modules` still lists `http`, and
a host that supplies nothing is untouched: `read http://` then reaches
`prot-http.reb` and the `NETWORK` service exactly as it always did.

**The answers are Rebol's own, because a script must not be able to tell
which one answered**: the body as text unless `/binary`, `/string` and
`/lines` honoured, `/part` and `/seek` trimmed and sent as a `Range`, a
redirect followed, a status of 300 or 400-and-up raising `protocol`, and a
url that could not be reached raising `no-connect`. `write` has no arm yet
and says so with `no-port-action`, naming the verb.

**Which bodies are text is the content type's decision, as it is in
`prot-http.reb`'s own `decode-result`**, and that was verified against a real
3.22.5 rather than read off the source: a charset parameter, `text/*` or
`application/json` decode (by that charset where one is named, and a charset
nothing can decode leaves the bytes alone); anything else -- an octet stream,
an image, no declared type at all -- is answered as the bytes it is, and
`/string` and `/lines` force text whatever the type says. The first probe of
this was read as saying a 404 answered rather than raised, and turned out to
be pointing at a file that existed, so its "404" was a 200. The corrected
probe is what the rule was text from.

**The body crosses decoded.** Undoing a content coding is part of fetching:
a browser's own `fetch` has done it before it answers, so the actor does not
decompress and the `HttpPort` contract says so.

**The web build's `WebHttp` meets the port with `fetch`,** and the run waits
on the promise while it is in flight -- the same pause-and-resume a WAIT
uses. A `@JSBody` script returns the status, the headers, the bytes and
a reason rather than throwing, because a JS exception crossing back into
Java would be the host exception the invariant forbids.

## 33. The browser's files are the worker's memory, and its console is the page's element

**The browser's files are the page's private store for the site.** OPFS,
reached through `WebFiles.Store`: the whole tree is loaded once at boot, so
every read is answered from memory and never waits, and every change is
awaited into the store, so a file a script has finished writing is a file a
reload finds. A host whose browser has no store gets the memory one, which
keeps nothing. `WebFiles` keeps the confined filesystem's shape: a root that
shows as `/`, a per-port working directory, and `..` clamping at the root.

**The console is the page.** What a script printed the page shows; a line
the operator types arrives as a posting and `WebConsole.readLine` takes it,
stopping the run a slice at a time while it waits, so the worker's event loop
keeps delivering. A line the page cannot read without showing it (a password)
is refused rather than read in the open.

## 34. The browser's cryptography comes from WebCrypto, and its refusals are errors

**Built: digests and HMACs come from WebCrypto, the rest is refused.**
`DigestPort` (`org.jebol.domain.host`) is the port, and the host supplies the
one this build computes with as a port on `HostPorts`: `JvmDigests` over
MessageDigest and Mac, which has Rebol's whole catalogue, and, in the web
build, `BrowserDigests` supplied by the worker over `crypto.subtle`.
WebCrypto's
catalogue is fixed -- SHA-1, the SHA-256 family, and HMAC over them -- so a
browser's digest methods are those four and the rest (`md5`, `sha224`, the
SHA-3 sizes) are not in `system/catalog/checksums` there and are refused
`invalid-arg` by name. The checksum port reads a file through the port's
running digest; the browser's keeps the bytes and digests them when asked,
because crypto.subtle cannot be fed a piece at a time. JEBOL's own Java
digests (RIPEMD-160, xxHash, MD4) are unchanged and work everywhere.

**And its refusals are ordinary REBOL errors, not host exceptions.** A
method the host has not got raises `feature-na` from the port's own refusal,
and the crypt port's ciphers catch the web stand-ins'
`UnsupportedOperationException` and refuse by name the same way. Nothing a
host cannot compute escapes as a Java throwable, which the invariant
`NoFailureEscapesAsAHostException` forbids. The browser gate asserts that the
worker's SHA-1 and HMAC equal the ones the JVM takes.

## 35. One way of rendering: one executor in the domain, one adapter per platform, one font

**The paint list is walked once, and that walk lives in the domain.** It
becomes calls on a surface -- clip, opacity, transform, fill, stroke, image,
text -- each call carrying its own state so nothing is saved or restored
between them. An adapter implements those calls on one toolkit and decides
nothing: `Java2DSurface` for a desktop window, the page's replayer for a
canvas, `Canvas` and CoreGraphics later. The spec's `DrawingCommand` is that
list, and the rule is that the same paint list produces the same calls on
every surface.

**The alternative was a rasteriser in the domain, and it is not taken.**
The web port's plan as first text wanted fills, strokes, curves,
coverage, gradients, images, clipping and glyphs all scan-converted in
JEBOL, with every platform copying the finished grid. It buys pixels that
are identical everywhere. It costs a rasteriser and a TrueType glyph
rasteriser, built and kept for ever; text without the platform's hinting,
which is a visible loss on the desktop; full-screen software repaints in a
worker and later on a phone where the platform would have used a GPU; and
`gamma` is the only feature it would add that the toolkits lack. R3 ported
AGG into every platform because in its day no platform had a vector API;
today every platform has a good one. What the rasteriser would have
guaranteed, the spec already bounds: a pixel inside a shape matches exactly,
an edge pixel may differ by at most 24 of 255 across at most a fortieth of
the picture, and those two numbers are a change to the specification rather
than a nudge in a test.

**One font supplies the metrics, and it is carried by the build.** Noto Sans
Regular, under the SIL Open Font License, read at the edge and handed to the
domain as bytes the way the error catalogue and the borrowed library already
are, and embedded in the WebAssembly module by the existing resource list.
A reader in the domain takes its `cmap`, `hmtx`, `head`, `hhea` and `maxp`:
units per em, ascender, descender and advance widths, and no outlines at
all. That answers `SIZE-TEXT`, wrapping, line breaks and carets, so those
are the domain's and the same on every platform -- which the spec already
claimed and the code did not do, because each renderer measured with its own
toolkit's font. Each adapter then draws glyphs with the same face, so the
letters are one design everywhere and only the hinting differs. The page
stops laying text out: a few hundred lines of JavaScript that duplicated
`TextLines` are deleted rather than kept in step.

**An adapter draws a stroke where the call puts it.** Comparing stroked
curves, splines, joins, dashes and arrows between the two adapters found every
dash end in Java2D smeared across two pixels where the canvas stopped dead.
That was Java2D's default stroke normalisation moving strokes toward pixel
centres, which a canvas never does, so `Java2DSurface` draws strokes pure.
With that, the stroked pictures match exactly inside every stroke and stay
within the edge allowance; the allowance was not widened.

**Decided while planning the web port**, after the plan's first draft
proposed the rasteriser. Goals 3 and 4 change with it: a phone app
implements the surface on its own canvas rather than copying a grid.

## 36. A page is painted between events, not once per show

**The browser adapter coalesced nothing, and a drag showed what that costs.**
A GUI shows every face that changes, so one move of a slider drag is three
shows -- the example's scroller, its progress bar and the slider itself --
and the adapter painted the whole surface for each of the three: 121 paints
for a 40-move drag, around 24ms of work per move, in three pictures that
hash identical because the list is the whole surface every time. A toolkit
adapter never had the problem: `DesktopScreen` invalidates and Swing decides
when to draw. The web adapter had no toolkit to lean on and no coalescing of
its own.

**So a show is remembered, and the picture offered is the tree as it stands
when the interpreter next looks at the screen.** `ScreenPort` gained
`offerShown`: the interpreter calls it before a run, when one ends,
and `BrowserScreen` calls it inside a wait once there are no more events to
take. That is the whole rule, and it is what the spec's browser rule now
says: nothing but the timing changes, because the list is always the whole
surface. The tests that counted paints per show were asserting the timing
rather than the picture, and now assert the picture the page ends up with.

**Measured again the same way:** 40 paints for a 40-move drag at a pointer
posting every 50ms, one per move; at a real mouse's rate -- 200 moves
posting every 8ms -- 56 paints, one per event batch, at a steady 35 frames
a second, draining 24ms after the pointer stopped. The first picture after
a move arrives 10 to 22ms later, which is the wait's ten-millisecond poll
plus one whole-surface walk. The walk itself is the next thing to shrink if
it ever needs shrinking: 98KB of JSON for the two example windows.
## 37. What the timings say: the library load, and streams on the per-call path

**The goal's next move was wrong, and the measurement says so.** The boot
goal said the system object's declaration is evaluated on every boot "although the
answer is the same each time", and that caching the built object was the next
move. Temporary stopwatches around the constructor of a warm
`Interpreter.create()` (2026-10-13, macOS, JDK 25, `scripts/timing.py boot`)
put the phases at: declaration tables 0.2ms, the evaluator and its symbols 5
to 7ms, the system object and its declaration 1.0ms, the borrowed library 56
to 83ms, everything after it 0.1ms. A warm create is 75ms median, 90ms p95,
and a first call 0.6s while the JVM loads and JITs. So the whole of boot is
the borrowed library's evaluation; caching the built system object would save
about one per cent, and that sentence is deleted from the goal.

**A full `./gradlew test` builds about 16,300 interpreters**, counted with a
temporary counter across the 36 forks of one run (5m16s, 27,405 tests), so a
millisecond off create is around sixteen seconds of core time.

**The interpreter is 15x to 34x slower than a real 3.22.5 on the timing
workloads.** `scripts/timing.py speed`, one second per workload, JEBOL JVM
against `./r3-head`: function calls 848ms against 25, a counting loop 821
against 28, recursion 508 against 19, a path into a context 341 against 18,
growing a block 702 against 46, growing a string 699 against 41. Per value
walked that is roughly 20 to 25x. The wasm worker runs the same workloads at
2.2x to 3.3x the JVM, and its own boot -- the shipped page's report, in the
gate's headless Chrome -- is 471ms inside the worker against the JVM's 75ms,
about 6.3x, with the module's fetch and compile 69ms on top of the page's 598ms
total.

**The hotspot is one pattern, not many: stream pipelines on the path every
call takes.** JFR stacks from the call workload attribute about half the
samples to `java.util.stream` machinery, under two JEBOL methods:
`PendingCall`'s constructor runs `arrivingParametersOf`, which runs
`declaredParametersOf`, which filters and collects with a stream, and
`Evaluator.checkArgumentTypes` does the same per native call. Every infix
operator, every native, every set-word builds two or three stream pipelines
and their short-lived lists. The library load pays the same tax: it is 56 to
83ms of calls to natives and functions that each build the pipeline.

The rest of the profile, each with a stack and a share:

- `MapValue`'s case-insensitive lookup streams the whole key set and, per
  key, calls `AnyStringValue.text()` -- building a Java string just to
  compare it (about 5 per cent of boot samples, and `String.equals` and
  `equalsIgnoreCase` show in run profiles too).
- `AnyBlockValue.copied` copies every block through a stream; the boot copies
  the whole library this way (about 8 per cent).
- `SeriesMemory` keeps a `ConcurrentHashMap`-backed identity set and mutates
  it on every series buffer allocated, in a domain that is single-threaded by
  construction (about 3 per cent, plus its rehashing).
- Word evaluation hashes a canonical string in a `HashMap` per lookup;
  `HashMap.getNode` and `String.equals` are 7 to 17 per cent of the
  lookup-heavy workloads.

**What this makes of the two goals.** The boot work and the speed work are
one job: the same per-call overheads dominate both, so fixing the call path
moves the gate, the desktop and the browser at once. Goal 14 carries the
ranked list; this decision holds the numbers. The instrument is
`scripts/timing.py`, whose docstring says how to run it and what the figures
do and do not mean.

## 38. The per-call plumbing comes out, and the web boot was compared wrongly

**What was done, all of it removing work that was redone per call.** The
ranked actions of goal 14, in the order decision 37 measured them:

- `PendingCall` no longer filters parameters with streams on every call. It
  keeps the callee's own parameter list and builds the sequence of parameters
  this call will fill once, lazily, with a loop; `arityOf`,
  `arrivingParametersOf`, `declaredParametersOf` and their pipelines are
  gone, and with them two or three short-lived lists per operator, native and
  set-word.
- `PendingCall.argumentsInDeclaredOrder` was called up to four times per
  invocation, each time copying the argument list; `invoke` asks once, and an
  assignment asks only for its one value. `runFunction`'s three streams over
  the parameter list are three loops over the same list, and `openFrameOf`,
  which streamed the open-call stack on every function call, is a loop.
- `MapValue`'s case-insensitive match walks its keys instead of streaming
  them.
- `AnyBlockValue.copied` and `copyFront` copy with loops, and the per-boot
  copies of the whole library go through them.
- `SeriesMemory`'s outstanding set is a plain `HashSet`; the class's own
  claim is one writer at a time, and a `ConcurrentHashMap` was paying a lock
  and an entry per buffer for a promise nobody needed.
- `Context.slotOrNone` makes the `knows`-then-`slotFor` walk one pass, and
  canonical names are interned, so a word lookup is an identity compare
  rather than a character-by-character one. The C keeps one symbol per
  spelling for the process for the same reason. (Decision 68 replaces the
  interning table: binding hands a word its context's own copy of the name,
  which keeps the identity compare without a table that outlives every
  interpreter.)

**What it bought.** The seven workloads of `scripts/timing.py speed`, before
and after, the real 3.22.5 beside them unchanged: function calls 848 to about
330ms (34x to 13x), a counting loop 821 to 330 (29x to 11x), the same in a
local 764 to 330 (24x to 11x), recursion 508 to 240 (27x to 12x), a path into
a context 341 to 210 (19x to 12x), growing a block 702 to 400 (15x to 8x),
growing a string 699 to 420 (17x to 10x). The wasm worker halved on the same
workloads: calls 1838 to 888ms, a counting loop 2109 to 1028. A warm
`Interpreter.create()` went from 75 to 54ms (first 438, p95 84), and the
gate's test run from 5m16s to 4m19s.

**And a correction: the web boot was never 6.3x the JVM's.** Decision 37
compared the worker's cold interpreter start, 471ms, against the JVM's warm
create, 75ms. The comparison that means something is the JVM's first create
in a fresh process, 590ms then and 438ms now, against the worker's 459ms:
the two spend most of their time on the same one-time work, parsing the
borrowed library and running it once, and the JVM's warm 54ms is that same
work already parsed and JITted. What the worker pays on top is the module's
fetch and compile, 65ms, which is V8's business and not JEBOL's.

## 39. The library image, and what it does and does not buy

**Built: the borrowed library is parsed at build time into one image the
interpreter boots from.** `LibraryImage` (`org.jebol.domain.read`) writes and
reads the whole value tree of a library file as a compact binary, DEFLATE
-compressed with the JDK's own `Deflater`/`Inflater`; line breaks, spellings,
word kinds, the six string kinds, bitsets and maps travel exactly.
`WritingTheLibraryImage` (`org.jebol.application`) walks `src/main/resources`
at build time and writes `org/jebol/library.image` - 109 files, 222,458 bytes
- and the build runs that task before anything compiles tests against it
(`processResources` depends on it), so a library file the scanner or the
image cannot carry fails the build rather than a test. `LibrarySource` reads
it once per process into the same cache it always kept, hands out fresh
copies as decision 22 requires, and falls back to transcribing the text when
the image is absent. The text stays, for that fallback. One file is skipped
by name: `modules/unicode-utils.reb` has an unclosed `[` upstream, and a real
3.22.5 refuses it with `missing "]" at "end-of-script"`, so no interpreter
can read it and the image does not pretend to.

**Exactness is a test, not a hope.** `TheLibraryImageFromTheSourceTest`
round-trips every `.reb` resource in the library through the image and
compares the trees value by value, spelling by spelling, line break by line
break. Everything else boots through the image: the whole suite and the
browser gate.

**What it bought, measured like for like.** The JVM's first create in a fresh
process went from a 427ms median without the image to 408ms with it, and the
warm create moved by about nothing (44 to 57ms across runs either way). The
worker's interpreter start did not move at all - 464ms - because inflating
and rebuilding the values costs about what scanning them cost in wasm. The
gate's test run went from 4m19s to 3m47s, and **that is almost all from the
other half of this work**: the copier learned to duplicate bitsets and maps,
so the eight-odd files holding them (the mezz constants, `sys-ports.reb`,
`prot-mysql`-era protocols and friends) are now cached once per process and
copied per boot, where before every create re-scanned them. Two milliseconds
times 16,300 creates is the thirty seconds.

**The reading that matters for boot.** The cold start is dominated by
building the value objects and initialising the code, not by reading text, so
a pre-parsed image can only take the scan out of it - about 4 per cent.
R3's 10ms is not its boot blob doing something clever: it decompresses text,
scans it and evaluates the whole library too, as `b-init.c` and
`sys-start.reb` show. It is fast because everything else is a C data
structure with no class loading and no per-word interning. A JEBOL boot that
skipped *construction and evaluation* would need a boot image in the strong
sense - R3's delayed module loading is the nearest thing that exists - and
these numbers bound what pre-parsing alone can do.

**Decision 40 took this back out**, for the reason these measurements gave:
19ms of a cold create and nothing else measurable, against 222 KB in both
artifacts and a codec to keep. The finding above is what survives.

## 40. The library image comes back out, and the cold start is the JVM, not the scan

**Built in decision 39, measured, and reverted.** The image was exact and its
test proved it, but what it bought was 19ms of the first
`Interpreter.create()` in a fresh process - 427ms without it against 408 with,
five runs each way - and nothing else that could be measured. That is what its
mechanism predicts: a warm create copies the cached trees whether they came
from the image or from the scanner, so only the first create of a process can
gain, and in the worker inflating and rebuilding the values cost what scanning
them cost, 459 to 467ms either way. The test run's spread across identical
code is 4m02 to 4m29, which swallows any difference the image could make;
the one run of 3m47s was that spread, not the image. So 222 KB in the jar and
the module, a build step, and five hundred lines of codec went back out.
What stayed from the same batch is the part with a mechanism that shows in
warm creates: the copier learning bitsets and maps, which stopped the
eight-odd mezz files carrying them being re-scanned on every create, and the
repair of `modules/unicode-utils.reb` (the findings note has the evidence).

**The cold start, measured rather than named.** Temporary stopwatches on the
first create against the next two: the system and its symbols 121ms cold
against 8 warm, the system object 48 against 1, the library 215 against 65,
the declaration tables 23 against 0.2. That is a first-use cost spread across
every phase, and the JVM's own logging says what it is: 2,626 classes are
loaded during one create, 1,162 of them JEBOL's, and about three thousand
methods are JIT-compiled. The boot's actual work is around 75ms; the other
330ms is the JVM loading, verifying, initialising and compiling the
interpreter's whole surface. It is not dispatch - a switch over a sealed
interface is a table switch and costs nothing - it is that a cold JVM pays
per class and per method, and a boot touches nearly all of them.

## 41. A directory is an app, and a page is the same app on the web

**A directory given to the command line runs the `main.reb` inside it.** The C
has no such form: `./r3-head app/` answers `access error: cannot decode or
encode (no codec): unbound`, which JEBOL answered too, and a directory is what
an app is. The entry is `main.reb`; the app's directory is the working
directory, which the C already makes of a script file (`what-dir` inside one is
the script's own directory, and JEBOL matches); and a directory with no
`main.reb` is refused with a sentence that says so rather than that codec
error. This is a deliberate divergence - an app directory runs here and cannot
run in a real 3.22.5 - taken because running an app is what a command line is
for, and the refusal is a divergence in the right direction besides.

**The same shape on the web: a directory of REBOL is a web app.** The runner
page (`site/runner.html`, the canvas, the replayer and the worker hookup) is
fill in by the build with the app's file list and its `main.reb` as the entry;
every file is fetched into the worker's store before the entry runs. So
`./gradlew assembleSite -PsiteDir=my-app` is the whole of making one, a
directory with an `index.html` in it keeps that page instead, and the shipped
demo is the same with `examples/r3-gui` as the directory: its driver, once the
page's own script tag, is now just `examples/r3-gui/main.reb`.

## 42. The bare console runs start, and the command line grants the machine

**`jebol` with nothing on the command line runs `sys/start` like every other
run.** It used to skip start and print a banner of its own, so the box, the
home and data paths, the user context and the colours a real 3.22.5 console
shows were all missing. R3's host calls `RL_Start` before it opens the console
whether or not anything was asked, and `host-main.c` says so; now JEBOL has
one path through `runCommandLine`, and the console is what
`TheHostDecidesAfterStart` in `spec/repl.allium` opens when no script was
named.

**The plain console does not keep its sandbox.** It was built on
`Bounds.standard()`, which reaches nothing, and that is why it could not run
start at all: the first `get-env "HOME"` in `sys-start.reb` raised
`no-service` before the banner. The console is the same command line with
nothing to run first, so it takes the same grants a script does, and
`TheCommandLineGrantsEveryService` in `spec/repl.allium` now says so for both.
A person at a keyboard can already run `jebol --do "..."` or a script, so the
sandbox was not a boundary; it was an inconsistency that made `read
%README.md` answer `no-service` at the prompt. That resolves the loose end
goal 9 carried.

**The title identifies the implementation.** The banner built by start says
`REBOL/Core 3.22.5 (JEBOL port)`, or `REBOL/Bulk` in `jebol-full`. The short switches `-v` and `-V` print the
same text as `print version` and exit before start. Both the banner and
`version` keep the REBOL Technologies and Rebol Open Source Contributors
copyright lines. The source link points to JEBOL's repository.

**Build information describes the portable core.** Gradle records the Java
compiler and target, the UTC build date and the Git revision when available.
`SOURCE_DATE_EPOCH` can set that date for reproducible builds. The core has
no fixed native OS, CPU or C library. Those fields stay `none`.
`system/platform` names the running host. Embedded interpreters and the
command line read the same fields through `system/build` and `version/data`.

**The console carries QUIT through to the process.** A `quit/return 42`
typed at the prompt leaves with 42, as it does in a script or with `--do`.
Plain `quit` and the end of input both leave with zero.

## 43. JEBOL checks TLS certificates, and differs from R3 on purpose to do it

**Superseded in part by decision 65.** The trust it describes stands: the
host's authority judges the chain and `VouchedNames` the name, with the grant
and the errors as below. What went is the hook: the borrowed handshake and its
four edits, the natives `require-certificate-checks` and `check-certificates`,
and the chain judged in the order it was sent. The TLS is now the host's, and a
chain is a bag a path is built through.

**A secure connection is refused unless the host's authority trusts the chain
and the certificate names the host.** That is `spec/embed.allium`'s "Trusting
a server" section, and the R3 behaviour it replaces is finding 222. It is the
one deliberate place JEBOL answers differently from the C, because the
alternative is that every Android or iOS app built on JEBOL can be read and
rewritten by anyone on its network.

**The split.** `CertificateAuthority` is a host port: given the chain as the
server sent it, it answers the names the leaf vouches for or why it is not
trusted. `JavaCertificateAuthority` is the JVM's, over `CertPathValidator` and
the JDK's own trust store, with an injectable clock and revocation off.
Whether the names cover the host is `VouchedNames` in the domain, the same on
every host: subject alternative names only, wildcards as one whole leftmost
label with two labels after it, addresses compared as addresses.
`ZeroTrustAuthority` is what an interpreter has until the host supplies one.

**The grant.** `HostService.CERTIFICATES`, refused by `Bounds.standard()`
like every other grant, and lacking in a browser, which judges certificates
itself inside fetch. The command line and the suite grant it and use the
JDK's store.

**The hook is an edit to the vendored `prot-tls.reb`, not the CRT codec.**
The TLS goal had planned the codec, and it cannot work: the codec decodes one
certificate at a time and never sees the host, and the TLS 1.3 signature hole
is not in the codec at all. Four edits, each the smallest that closes its
hole:

- `do-TLS-open` calls `require-certificate-checks` for a client, so a script
  without the grant is refused by the open itself. Asked any later, the
  refusal would land inside the handshake, where HTTP turns it into
  `no-connect`.
- `decode-certificates` keeps the raw chain and calls `check-certificates`
  with it and `ctx/tcp-port/spec/host`, for a client only.
- `decode-certificate-verify` checks RSA-PSS at all three hashes and ECDSA at
  all three curves, and ends the handshake with `Decrypt_error` when the
  signature does not verify or the scheme is one it cannot check. Ed25519 is
  offered and has no native, so a server choosing it is refused.
- `decode-server-key-exchange` reads RFC 5246's signature algorithm and
  keeps ECDSA's answer.

`require-certificate-checks` and `check-certificates` are natives JEBOL adds
and R3 has not got, registered as extensions beside `size-text`.

**What is not done, and is in the spec as open questions:** revocation, the
repair of a chain sent out of order or missing an intermediate, and Unicode
host names.

**The fixtures** are made by `scripts/make-test-certificates.sh` and checked
in under `src/testFixtures/resources/org/jebol/tls/`. It needs OpenSSL 3.4 or later
for `-not_before`. Running it again replaces every key, which is harmless,
since the tests read only what is checked in. `LocalTlsServer` serves any of
them over TLS 1.2 or 1.3. It can also present a chain with a key that does
not belong to it, which is how the impostor tests stand in for someone in
between.

**The command line's TLS is checked against servers the tests spin up
themselves,** over the fixtures above. `TrustingAServerEndToEndTest` reads a
chain the host trusts and refuses expired, self-signed, wrong-host and untrusted
chains; `SecureConnectionsAtTheCommandLineEndToEndTest` and
`UntrustedServersAtTheCommandLineEndToEndTest` put the command line itself to a
local server it must refuse. Nothing in those checks reaches a host on the
internet.

## 44. Running out of memory is `no-memory`, raised where the work asked for it

**An `OutOfMemoryError` becomes R3's `no-memory`, an internal error worded
"not enough memory", in two places in the evaluator and nowhere else.**
`runNative` converts it beside `StackOverflowError`, so every native and
action is covered. `walkFrames` converts it as well, so the walk of a block,
which is where a function's body runs, raises it too. Both are the innermost
place the work happens, which is what lets the nearest `try` around the work
catch it. `ErrorsAreValuesNotHostExceptions` in `spec/eval.allium` now names
it.

**One mechanism rather than a sweep.** The goal asked for a sweep of
everywhere JEBOL allocates on a script's say-so. That would be hundreds of
sites, and one forgotten site is a crash on a phone. Every one of them runs
inside a native or a walk, so converting there covers the ones nobody has
text yet. TABBING's own catch is gone for that reason. `Datatype`'s stays,
because the value layer can be reached without the evaluator, through a host
building values.

**The error gives nothing back.** A series that grew keeps what it got, so a
script still holding it can meet `no-memory` again. Recovery is the script's
part: let go of the series, and the next allocation succeeds. The tests
release it and then do more work, and that is what makes them a test of
recovery rather than of reporting.

**The tests run out of memory in a child JVM, never in the test JVM.**
`RunningOutOfMemoryEndToEndTest` starts the command line with a 48 MB heap
and the serial collector, which gives up in about two seconds where G1 and
the parallel collector can take twenty. Exhausting the heap of the shared
test JVM would make whatever test ran beside it fail, which is a flake by
construction. Each case is one growth path: appending to a block, string,
binary or map, joining, rejoining, ajoin, molding, forming, copying, inserting
many times, expanding a tab, and reading a file larger than the heap. One more
case leaves the error uncaught and checks that the console reports REBOL's
error rather than Java's.

**The cases run side by side, and they found a slow map.** Each child JVM is
independent, so the class asks JUnit to run its cases concurrently; `test`
switches JUnit's parallel mode on, and every other class still runs one case
at a time because that stays the default. The class takes about fourteen
seconds. Before that it took about two hundred, and a hundred and seventy of
them were filling a map: a lookup that ignores case compared the key with
every stored key in turn, so filling a map took time in proportion to the
square of its size. `KeysAlikeApartFromCase` now indexes each stored key by
its case-folded form, and `MapKeysAlikeApartFromCaseTest` holds a hundred
thousand writes to the interpreter's five-second limit.

## 45. Three test suites, named for what they hold, each a source set

**The tasks used to be named for history rather than content.** `test` and
`check` sounded like everything and ran neither the browser nor the network
tests; `browserCheck` and `networkCheck` were separate gates; only `allTests`
ran the lot. A run of `test` came back green while the browser gate was red,
and nothing in the name said it would.

**Now there are three suites and one gate.**

| Task | Source set | What decides membership |
| --- | --- | --- |
| `unitTests` | `src/unitTest` | The test never builds an interpreter |
| `functionalTests` | `src/functionalTest` | The test builds one and runs REBOL through it; Rebol's own suite is here |
| `endToEndTests` | `src/endToEndTest` | The test drives a real interface: the command line, a real Chrome, servers the tests spin up themselves |

`allTests` runs the spec check and all three. `test` and `check` both run
`allTests`, so no task runs less than its name suggests -- which means `build`
needs Chrome and the internet too, and that is the price of the names being
true.

**A test's kind is where it lives, not an annotation on it.** Each suite is a
Gradle source set, so a new test is filed by the directory it is text in and
there is no tag to forget. An untagged class used to fall into whichever task
excluded nothing; now there is no such task. The browser and network tags went
with the gates they selected for.

**What the three share is a fourth source set, `src/testFixtures`** -- the
suite host, the corpus runner, the TLS server and its certificates, the timing
programs, and every test resource. The scripts that run those programs
(`sweep.py`, `runtime-parity.py`, `timing.py`) put `testFixtures` on their
classpath. Three programs that read the suite -- `ShowAssertion`,
`ShowFailures`, `SuiteStops` -- live with it in `functionalTest`.

**One check had to learn where the suites are.** `EveryPropertyIsActuallyRunTest`
found the test classes by asking where its own class was compiled, which after
the split would have been the unit suite alone, and the rule would have held
for a third of the tests while reporting green for all of them. It is now
handed all three directories by the build, and asserts that it was.

## 46. The assertions that need the network have a gate of their own

**Twelve of Rebol's assertions reach a host on the internet.** Ten are
`thru-cache-test.r3`, which fetches from `raw.githubusercontent.com` and reads
`httpbin.org`; two are the `import needs url!` test in `module-test.r3`, which
imports a script from `github.com`. A real 3.22.5 fails them too, so they are
already findings, but keeping them in `functionalTests` made every build depend
on those hosts -- and on whatever answers them, which on a machine behind TLS
inspection is not github at all.

**They run in `./gradlew networkTests`, from `src/networkTest`, out of
`allTests`.** `needs-the-network.txt` names them beside the vendored files;
`RebolSuiteTest` does not run the step that would fetch, and answers a verdict
saying the network gate grades it. The network gate grades the three that are
not findings and re-checks the nine that are, so a finding that starts passing
still turns a build red. `SuiteSelectionTest` fails if an entry stops naming an
assertion.

**Why not a tag or a property.** Decision 45 settled that a test's kind is
where it lives: a tag would make the same class mean different things on
different machines, and a property would hide which assertions a green build
did not run. The list is data beside the Rebol files it is about, so it moves
with them and is read by both gates.

**What the vendored suite still measures.** Everything else runs on every
build, against local servers or in-process stand-ins. The two files keep their
network assertions, unmodified, in the gate that can honestly run them.

## 47. The command line trusts the machine, and runs a script from a url

**The authorities are the machine's, not only the runtime's.**
`JavaTrustAnchors` adds the platform store to the JDK's: the keychain on macOS,
`Windows-ROOT` on Windows, and the system bundle on Linux. `--cafile` adds a
bundle of its own, read at startup and taken off before R3's argument parser
sees it. The list widens and no verdict moves: expired, self-signed, wrong-host
and unknown still end the handshake. Embedders keep the "trusts nothing"
default, because the anchor list is the host's; this is the command line's
host.

**A certificate with a GeneralizedTime validity now reads.** X.509 permits it.
The borrowed `codec-der.reb`, `codec-utc-time.reb` and `codec-crt.reb` decoded
only `UTC_TIME`, so a certificate that wrote its validity the other way lost
everything after that field and the handshake stopped at "Missing public key in
certifiate". The three files now decode both forms, and `mezz/CHANGES.md`
records the edits. That is what made github readable behind this machine's TLS inspector,
and it is why the nine github assertions came off `fails-on-rebol-too.txt`: a
real 3.22.5 still cannot read them, and JEBOL now can. Standing says so.

**A script may be given by https url.** `jebol https://.../main.reb` takes the
same path as `jebol main.reb`: the header is read, `system/script` is filled,
`NEEDS:` are imported, a module is imported as a module, and QUIT is not caught
on the way out. A url has no directory to run in and no local file to check, so
those two steps are the file's alone; `sys-start.reb` carries the branch and
`mezz/CHANGES.md` the note. A url that cannot be fetched is reported and leaves with
one, as a missing file does. `./gradlew networkTests` runs a real github
script, with its arguments, at the command line.

## 48. The window screen brings this machine's dialogs

**`--screen=window` supplies `DesktopWindows` along with the desktop screen.**
The WINDOW service has five requests -- BROWSE, REQUEST-FILE, REQUEST-DIR,
REQUEST-COLOR and REQUEST-PASSWORD -- and the command line granted every one of
them while supplying a port for none: all five were reachable and none could
succeed, from `jebol --do "browse http://example.com"` to a script asking for a
colour. The adapter has existed since 2026-08-10 and only tests and embedding
hosts could reach it, because the command line never handed it over.

**A window, and for now only a window.**
`--screen=window` is what says a run may use this machine's display; it is the
same switch that turns the JVM's headless mode off, decision 26. `--screen=web`
draws into a page and a bare run draws nothing, so both keep the refusing port
they had, and a request there is refused as the host having no screen rather
than as the service being withheld -- the grant was never the half that was
missing. `TheWindowScreenComesWithTheMachinesDialogs` in `spec/repl.allium`
says so.

**The example is `examples/choose-colour/`, and it is run by hand.**
`jebol --screen=window examples/choose-colour/` opens the machine's own colour
chooser: the script asks with `/default` for a blue, prints each colour picked,
suggests the last pick back to the chooser, and says "no colour chosen" when
the operator cancels. The mac AppleScript version in `mezz-osx-dialogs.reb` is
still not loaded, deliberately; this is what runs instead, on every platform.

**No test opens a dialog, on purpose.** A chooser left open hangs the build
until somebody clicks it, which is exactly what happened when two tests first
reached one; the test JVMs run headless for that reason. So the tests stop at
the port boundary: `ReplPortsTest` pins that the command line hands
`DesktopWindows` over with a window and a refusing port otherwise, and
`TheChooseColourExampleEndToEndTest` runs the example's real file against a
recording operator that answers with colours. The real chooser is proved by
running the example, not by the gate.

**What this leaves: the page's own dialogs.** A browser
has a colour picker, file and directory choosers and a save picker, so a page
fills four of the five needs with its own controls; the fifth, the password,
is one Rebol form everywhere, because no environment has a password dialog
worth taking -- Swing's is a generic box and a browser has none at all. The
port asks for what it needs and the environment answers with what it has,
which is what a port is for. The form stays Rebol, and the plumbing to run it
on a page is the web's to carry. That is a second adapter with a transport of
its own -- asks down the page's stream, answers posted back -- and when it
lands this decision's rule becomes "each screen brings its own dialogs": the
machine's with `--screen=window`, the page's with `--screen=web`. Until then a
page run keeps the refusal, because a port that is not built is honestly
absent.

## 49. Each screen brings its own dialogs, and a page answers its services itself

**The second half of decision 48 is reversed.** A page now has dialogs of its
own: `--screen=web` hands over `PageWindows`, and so does the shipped page.
`EachCommandLineScreenBringsItsOwnDialogs` in `spec/repl.allium` replaces
`TheWindowScreenComesWithTheMachinesDialogs`, and `EachScreenBringsItsOwnDialogs`
in `spec/screen.allium` says it for every screen.

**One round trip, two transports.** The interpreter runs in a worker, and a
worker has no elements, no clipboard and no MIDI, so every service that needs
the page is an ask: one JSON object numbered from one, answered once with
given, declined or refused (`PageAsk`, `PageAnswer`, `PageRoundTrip` in
`src/main`, tested on the JVM). In a page the worker posts the ask and awaits a
promise the shell resolves when the page posts the answer (`WorkerRoundTrip`);
on the command line the ask rides the picture's event stream and the answer is
posted to `/event` while the interpreter waits (`WebScreenServer`). The page's
half is one script, `jebol-asks.js`, served by both. Declining is none,
refusing is a catchable error naming why, and an answer to no waiting ask is
dropped.

**A picker opens inside the operator's click.** A script cannot click, and a
picker, a popup and a clipboard read each refuse to open without one, so an
ask that needs a gesture is shown behind a prompt the page draws, with a
button that does it and one that declines.

**Files picked are copied, never handed over as bytes.** REQUEST-FILE answers a
path, as a real 3.22.5 does. Each pick gets a fresh folder numbered one past
the highest already in the store -- `%/picked/1/notes.txt`, then
`%/picked/2/notes.txt` -- because the store outlives a reload and counting from
one again would overwrite yesterday's pick. On the command line the same
folders are under `picked/` in the directory the run started in, because the
default policy -- a real 3.22.5's as much as JEBOL's -- lets a script read
nothing outside its own directory, and a copy in the machine's temporary
folder was refused on the first READ. A save answers a path
the same way, and `PickedFiles`, wrapping the file port, sends the bytes out
when the file is finished with: after a one-shot WRITE, or when a port opened
on it closes. That moment is new to the core -- `FilePort.finishWriting` --
and it is the only change the file port needed. Where the browser has
`showSaveFilePicker` the bytes go to the chosen file, and elsewhere they are a
download.

**A save picker Chrome refuses is asked again while the click is live.** The
page's check that the click happened and the browser process's own can
disagree: the picker's request reaches the browser process on another channel
from the news of the click, and when it arrives first Chrome rejects it with
"User activation required" although `navigator.userActivation.isActive` is true.
Measured in headless Chrome 157, one click in a hundred was rejected on an idle
machine and one in ten on a loaded one; asked again at once, all but one of 63
went through on the second ask and that one on the third. So the page asks at
most ten times, only for a `NotAllowedError` and only while its own check still
reads true, and then hands the script the refusal.

**What the gate cannot reach, and is checked by hand.** Chrome's own save
dialog cannot be operated by WebDriver, and headless Chrome aborts it, so the
gate proves the picker opens inside the click and that an aborted picker is
none; writing to a file chosen there is checked by hand, as decision 48's
chooser is. Firefox's driver cannot hand a folder to a folder chooser, so
REQUEST-DIR's copy is proved in Chrome and Firefox proves the decline.
Firefox's clipboard read and its Web MIDI need the operator to confirm in the
browser's own chrome, which no driver reaches; the gate runs Firefox with its
testing preferences for both, which leave the API itself as it is and give
Web MIDI the test devices that echo what they are sent.

**The password and the console's line are one Rebol form.**
`org/jebol/forms/screen-form.reb`, in `optional/view`, draws a window with a
field and runs a modal handler at the front of the event handlers until Enter
or Escape; REQUEST-PASSWORD uses it wherever the screen has a display, and
INPUT uses it where the console says it is typed on the screen, which a page's
is. The screen's adapter carries what a canvas-drawn field needs: on a page a
hidden text input holds the focus while the form is open, so a phone shows
its keyboard and an input method composes into it. The port's own
`askForPassword` stays for a host with a window port and no screen.
The line form is headed by whatever was printed since the last line ended,
as a terminal shows the prompt on the line being typed, so `ask "Your name? "`
heads its form "Your name?"; the hidden input carries that heading as its
accessible name. The first try showed why: two forms in a row with the same
heading looked like one form that had ignored Enter. The runner once kept what
a script prints in a panel over the foot of the screen for the same reason; the
heading already tells two forms apart, and decision 64 sends what a site prints
to the browser's console instead.

**BROWSE answers unset, and a cancelled REQUEST-FILE/MULTI answers none.**
Both are what the C answers -- `R_UNSET` from BROWSE, `R_NONE` from a chooser
that came back empty whatever the refinements -- and JEBOL answered none and an
empty block before.

## 50. An app has one history, on every screen, and Back is an event

**A real 3.22.5 has no history, no address and no navigation event, so all of
this is JEBOL's own.** The rules are `spec/nav.allium`. One history per app,
however many windows it has, as a phone keeps. Every screen has one: a window,
the shipped page and `--screen=web`, and the phones when they come. A run with
no screen is refused as not present. Navigation is a host service of its own,
granted by the shipped page and by the command line.

**The words are `go`, `go/replace`, `go-back`, `go-forward`, `current-place`
(with `/refused`) and `unsaved-work`.** BACK and FORWARD are series actions,
and `go` is defined nowhere in Rebol's library, the 2010 GUI or the examples.
`go-back` cannot be `go/back`: a refinement cannot remove the argument `go`
takes.

**A place is data a script can write.** It is a word, a string, a number, a
logic, or a block of them nested to any depth, and `go 'survey` goes to
`[survey]`. None is not a place and is refused. The address is the place
written as data: each item as MOLD/ALL writes it, then percent-encoded, so
`[survey 3]` is `#survey%203`. MOLD/ALL, because MOLD writes `true` as a word.
Reading an address is TRANSCODE and a type check, and nothing is ever
evaluated, because anyone can write a link. A link that does not read starts
the app at its start, and `current-place/refused` says what it was. A place
the app does not know is the app's own "not found", since a server never sees
a hash.

**The limits are the strictest host's everywhere.** Safari's rate, 100 changes
the app makes in 30 seconds, and an address of at most 2,048 characters. The
length is chosen rather than measured: every target keeps far longer, and a
link is meant to survive being pasted. Going to the place already current adds
nothing, which Android calls single top.

**Back and Forward are two event types appended after `char`,** so every index
the C fixed keeps its number. They arrive on `system/ports/event`, name no
window, and carry the place in `event/data`, as a dropped file does. An app
that has never asked about its history hears none of them, because the 2010
GUI looks a handler up by the event's type, and an event type it does not know
would stop it. `sysobj.reb` carries the two words; it is JEBOL's copy of the
boot file and now differs from Rebol's there too.

**The domain decides and the screen carries out.** `History` and `Navigation`
are the domain's. A screen hands its `NavigationPort` to the domain:
`WindowHistory` for a window, where a move arrives at once, and `PageHistory`
for a page, where the browser's own `pushState`, `replaceState`, `back` and
`forward` do it and popstate reports the arrival. Each browser entry carries
its index in `history.state`, which survives a reload, so Back after a reload
still names the entry it reached.

**Unsaved work is a flag set in advance, and the host asks.** Leaving cannot
wait on the interpreter: `beforeunload` is synchronous and the interpreter is
in a worker. So the page holds the flag and asks through the browser's own
prompt, and a window asks through Swing's confirmation before the close
reaches the script. Back between two of the app's own places is never
guarded. The page's close moved from `beforeunload` to `pagehide` for the same
reason: a leave the operator cancels must not have closed every window
already. A page brought back from the back-forward cache reloads, because its
app was closed when it was hidden.

**In a window the keys a browser uses move the history too**: Alt+Left and
Alt+Right on Windows and Linux, Cmd+[, Cmd+], Cmd+Left and Cmd+Right on macOS,
and the mouse's side buttons. They still reach the app as key presses. Java
numbers the side buttons four and five on Windows and macOS and six and seven
on X11, where four and five are a sideways scroll; a sideways scroll posts
nothing anywhere, as in R3, and so neither does Shift over the wheel, which
Java on Windows and macOS cannot tell from it (finding 250, 2026-11-14). The
trackpad's swipe in a window was an open question, since Java has no public
way to hear it; decision 88's stage 4 hears it on macOS through the JDK's
own `com.apple.eawt.event`.

**The first window's title is the app's.** On a page it is the tab's title;
in a window it is the first window's title bar, which now follows its text on
SHOW where before it was read once.

**What the gate cannot reach.** The test JVMs are headless, so a real window
is checked by hand, as decision 48's chooser is: the title following, the
Back keys, and the confirmation on close.

## 51. A fetched module is checked against a digest its address was given

**Every address in `system/modules` names the `bundled:` scheme today, so this
guards the day one does not.** Rebol's path from the table to the evaluator has
no check in it: DOWNLOAD-EXTENSION reads the address, writes what came back
into the modules directory, and the next IMPORT evaluates it. A module's own
`checksum:` header is no help, because whoever changed the module changed its
header too. The rules are under "A fetched module is checked before it is
kept" in `spec/natives.allium`.

**The digest is recorded beside the address, by whoever wrote the address.**
`system/options/module-digests` is a map from the address read to the SHA-256
of what is there, declared empty in JEBOL's `sysobj.reb` so each interpreter
has its own. A map rather than a second value in `system/modules`, because
Rebol's own code reads that table as name and url, and `url? module` is how
IMPORT decides to fetch at all. Keyed by the address read rather than the name,
because a compiled extension's table entry is a directory and the file read
from it is named for the platform; each platform's file has its own digest.

**An address outside the build with no digest is refused before it is read**,
with `access/cannot-open` and the reason "no SHA-256 digest is recorded for
it". Anything that is not a binary of exactly thirty-two bytes counts as no
digest, and so does a table that is not a map: a SHA-1, a string of hex or
none could only ever disagree with a SHA-256, and saying "no digest" says why
where a mismatch would not. A `bundled:` address needs none, because its bytes
are the program that is running; a digest recorded for one is checked all the
same.

**A mismatch is Rebol's own error for a tampered file**, `access/invalid-check`,
the one IMPORT/CHECK already raises. The check is of the bytes as they arrived,
before the gzip a compiled extension is served in is undone, so a decompressor
is never handed bytes nobody vouched for. DOWNLOAD-EXTENSION catches every
failure and logs it, which would turn a refused module into "module not
found"; a mismatch and a refused network now escape that TRY.

**A host refuses fetching outright by not granting the network.** That was the
open question, and it needs no switch of its own: the read underneath is an
ordinary network read, it raises `no-service`, and that escapes too.

**A module the build carries is read from the build every time** (2026-12-22).
Until then the first IMPORT saved a copy in the modules directory, as Rebol's
does, and every later one ran the copy, so a fix to `httpd` would never have
reached anyone who had used it before, and a file named `httpd.reb` put there
ran in its place. R3 behaves that way still. A script that wants another
version of a carried module imports it by its file name.

**Two things are deliberately left alone.** A copy already in the modules
directory of a module the build does not carry is loaded as it is: it was
checked when it was fetched, and whoever can write that directory can write
anything a script will run. And an address
a script names itself, `import https://...` or a url in a `needs:` header, is
the script choosing what to run, as DO of a url is. The table is the one place
an address is chosen for the script rather than by it.

**All of it is REBOL.** The change is twenty-odd lines in `sys-load.reb`, listed
in `mezz/CHANGES.md`, and one field in `sysobj.reb`; no Java was added.

## 52. VID is the 2010 R3 GUI, carried in the build and loaded by VIEW

**Rebol 3.22 has no VID.** `view-funcs.reb` calls `layout/background` when
VIEW is given a block, and nothing in the mezzanine or the boot files defines
LAYOUT. The VID that did exist for R3 is the 2010 GUI, version 0.2.1, which
`http://www.rebol.com/r3/gui.r` served and Rebol's own LOAD-GUI fetched; its
guide is at https://www.rebol.com/r3/docs/gui/gui.html. The rules are under
"The GUI the build carries" in `spec/screen.allium`.

**It is REBOL from end to end, so it ships as REBOL.** Its styles describe
themselves in DRAW, its faces are gobs, and its events come off an event
port: all of that already worked, which is how the examples ran it through a
loader for weeks. So the file is carried as `bundled://r3-gui.reb` and no
Java was added for it. The jar grows by the file and nothing else.

**Loaded the first time VIEW is given a block, not at boot.** Seventy-four
kilobytes of REBOL at every `Interpreter.create()` would be paid by every
script and every test, and most never open a window. LOAD-GUI, the name the
guide gives the step, is back in `view-funcs.reb`: it loads the file once,
into the user context as 2010's LOAD-GUI did, and answers the GUI's VIEW.
Rebol's VIEW hands a block to it with /OPTIONS and /NO-WAIT, which is what
the guide meant by "later, this line will not be needed". A gob, an image and
a face object stay on Rebol's VIEW: the GUI's 0.2.1 VIEW accepts a face and
then does nothing with it.

**The GUI's words replace Rebol's for the script, not for the library.**
Once loaded, the script's VIEW, UNVIEW and DO-EVENTS are the GUI's, because
that is what the guide's scripts call. `system/contexts/lib` keeps Rebol's.

**The edits 3.22 needs are made in the file, not by a program that rewrites
it as it loads.** The examples' loader made eight rewrites to the loaded
block every run; each is now an edit listed in `mezz/CHANGES.md` and pinned by
`TheGuiTheBuildCarriesFromTheSourceTest`. Each was checked against what 3.22
does, to keep a rewrite from hiding a JEBOL defect: `./r3-head` refuses a
trailing set-word in an object and a set-word given to SET, its `system/view`
has no event port, and the C's SHOW has a branch for a gob alone. Making the
key edit an edit found one the loader had missed: the text face acted only on
KEY events, so arrow keys reached a field and were dropped, and only the
"nothing raised" assertions of the examples' tests had been watching.

**A layout the GUI cannot read halts, as the GUI always has.** Its FAIL-GUI
prints `** GUI ERROR:` and calls HALT, which TRY does not catch and which
ends a command-line run with status 15, as a real 3.22.5's HALT does. That is
the GUI's behaviour and is kept.

**Treated as Apache 2.** The file and its documentation state no licence.
JEBOL treats it as Apache 2, as Rebol's own source is, and NOTICE says so.

**Reverses part of decision 9.** The target is gobs on any screen rather than
markup, and the Java that read a layout block straight into HTML is deleted.

## 53. A call's frame is an array, and CONTEXT? answers whatever is running

**Every context keeps its slots in an ordered array, not a `LinkedHashMap`.**
`SlotTable` scans up to eight names in order and builds a hash index only
past that, which covers every call frame and most objects. A function works
out its frame's names and their lower-cased forms once, when it is made, and
each call gets an array already holding none in every slot, in the order the
spec writes them. Before, each call registered every argument, refinement and
local into a fresh hash map, lower-casing its name again every time.

**What it bought, measured on 2026-10-23.** `scripts/timing.py speed`, three
runs each, before and after: function calls 308-331ms to 264-278ms (about
13x a real 3.22.5 to about 11x); recursion 223-235ms before and 226-243ms
after, unchanged. A Flight Recorder profile of the calls workload had
building the frame at about 14% of the time and looking words up at about
19%; afterwards the frame is about 10% and lookups 6%. Recursion did not move
because the frame was never its cost: checking each argument's type is 13%
of it, the largest single piece, and is where the next gain is.

It did not measurably change the gate. `./gradlew allTests` read 5m22s the
morning before and 4m46s once after it, but then 5m22s and 5m21s on later
runs, while a warm `Interpreter.create()` stayed at 39-40ms median. The gate
is dominated by booting about 16,300 interpreters and by the corpus and suite
classes, none of which this touches; one run each side cannot show a change
smaller than the run-to-run spread.

Checking each argument's type once, against a bit mask, was built the same
day as the next tier and measured: recursion 226-243ms to 204-213ms, and the
gate 5m21s without it, 5m22s with it. It was dropped as complexity that
bought nothing the gate can see.

**What it did not do: words still find their slot by name.** Giving each
word its slot's position, as the C does, would change binding in every place
that uses a context, for a gain this change had to be measured against
first. It has been: the remaining frame cost is a tenth of a call.

**CONTEXT? of a word bound to a function answers the call that is running
when it is asked, not the word's function.** The C reads the call one below
CONTEXT? on the stack (`Stack_Frame(1)` in `n-data.c`). Measured: EITHER
from inside EITHER, the asking function for a word handed to it, TRY from
inside TRY, and none when nothing at all is running, as at a bare console.
JEBOL had answered the word's own function, or DO once the call had ended,
which agreed with r3 only when CONTEXT? was written directly in the body or
at the top of a script. The frame no longer records whether its call has
ended, because nothing asks. A call written as a path answers the function
it calls, not the refined copy the path makes: inside `do/next` it is the
value `:do` is.

**The suite harness now runs each step inside DO, as Rebol's runner does.**
`run-tests.r3` runs a file as `wrap load file`, and WRAP calls DO, so DO is
running under every test; func-test.r3's wish-2440 asserts
`same? :do context? p` because of it, and says so in a comment. JEBOL's
harness ran each step with nothing running, which the old CONTEXT? hid by
answering DO regardless. `SuiteGrading` runs a setup step as `do [...]` and
an assertion step's first expression through `do/next`, and `SweepRunner`
and `SuiteStops` wrap the file the same way.

**A closure's call copies every series in its body and keeps its frame.**
r3 clones a closure body with TS_CODE, every series but images and vectors,
so strings, files, tags and binaries are fresh per call; JEBOL had copied
only blocks. And a recursive closure call took over the previous call's
frame the way a function's does, so a block bound in an outer call read the
inner one. A closure's frame is now never lent to a later call. Goal 12
first proposed dropping the closure's copy altogether; scripts can see it
(`same? cl cl` is false for `cl: closure [] [[1]]`), so it stays.

**Found on the way: a malformed construct names its first item.** For
`#(k: 1)` r3's malconstruct names `k:`, not `[k: 1]`, because the C reports
the scanner-buffer slot the first item was scanned into and only overwrites
it with the block after seeing a word. And `#(none 1)` is none: a keyword
construct ignores what follows it.

## 54. The wasm compiler runs in the Gradle daemon, not a JVM of its own

**TeaVM's plugin will compile in a forked JVM and talk to it over RMI, and
this build no longer asks it to.** `outOfProcess` is now false, which is the
plugin's own default, and the heap the fork used to get through
`teavm.processMemory` is the daemon's through `org.gradle.jvmargs=-Xmx2g`.
`generateWasmGC` read 59s on a cold daemon after the change; there is no
before figure from this machine, because out of process is what stopped
working.

**What it stopped doing is worth the entry, because the error named none of
it.** `generateWasmGC` failed with

```
org.teavm.tooling.builder.BuildException: java.rmi.ConnectIOException:
  error during JRMP connection establishment; nested exception is:
  java.io.EOFException
```

The fork starts, prints its port, and the registry lookup over loopback
succeeds. The stub that lookup returns carries the endpoint RMI gives an
exported object, and that is `InetAddress.getLocalHost()` -- here
`192.168.86.90`, the machine's address on its LAN, not loopback. macOS's
application firewall holds one entry per `java` binary, this one said *block
incoming connections*, and a blocked connection is accepted and then dropped
rather than refused, which RMI reports as end of file. Reproduced outside
Gradle and outside TeaVM in twenty lines: bind a `UnicastRemoteObject` in one
JVM, look it up from another, and the first call over the stub fails the same
way.

It had worked because the firewall's entry is per path and the daemon had
been running on a Temurin 21 that was never in the list. The fork is the
daemon's own JVM, which is whatever `java` launched Gradle and not the
toolchain's 25; that `java` became a Homebrew 26, a binary the firewall had
never been asked about. So pinning the toolchain back to 25 does not prevent
this, and nothing about the build does: the next machine would meet it on
whatever JDK it happens to run Gradle with. Compiling in the daemon is what
prevents it.

**`java.rmi.server.hostname` would have fixed it and cannot be set.**
`BuildDaemon.start` assembles the fork's whole command itself -- the
classpath, `-Dteavm.daemon.incremental`, `-Xmx`, a heap dump flag -- and
takes no extra JVM arguments, so a build cannot pin the fork's RMI endpoint
to `127.0.0.1`. The alternative was `sudo socketfilterfw --unblockapp` on
every JDK the project is ever built with, on every machine. Compiling in the
daemon opens no socket at all.

## 55. The toolchain is 25 because ArchUnit reads a 26's classes as nothing

**Amended 2026-11-17 (decision 76): the toolchain is 21.** The ArchUnit ceiling
below still holds for anyone raising it.

**Amended 2026-11-14 (decision 73): the project's level is 21, the toolchain
stays 25.** ArchUnit caps the class files at 25's and puts no floor under
them, so compiling at `release 21` costs it nothing. The Foreign Function and
Memory API reason below is stale: nothing in the tree uses `java.lang.foreign`.

**ArchUnit 1.4.1 carries an ASM that stops at class file 69.** Java 25 writes
69 and Java 26 writes 70, so a test tree compiled by a 26 is a tree
`ClassFileImporter` imports as empty, and every architecture rule over it
passes having read no class. The toolchain is pinned to 25 for the Foreign
Function and Memory API as well, but this is the reason that bites a reader
who sees a newer LTS and raises the number. Decision 54 says how close the
build already came: the JDK that launches Gradle had become a Homebrew 26.

**Three of `EveryPropertyIsActuallyRunTest`'s assertions exist for this and
nothing else.** They check that the importer found classes at all, that some
of them declare a jqwik check, and that some of them are Jupiter containers --
each saying "with none of these the rule below holds vacuously". They are the
guard for the whole architecture tree rather than for their own rule, because
nothing else in the suite can tell an empty import from a clean one: both are
a green build.

**So a rule whose subject can go missing gets an assertion that it is there.**
A rule asserting a set is empty holds on a set that was never filled, and
being wrong that way is silent. A path handed in by a system property, an
annotation that has to be on the classpath to be seen, a suite's classes --
assert each is found before asserting anything about it.

## 56. Every action goes to a port's actor, through one dispatch

**A port's actor is reached from one place, and no list of verbs decides which
ones get there.** `Evaluator.runNative` asks `ActionSentToPort.answerFor`
before it calls any native's behaviour: if the first argument is a port and
the native is an action that reaches an actor, the actor answers and the
behaviour never runs. That is `T_Port` in the C, which sends every action to
`Do_Port_Action` and names only three exceptions.

**The exceptions are a question the native answers about itself**,
`NativeValue.reachesPortActor`, false by default and true for every
`ActionValue` but four. MAKE and TO build a port rather than act on one,
REFLECT reads the object a port is rather than the thing it stands for, and a
datatype test looks at a value instead of sending it anything -- which is the
C's `Do_Action` short-circuiting on action number zero, since `integer?` and
its forty-nine siblings are `REB_ACTION` values too. The two wrappers that a
call puts round a native, `AskedNative` and `RespecifiedNative`, forward the
question; the first of those is why the hand-wired dispatch is worth
replacing rather than extending, because a call with a refinement arrives
wrapped and a dispatch keyed on the class of the callee sees the wrapper.

**Fifteen verbs were wired by hand and the other forty-two were not.** The
cost was not the missing fifteen in the abstract: `prot-mysql.reb` declares
an INSERT that could never be called, `insert port x` answered `cannot-use`
-- a complaint about the datatype from a port that had the function all along
-- `find port x` answered none, and a verb the actor did not declare answered
`cannot-use` where R3 answers `no-port-action`.

**The arguments are the ones the caller gave, laid out again against the
actor's own parameters.** Three paths rebuilt the list instead of passing it
through -- COPY handed over the port alone, OPEN the port alone, WRITE the
port and the data -- so `copy/part port 10` reached the actor with PART true
and LENGTH none, and limited the copy to nothing without saying so. Laying
out is by name rather than by position: a refinement of the actor's takes its
logic from the refinement of that name at the call site, and an argument
under it takes the value the caller put under the same refinement, so an
actor declaring `/seek` before `/part` gets `read/seek/part port 5 10` right.
`Redo_Func` is where the C does this, and it searches the frame it is handed
for each refinement by name for the same reason.

**A port whose spec is not an object is now refused for every action**, not
for the five that were wired, because `Validate_Port_Value` is the first line
of `Do_Port_Action` and runs before the actor is read. So `length? p` and
`head p` raise `invalid-port` where `read p` always did.

**An address that names a port reaches the actor too**, through the same
dispatch with the port put in the first argument's place, which is `As_Port`.
Which verbs can arrive that way is settled by what each one's first argument
accepts and not by the dispatch: CREATE, DELETE, OPEN, READ, WRITE, QUERY and
RENAME declare a file, url or block beside the port, and CLOSE, OPEN?, UPDATE
and FLUSH take a port and nothing else. QUERY was the one missing, and
answered the names of the scheme's INFO fields while the protocol's own
QUERY, which `prot-http.reb` declares, was never called.

**A built-in actor declares what it serves, and that is the same answer.**
`SchemeActorNative` is now a `ServesPortActions` that answers nothing and
refuses what its scheme does not serve. Each list is the `case A_` list of
that scheme's actor in the C, which was checked against `./r3-head` verb by
verb rather than only read: a file port serves twenty-six verbs, a directory
port ten, a transport ten, an event queue nine, a checksum six, a cipher
eight, DNS six, the console nine, the clipboard six. Every scheme JEBOL
serves itself now answers what a real 3.22.5 answers for all thirty-seven
verbs, where a file port differed on eleven of them.

**Two things the verb list alone got wrong, and both come from the C's
order.** A closed socket answers `not-open` to every verb but OPEN, CLOSE,
OPEN? and UPDATE -- served or not -- because `Transport_Actor` tests the
socket before it reaches the verb, so a verb list on its own would have made
`insert closedPort 1` say `no-port-action` where R3 says `not-open`. And
`A_FIND` in `p-event.c` is a labelled case that falls straight through to
`default`, so an event queue does *not* serve FIND, however much the comment
beside it (`// add it`) suggests otherwise. Reading the switch is not enough;
the fall-through has to be read with it.

**COPY of a file port answers the file's bytes**, from where the port stands,
honouring `/part`, and leaves the port past what it answered -- which is
`read` with a limit, and is what `p-file.c`'s `A_COPY` does. It answered the
port object before. HEAD? and PAST? read the position too, where they refused
a port outright.

**What this rules out** is adding a verb to a list to make it reach an actor.
A new action reaches one by being an action; one that must not says so on
itself, beside the three that already do. A built-in scheme still keeps a
list, because the C's actor is a `switch` and that list *is* the actor's
declaration -- the equivalent of the functions an actor written in REBOL
holds, not a gate in front of the dispatch.

## 57. The construct form is decided where a value is written, not where MOLD was called

**`mold/all` wrote the positioned construct for the value it was handed and
for nothing inside it.** `mold/all next "abc"` was `#(string! "abc" 2)` and
`mold/all reduce [next "abc"]` was `["bc"]`, which loads back as a different
string standing at its head. The decision now happens in `Molder.render`, the
one place every value goes through, so a series away from its head carries its
position at any depth -- inside a block, a paren, an object, a map, or inside
another construct's own body, which is what a real 3.22.5 does:
`mold/all next reduce [next "abc" 1]` is `#(block! [#(string! "abc" 2) 1] 2)`.

**Which is where the round trip was actually broken, and the shape of the
defect is worth remembering.** /ALL exists for saving data and loading it
back, and data is nested, so writing the construct for the outermost value
only means every single value a caller tries reads back and the first block of
them does not. The sweep that found it is 96 rows -- sixteen series datatypes
at a non-head position, each alone and inside five containers -- and
sixty-five of them differed. One value at a time would have shown none of it.

**The same move fixed three more rules that were also top-level only**: a hash
is a construct even at its head, an empty tag is a construct, and a series at
its tail carries the index past its end. All four had been written once in
`moldAll` and never consulted again.

**A struct molds over lines, and names its layout by a number.** `Mold_Struct`
writes `#(struct! ` and then the spec under /ALL or `VAL_STRUCT_SPEC`'s
identity without it, then `New_Indented_Line` before each `name: value`. JEBOL
wrote the spec either way, on one line. The number is an identity and not a
hash of the spec -- two structs built from the same spec text mold with
different numbers in a real 3.22.5 -- so a test can hold that it is digits and
that the fields fall on lines, and pinning its value would be pinning an
address. The indentation is the molder's own, so a struct inside an object
indents to where it sits.

**An event molds its fields even when formed**, as a task molds its header
either way: `Mold_Event` calls `Mold_Value(mold, &val, TRUE)` and the TRUE is
not the caller's, so `form` keeps the set-word and the quote. JEBOL passed its
own `forReading` down and lost the colon.

**And forming a block puts no space after an item that ended a line.**
`Form_Block_Series` asks `*STR_LAST(mold->series) != LF` first, so
`reform ["a" newline "b"]` is `"a ^/b"`. JEBOL joined with a space always,
which put one at the start of every line after the first for any value that
molds over lines -- an event, a struct, an object, an error. It surfaced as a
leading space in a probe's own output, which is the way a delimiter bug
usually surfaces: in the tool you were using to look at something else.

## 58. R3's compiled extensions are served from inside the build, and never fetched

**R3 names fourteen compiled extensions in `system/modules` as release
addresses, and IMPORT downloads one and loads it.** A real 3.22.5 asks for
`<name>-<platform>-<arch>.rebx.gz`, writes it to the modules directory and runs
it as native code. JEBOL will not do that, at any address: a build that fetches
and runs code nobody has read is not one anyone can put in production.

**So an extension JEBOL serves is ported to Java and carried in the build.** At
boot each one goes through `load-extension/dispatch` with a Java dispatcher, as a
host's own extension does, and is stored in `system/modules` as R3's
`load-boot-exts` stores an extension whose header asks for `delay`: a block of
the header and the extension object. IMPORT's LOAD-MODULE already makes a module
from such a block on first use and puts the module in the table, so nothing in
`sys-load.reb` changes. The commands stay in the module, only the header's
exports reach `lib`, and a script that never imports it never sees it.

**The header is the extension's own, named as IMPORT names it.** R3's extension
headers carry no `Name:`; LOAD-MODULE's `/as` supplies it for a downloaded one.
The delayed entry sets the same name when it is stored, so `spec-of` answers
what it answers after R3 imports the file.

**Before import the entry is a block where R3's is a url.** That is the visible
difference and it is the point: there is no address to fetch.

**Easing is the first** (`docs/easing-port.md`). Its boot cost was within the
noise of `scripts/timing.py boot`: medians of 58.0 and 51.1 ms without it, 53.4
and 53.7 ms with it.

**Brotli comes by this route too, not as a jar of its own.** Decision
63's jar is for an extension that needs a library or should not ship in every
build. Rebol-Brotli 0.1.0 needs neither, since the Brotli port is already in
the core, so `BrotliExtension` is bundled as bzip2 and zstd are. It is also the
one case where serving the extension rather than fetching it changes what a
script can reach: the C that a real 3.22.5 downloads predates the fix for
CVE-2026-111497, and JEBOL's decoder ports the fix (`docs/brotli-port.md`,
Streaming).

**The work turned up one core defect.** `protect/hide 'm/field` hid a field of an
object and ignored a field of a module, so a module made by IMPORT kept
`lib-boot` among its words where R3's hides it. A path now hides a field of any
value that carries a context: an object, a module, a port or a task.

**Amended 2026-11-15: the nine are jars of their own, and the
core carries none.** R3's own build (`make/rebol3.nest`) puts deflate in its
base, LZMA, LZ4, LZAV, LZW, Crush and Brotli among the natives of its Bulk
product, and none of these nine anywhere: each is a native extension IMPORT
downloads. Carrying all nine in the core put 588 KB (compressed) into every
build, Android's APK included, and most of a device run's hours went on their
tests. So each is now a project under `extensions/`, built by `jebol-extension`
as SQLite is (decision 63), with one provider serving both setups because each
is pure Java. Its codec goes with it where only it uses one (Zstd, Bzip2,
Zlib-ng, Blend2D, BlurHash, Easing, MathPresso). The Brotli codec stays in the
core for `compress 'br`, and the readers the compression commands share are a
core class, `CompressionArguments`.

- **The desktop's shipped jar and the site carry all nine,** so on both a script
  imports them as before. The site compiles them into its WebAssembly. The
  shipped jar stays one file with no dependencies, so it carries their classes,
  not their jars. Their descriptors are under `META-INF/jebol/carried/` and are
  named in `META-INF/jebol/carried.txt`, which the command line reads before
  each jar's own `extension.reb`.
- **The core and Android carry none.** Without the jar, `system/modules` names
  the extension no more than it names SQLite, and IMPORT fails as it does for
  any module it cannot find.
- **Each project's tests go with it,** in a unit suite the extension plugin
  gained for them, and its fixtures go in its own `src/testFixtures`. The one
  exception is the Brotli module's reference answers, which stay in the core's
  fixtures: the one generator that writes them also writes the stream table the
  core's codec tests read.

## 59. The blend2d extension rasterises in the domain, as Blend2D does

**Decision 35 keeps rasterising out of the domain, and the blend2d extension is
the exception.** Its DRAW answers an image whose bytes a script can read, hash
and compare, and a real 3.22.5 answers Blend2D's bytes. Decision 35's bound --
interiors exact, edges within 24 of 255 -- was the plan for it too: the platform
would answer coverage and the domain would composite.

**The plan did not survive the reference.** Which pixels inside a shape Blend2D
composites one way and which the other depends on its rasteriser's cells and
bit-words, four pixels a bit, not on coverage: next to a shape's edge, three
fully covered pixels go through the variable-mask path and the rest through
the constant-mask path, and for source-in, source-out, minus and the other
operators that do not scale the source by the mask, the two disagree by one
under a global alpha. A coverage port cannot know that, so even interior
pixels would have differed.

**So Blend2D's edge builder, analytic rasteriser and fill loops are ported
too**, under `org.jebol.domain.eval.blend2d`, with its compositing, and checked
against the release's own pipeline as every codec here is. Nothing else draws
through them: the paint list, the GUI and the page keep decision 35's one
executor and the platform's toolkits. The cost decision 35 names is paid for one
extension, once, and buys the extension's own bytes everywhere, the web
included, with no platform port at all.

## 60. The mathpresso extension interprets what the JIT emits, as the Linux release emits it

**MathPresso compiles an expression to x86 machine code, and JEBOL does not
generate code.** A tree-walking evaluator of the same grammar would answer the
textbook doubles, and the release does not: its optimizer folds constants in C,
its JIT computes everything else with SSE2 instructions, and the two disagree on
`isfinite`, `abs(-0)`, `-0`, comparisons with a NaN, `%`, `min` and `max`.

**So the port evaluates the instructions the JIT would emit, on the operands it
would have.** It keeps the JIT's bookkeeping too: which operand is read only,
because that decides whether `+`, `*`, `avg`, `min` and `max` swap; and that a
variable with itself is one register, because `copysign(x, x)` and `x % x`
overwrite it. Doubles travel as their `long` bits, so NaN payloads and signs
come out as a register holds them, on the web as well.

**The JIT is the one the Linux release runs, which rounds with SSE2.** AsmJit's
cached CPU features are zeroed by a static constructor that runs after
MathPresso has read them, given the order the linker takes the two objects from
the archive. So the release never uses `roundsd`, whatever the CPU, and JEBOL
answers the SSE2 sequence's doubles. A Windows or macOS build links differently
and may round with SSE4.1. JEBOL follows the Linux build, because that is the
one that can be built and measured here (`docs/mathpresso-port.md`).

**The C library's functions are Java's, and their last bit is not a goal.**
The release calls the platform's `exp`, `sin`, `pow` and the rest, so its last
bit already differs between Linux, Windows and macOS, and Java's `Math` differs
between JVMs and CPUs. The tests compare those answers closely, never by bits,
so the build passes on every platform. Every NaN, infinity and domain error
answers glibc's exact bits, and `log2` of a power of two is exact.

## 61. What R3 names and JEBOL leaves out

**Five things R3 names are left out on purpose, and none is a goal.** Each
answers as a build without it does: `system/modules` has no entry, or the scheme
is registered and refuses to open, so `import` fails with a catchable error.

**`speak`.** Rebol-Speak 0.0.1 carries engines for Windows and macOS only, and
the JDK has no speech API, so there is no Linux behaviour to match and little a
test could check.

**`triangulate`.** Rebol-Triangulate 1.6.0.0 builds a triangle mesh from points
using Shewchuk's Triangle, which "may not be sold or included in commercial
products without a license". A port keeps its source's licence, so it cannot go
in the interpreter jar without changing that jar's Apache licence.

**The `serial` scheme.** The JDK has no serial API, so it would need calls
specific to each operating system. The scheme stays registered, and opening one
is refused as on a build with no such device.

**`osx-dialogs`.** R3 shells out to `osascript` on macOS only. JEBOL serves
`request-color`, `request-dir` and `request-file` through its own port on every
screen, which `docs/standing.md` already records, so the module has nothing
left to do.

**`miniaudio`.** Oldes/Rebol-MiniAudio 0.11.23.0 gives devices, playback, fades
and effect nodes. It was a goal until the owner dropped it on 2026-12-19: it is
a large port, and sound cannot be compared byte for byte as a codec's output
can, so there was no settled way to test it.

## 62. bzip2 answers where its C never does, and nowhere else differs

**`import 'bzip2` is libbzip2 1.1.0 in Java, octet for octet** (2026-11-06).
Every answer the C gives is checked against tables the C wrote, from a
checked-in generator. `docs/bzip2-port.md` has the detail.

**Where the C has no answer, JEBOL gives one:**

- **`write/flush` raises `"Bzip2 compression failed."`.** When a flush's output
  fits, the C loops for ever.
- **Three damaged-stream cases are data errors:** a selector error followed by
  another call, a symbol past the move table, and re-entering the mapping loops
  past their end. In the C each reads or writes past an array.
- **Garbage collection never crashes it.** The C segfaulted under `cmd_write`
  with several encoder handles and collection on. The cause was not found, and
  JEBOL's handles share no memory.

**Two checks no input reaches are kept anyway:** three checks on `unzftab` and
`cftab`, and a randomised block's run overrunning its end. They are marked
`(none)` in `extensions/bzip2/src/testFixtures/resources/bzip2/README.md`.

**Not ported, because the extension cannot reach them:** the `FILE*` API, small
mode, verbosity, a work factor other than 30, and `AssertH`.

## 63. An extension is one jar with setups, named in a descriptor

**Agreed on 2026-11-07, for SQLite first and Postgres next.** Both are
built. Decision 0 already wanted this: REBOL against a Java Postgres driver,
rather than reimplementing it.

**One jar, with a setup per platform.** The jar carries a descriptor,
`META-INF/jebol/extension.reb`, that names each setup, the provider that builds
its `Extension`, and what the setup needs: library jars for `jvm`, assets for
`web`.
- The command line and the desktop app read every descriptor on the classpath
  and take the `jvm` setup.
- The site build is given jars with `-Pextensions`, takes the `web` setup, and
  compiles it into `jebol-web.wasm`.
- The manifest's `Class-Path` is generated from the `jvm` setup's `needs`.
- JEBOL's own jar keeps its zero dependencies and names no extension.
- A `buildSrc` plugin, `jebol-extension`, builds such a jar from one
  declaration, so every extension repeats the pattern rather than copying it.

**Without the jar, a clear extension's `import` fails.** That holds for SQLite
and Postgres. PDF is a core function that needs a library, so its commands
answer none instead.

**An extension may use prebuilt libraries.** Core is one jar that relies on no
extension, so what an extension loads is its own affair. "No release binary is
run" is about where reference answers come from, not about extensions.

**SQLite: two engines behind one set of commands.**
- `jvm` runs sqlite4j (Apache-2.0): Xerial's driver with SQLite compiled to
  WebAssembly, then translated to Java bytecode by Endive. It is pure Java and
  unpacks no native library.
- `web` runs sqlite.org's own `sqlite3.wasm` in the worker, through TeaVM's JS
  interop. Both files are carried in the jar.
- The commands are written once, against a `SqliteEngine` interface.
- **Rejected, Xerial's `sqlite-jdbc`:** it unpacks a native library and can
  never run on the web.
- **Rejected, one driver calling one `sqlite3.wasm` on both platforms:** far
  too complicated for what it buys.
- **Rejected, a pure-Java database that TeaVM compiles:** none is known. H2 and
  HSQLDB rest on `java.sql`, threads and file channels.
- **Rejected, a database over HTTP** (rqlite, libSQL, CouchDB, PostgREST): it
  would work on both platforms, but it is not embedded.

**Every file goes through the host's `FilePort`.** Both engines hold the database
in memory. It is read through the port on `open`, and written back through it
after a change and on `close`, so SECURE, the grants and `what-dir` apply as they
do to any file. `:memory:` never touches the port.

**SQLite answers as Rebol-SQLite 3.46.0.0's C does,** with these differences:
- A bad handle is the C's `command-fail` string, not `invalid-handle`.
- `info` and `trace` are tested by their shape, because pointers, memory and
  nanoseconds vary from run to run.
- `sqlite-scheme.reb` is included as the extension's script.
- Both engines are pinned to the newest SQLite they share. The module keeps
  version 3.46.0.0, and only `info`'s `SQLite-version` reports the engine.

**What building SQLite settled, 2026-11-07.** `docs/sqlite-port.md` has the
detail.
- **An extension with a header waits for IMPORT.** `Extension.withHeader`
  stores it as R3 stores a `delay` extension, so its commands never reach `lib`
  and may share a native's name. Only its header's exports reach `lib`, on
  IMPORT, and the seal is checked against them. The eight bundled extensions
  take the same route, and `BundledExtension` is gone.
- **The engines sit below the drivers.** Both expose SQLite's own C API to one
  `SqliteEngine` interface: sqlite4j's WebAssembly exports called directly,
  under its JDBC layer, and `sqlite3.wasm`'s exports through a short glue
  script. The commands are then the C, call for call.
- **A site finds a web provider through `ServiceLoader`,** which TeaVM supports
  for WasmGC, not a generated class. The plugin writes
  `META-INF/services/org.jebol.application.WebExtensionProvider` and the jar's
  resource list, which TeaVM reads beside the core's. `-Pextensions` unpacks
  each jar first, because TeaVM in the daemon keeps a jar open and reads a stale
  copy when it is rebuilt under it.
- **The gate builds the web module twice:** once plain, for the core's tests,
  and once carrying every extension in `extensions/`, on which Chrome runs the
  extension's reference scripts.
- **A file is written after each change outside a transaction, and read again
  when it changed,** by size, modification time, or a write-back from another
  handle in the same JVM.
- **Both engines are SQLite 3.54.1.** sqlite.org's zip is pinned by SHA-256.

**Postgres is JVM only.** A browser cannot open a TCP socket, so reaching
Postgres from the web would need a relay someone runs, and pgjdbc does not
compile under TeaVM.
- A site build that names Postgres is refused.
- pgjdbc's `SocketFactory` is JEBOL's own, and it checks the NETWORK grant and
  SECURE before it connects.
- The tests run Postgres in a Docker container, the owner's choice on
  2026-12-19, in place of one installed on each machine: nothing is installed
  but Docker, and the database goes with the container. They run on Linux,
  Mac and Windows; on the last two Docker runs in a small Linux virtual
  machine, so the server's port is there a moment after the server is, and
  the tests wait until it answers.

**Postgres has two surfaces, settled 2026-12-19 in `spec/postgres.allium`.** No C
decides its answers, but Oldes/Rebol-Postgres, found that day, does for the
scheme: an MIT `postgres://` in REBOL that its own tests show working on
`./r3-head`.
- **The core has to be equivalent to R3; an extension does not,** the owner's
  ruling on 2026-12-19. The scheme follows Rebol-Postgres where that is useful
  and differs where it is better, and no transcript of it on `./r3-head` is
  needed.
- **The scheme is Rebol-Postgres's,** so a script written for it runs. It
  replaces this decision's first plan, a scheme like SQLite's.
- **The commands are SQLite's,** so a script moves between the two. Parameters
  are `$1`, which SQLite reads too; `?` stays free for Postgres's operators.
- **Rejected, carrying Rebol-Postgres as it is:** it checks no certificate,
  leaves a timed-out query running, and gives the commands nothing to stand on.
- **It differs where following would be unsafe or wrong:** certificates are
  checked by the host's authorities (decision 65), an unknown `sslmode` is
  refused rather than sent in the clear, and a timed-out query is cancelled.
- **The engine sits below JDBC,** on pgjdbc's `QueryExecutor`, as SQLite's sits
  below its driver. A trial of 42.7.15 against Postgres 18.7 showed it taking
  `$1` as written and giving each column's type, the server's own text, notices,
  portals, notifications and cancel. Those classes are not pgjdbc's promised
  interface, so its version is pinned and raising it is a change to test.
- pgjdbc is BSD-2-Clause, and so are the SCRAM classes inside its jar.

## 64. The command line's console is R3's, and a site prints to the browser's console

**Agreed on 2026-11-08.** The reference is
`src/testFixtures/resources/console/`: 134 cases run through `./r3-head` at a
terminal of its own and through pipes, and the same cases through the jar.

**The command line gives a script the console it was started on.** Before
this it had none, so `ask`, `input` and `ask/hide` failed and `tty?` was always
false. `CommandLineConsole` is the one reader the prompt and a script share.
- **Through pipes** a line is what one read gives, a CR kept and a final LF
  taken off, and the end of input is an empty line; a password is read a byte
  at a time to a CR.
- **At a terminal** the console does what R3's posix host does: it puts the
  terminal in `Init_Terminal`'s mode for the whole run, edits each line itself
  with a port of `host-readline.c`, and reads keys with a port of
  `Read_Key_Event`. The terminal is driven by `stty` on `/dev/tty`, with no
  dependency, and put back as it was found by a shutdown hook. Whether standard
  input is a terminal is asked once with `test -t 0`, because `tty?` asks about
  standard input alone and `Console.isTerminal` asks about output too.
- **The modes are the C's.** echo writes the conceal escapes, line goes raw and
  writes the bracketed paste escapes, error moves output to stderr. On Windows
  the three are accepted and do nothing.
- **Ctrl-C is the escape, and at a terminal it is always a byte.** The editor's
  settings turn signals off for as long as the console runs, so Ctrl-C arrives
  in order with what was typed around it. While the script runs and nothing
  reads, a daemon thread reads ahead every 40 ms: what it finds is kept for the
  next read, and a Ctrl-C raises the escape at once and drops what came before
  it, as the terminal's flush on a signal does. While CALL/WAIT runs a program
  the console lends it the terminal (`TerminalLending`): signals are on, so
  Ctrl-C reaches the program, and nothing is read ahead. Signals used to be
  switched off only for each read, so a Ctrl-C typed between `prin` and
  `input` -- ASK's prompt and its read -- was a signal, handled on a thread of
  the JVM's own, and lost the race to the Enter typed after it (2026-11-15).
  Away from a terminal a signal still escapes, through `CtrlCTrap`.
- **`request-password` reads the console when it can,** before any screen or
  window, as R3 always reads it, so `--screen=web` asks on the terminal too.

**A site sends what it prints to the browser's console,** one `console.log`
for each finished line, `console.error` while error is on, a part line held
until a line ends or the run finishes. The panel over the foot of the screen is
gone: an app owns its whole screen, and two forms are told apart by their
headings (decision 49). The page's start-up timings go to the console too.

**Rejected:** a terminal library, which would have been the jar's first
dependency; letting the terminal echo and edit, which makes every typed line end
`\r\n` where R3's ends `\r\r\n`; reading keys with the terminal in canonical
mode, which cannot read one key.

**Not copied, and why:** a password past ASCII, which R3 makes a string of one
character per byte and JEBOL, having no such string, reads as UTF-8; bytes that
are not UTF-8 typed at `ask`, which R3 fails on inside `input` and JEBOL
replaces; end of input at a terminal, which R3 waits on for ever.

## 65. TLS is the host's, and a connection is asynchronous as R3's is

**Owner's decision, 2026-11-08: `tls://` is a host port, done by each
platform's own TLS** -- JSSE on the JVM, Android's own on Android, Apple's when
goal 3 reaches it -- because the platforms differ, and an app on a phone should
treat a server as that phone's other apps do. It replaces the handshake decision
43 kept in the borrowed `prot-tls.reb`, with its four edits.

**The split.** `SecureTransport` is the port and `SecureSession` one connection
through it, shaped like `SSLEngine`: bytes from the network go in, and what to
send, what arrived for the script, the state and the reason it ended come back.
`JavaSecureTransport` is the JVM's, with the JDK's own suites, versions and
signature schemes and no client key. Trust stays two owners: the session's
trust manager hands the chain to a `ServerCheck` the domain builds, which asks
the host's `CertificateAuthority` and then `VouchedNames`, so a mistrust reaches
the script as the reason the domain names. A host that supplied none refuses a
secure connection with `no-port`; a browser supplies none, since fetch does its
own TLS. `JavaHost` does not carry it either: the web build reaches `JavaHost`
through `ThreadTasks`, and JSSE does not compile for the web. The command line's
`portsFor` and the test fixtures' standard ports add it.

**The scheme stays R3's.** `prot-tls.reb` is now JEBOL's own file, a few hundred
lines where R3's is 2,500. It keeps what a script and Rebol's protocols see: the
open with or without `conn:` (SMTP's STARTTLS and POP3's STLS upgrade a live
connection that way), `port/extra/tcp-port` and `tls-port`, the events through
R3's `dispatch-event`, the grant asked at the open, the listening server with
R3's `config` and its demo actor, `set-verbose` and `config`. Four natives carry
the bytes: `tls-client`, `tls-server`, `tls-exchange`, and `ascii-host` for
HTTP's `Host` line. A read is started only while nothing is being written,
because R3's tcp port shares `data` between a write in flight and arriving
bytes; R3's own TLS never overlapped the two either.

**Chains are bags.** `JavaCertificateAuthority` builds a path with PKIX's
`CertPathBuilder` through whatever the server sent, the leaf first, at most five
authorities deep. The builder gives one message for every failure, so the
reason is found apart from it: the leaf's dates first, then a rebuild at moments
inside the leaf's validity to find which certificate on a path is out of date,
then unknown authority. That is OpenSSL's final answer for badssl.com's expired
chains through retired roots. `src/testFixtures/resources/tls/probe/` holds the
probes and the live sweep that measured all of this, run by hand.

**Unicode hosts are the host's too.** `asciiHostName` on the network port
converts by UTS #46 without transitional processing, as browsers do, so
`faß.de` is `xn--fa-hia.de`. The JVM has none, so the command line's host
carries one: `Uts46` over tables `scripts/make-uts46-tables.py` writes from
Unicode 16.0.0, the JDK 25's version, checked against all 6,389 cases of
Unicode's `IdnaTestV2.txt`. Android has `android.icu.text.IDNA`.

**And `tcp` is asynchronous, owner's decision, 2026-11-08.** Listening was
needed for a TLS server, and measuring it showed JEBOL's tcp blocking where R3's
is not: R3 sets every socket non-blocking, OPEN on a name only looks it up and
answers `lookup`, the second OPEN connects, READ and WRITE before `connect`
raise `not-connected`, and everything arrives as an event inside WAIT. JEBOL now
does the same. `NetworkPort` starts lookups, connections and listeners and
reports back through events on threads of the host's; the domain posts each to
the `Postbox` with a step that runs on the interpreter's thread when it is
delivered, and the pause wakes so a WAIT does not sleep through it. That pause
is `WakeablePause`, installed beside the network by the command line and the
test hosts; `ThreadPause` stays `Thread.sleep`, because the browser's worker
builds on `JavaHost` and a monitor wait there stopped every page's WAIT. A WAIT
on a port with no length waits as the C does, until woken or the run's deadline.
`src/testFixtures/resources/tcp/waiting.r3` runs thirteen scenarios on
`./r3-head` against `nc`, and `WaitingOnAPortFromTheSourceTest` asserts R3's
transcript line for line.

## 66. An operator with nothing on its left takes NONE, and a block that ran one with no slot open ends in missing-arg

**Owner's decision, 2026-11-12.** An operator reached with nothing on its left
raises `no-op-arg` naming its word at the head of its series. Anywhere else it
runs with NONE on its left. If no argument slot was open when it ran -- it was
a step of its own, or a set-word's or set-path's value at the top of its block
-- the block finishes and then raises `missing-arg` with no arguments, as R3
does. `AnOperatorAtTheHeadOfItsSeriesFails`,
`AnOperatorFurtherInTakesNoneOnItsLeft` and `EvaluationConcludes` in
`spec/eval.allium`.

**Why, in the C.** `Do_Next` pushes the operator with `Push_Func(TRUE, ...)`,
which takes the cell on top of the data stack as both the left operand and
the return slot. Inside an argument that cell is the slot `Do_Args` filled
with NONE, so the answer lands where it was wanted: `1 = <> 0` is FALSE and
`f <> 0` is TRUE. With no slot open the cell belongs to whoever started the
block, so an operator that succeeds leaves the stack a cell short, and
`Do_Blk`'s balance check raises `missing-arg` once the block ends. The rest of
the block still runs first: `do [x: <> 0 print 3]` prints 3.

**Which blocks check.** Every walk that is R3's `Do_Blk` does: `do`, `if`,
`either`, `case`, `loop`, `until`, `forever`, `catch`, a paren, `compose`'s
parens, a function body and a script. `try` and `attempt` (`Try_Block`),
`all`, `any`, `do/next`, and every walk that collects each value as R3's
`Reduce_Block` does -- `reduce`, `ajoin`, `print`, `apply`, `wait` -- do not,
and answer the operator's value: `try next [5 <> 0]` is TRUE.

**This reverses the first reading of the decision**, which let the operator's
answer stand everywhere. That reading was offered without checking Rebol's own
suite, which asserts the `missing-arg` (`evaluation-test.r3`, issue 903:
`all [error? e: try [do next [1 <> 0]]  e/id = 'missing-arg]`). It is also the
reading that fits the language: a missing operand is an error everywhere else
in Rebol (`1 +` is `no-arg`), and a NONE nobody wrote should not quietly
become a value.

**What still differs, because R3 is reading a cell it does not own:**

- **The left is the caller's last argument.** `reduce/into next [5 + 1] []`
  gives `cannot-use add: block!` and `do/next [x: + 1] 'p` gives `word!`.
  JEBOL gives `none!` in both.
- **A walker that does not check is corrupted instead.** `reduce next [5 <> 0
  7]` answers `[7]` and `reduce [x: <> 0]` answers `[]`; JEBOL answers
  `[#(true) 7]` and `[#(true)]`. `print <> 0` prints the PRINT native, and
  JEBOL prints `true`.

What that corruption does depends on what the caller does next, so it cannot
be copied. `AnOperatorWithNothingOnItsLeftFromTheSourceTest` holds R3's answers
under `WithNoArgumentSlotOpen` and these under `WhereR3ReadsACellItDoesNotOwn`.

**The operator's actions do meet NONE, and what they do with it is R3's.**
`scripts/operator-none-sweep.py` asks `./r3-head` what every operator in
`boot/ops.reb` answers for `none <op> 1`, `none <op> none` and
`none <op> {a}`, and `OperatorWithNoneOnItsLeftAnswersAsR3DoesTest` holds
JEBOL to its transcript. An operator's left operand is never type-checked,
since the check in `Do_Args` is commented out. So `integer-divide` reads
whatever the cell holds as a decimal, which is 0 for NONE and 2 for `1x2`.
`modulo` hands back a left operand it cannot divide, because its return slot
is that operand's cell. The actions dispatch on the left's datatype and refuse
with `cannot-use` where that datatype has no handler.
`AnOperatorsUncheckedLeftOperandFromTheSourceTest` holds those cases.

## 67. An error's arguments are values, and an argument R3 cannot reach is the value the error is about

An error carries in `arg1` to `arg3` what R3 carries there, as values: a word,
a set-word, a datatype, the offending value. It never carries prose.
`Raised.of(EvaluationFailure, String)`, which turned any text into a word, is
gone, and `ErrorValue` refuses an any-word argument whose spelling no scanner
would read as one word (empty, or holding whitespace, a colon, a bracket or a
quote). R3 cannot make such a word, so the guard is R3's own invariant, and a
raise that slips back into prose fails in the gate rather than printing the
catalogue's template around a sentence.

Where R3 raises the same error from the same source, the arguments are read
from `./r3-head` (`scripts/error-arguments-sweep.py`; finding 241). Where the
catalogue entry takes no argument (`bad-refines`, `feature-na`, `overflow`,
`zero-divide`, `not-done`, `hidden`), none is carried.

**Where R3 cannot reach the raise** -- JEBOL's own hosts, displays and ports,
and checks the type checks before them make unreachable -- the argument is
the value the error is about, and the id is one whose template reads right
with it: a value no rule fits is `invalid-arg` naming it. `no-service`, which
the catalogue does not name and which is worded by its own sentence (decision
in `spec/natives.allium`, `AnIdOnlyJebolRaisesIsWordedByItsOwnSentence`),
keeps the sentence as its message and carries in `arg1` what was refused: the
service or the scheme as a word where a grant or a route refused it, or the
host's own reason as a string where a window or a page did. A clipboard the
host cannot reach is `read-error` or `write-error` carrying `clipboard` and the
host's reason as a string. A host's reason, a host name, or the text an http
server answered stays a string, as R3's own schemes carry it.

**The end marker is carried too.** `parse "a" [set]`, `[copy]`, `[if]`,
`[insert]`, `[change "a"]` and their kin carry R3's end marker `#(end)` in
`arg1` (finding 243). It was first carried as the keyword, on the grounds that
a new member of the sealed `Value` interface was a cost for a value no native
accepts. That was wrong: the marker is not inert once a script holds it. It
is refused as every argument, refused by every assignment, stops `mold`,
`reduce` and every evaluation of the block it sits in, and makes `do` raise
`missing-arg` (finding 245), so a keyword in its place changes what the
script does next, not only what `e/arg1` prints. `EndValue` is a value of
`end!`, outside `any-type!`, that no `make`, `to` or construction syntax
builds; it costs one case in `Molder`, which is the only exhaustive switch
over a value. The evaluator treats an end cell as the end of its block and
answers there as R3's C does, including the answers that come from its data
stack being one short (`missing-arg` from `do`, the block itself from `all`
and `any`, `none` from `try` and `case`), because those are what a script on
3.22.5 sees. `AnErrorsArgumentsAreValuesFromTheSourceTest` holds them.

## 68. No table of spellings: binding hands a word its context's own copy of the name

Decision 38 interned every canonical name in `Context.ONE_NAME_PER_SPELLING`,
so that a bound word's lookup in its context found the slot by identity. The
table was static: every interpreter in the process shared it and nothing
emptied it, so a script that made words in a loop (`to word! join "k" i`) grew
it for as long as the process lived. It is gone, and so is any table in its
place.

**What keeps the identity compare.** The only lookup that profits from it is a
bound word looking itself up in its own context, and that context already
holds a copy of the name: the key of its slot. So `bindTo(context)` hands the
new word that key (`Context.sharedCanonicalName`, one probe of that context's
own slots, not its parents'), and a word bound where it has no slot of its
own keeps its own name. `asWord` and `asSetWord` carry the name across.
`Context.canonicalise` is the spelling lower-cased with `Locale.ROOT`, and the
spelling itself where nothing changes case, so most words cost no second
string at all.

A function's call frames are built from one list of names per function, and
its body is bound to its `declaredWords` context; the two now hold the same
strings (`DefinedFunctionValue.frameNameFor`, and the frame takes
`declaredWords`' copy where a closure shares it with the function it was made
from), so a local's lookup in a running frame is still an identity compare.

**What got slower, and what paid for it.** An unbound word looked up by name
compares characters: a path selector (`o/field`), `in`, `select` on an
object, `get` of an unbound word. The path into a context paid it twice,
because `PathTargetWithFields` asked `holds` and then `ownSlotFor`; it now
probes once (`Context.ownVisibleSlotOrNone`). Measured on an idle machine,
`scripts/timing.py speed`, the median of three runs each side, ms:

| workload     | table | no table, one probe |
| ---          | ---   | ---                 |
| calls        | 374   | 369                 |
| count-global | 406   | 394                 |
| count-local  | 407   | 398                 |
| fib          | 250   | 236                 |
| lookup       | 239   | 238                 |
| series       | 515   | 454                 |
| strings      | 497   | 469                 |

`lookup` alone, five runs each: 228ms with the table, 239 without it while
the path still probed twice, 228 with one probe. A warm `Interpreter.create()`
measured 66ms median before and 59 after in the same session, which is noise
around the 54ms `docs/standing.md` records rather than a change.

**Nothing a script names outlives its interpreter.** The other static maps in
`src/main` are bounded by the classpath and the library (`LibrarySource`,
`ClasspathFiles`, `ErrorCatalogue`), and the library's cached words are
shared unbound, so each interpreter's binding gives them its own names.
`NothingAScriptNamesOutlivesItsInterpreterTest` makes a thousand words, binds
them in an object, drops the interpreter and asks that a name it made be
collected; `ABoundWordSharesItsContextsNameTest` and
`ACallFrameSharesItsBodysNamesTest` pin the identity property so the speed
cannot quietly go.

## 69. A confined script's home is inside its root, and the environment says so

Owner's decision, 2026-11-14.

`start` in the borrowed `sys-start.reb` reads home from `get-env "HOME"`, then
`USERPROFILE`, and works out `data` from it. Under `--root` the command line
handed it the machine's `HOME`. Inside the root, that path names a copy of the
machine's folders, and `start`'s `make-dir/deep data` then built that copy,
which also told the script where the machine's home is.

**The rule.** A confined script's home is the machine's home written as the
script sees it, when it lies inside the root, and the root `/` when it does
not. `system/options/path` already follows this rule
(`Repl.CommandLine.asScriptSeesIt`). The filesystem port gives the answer,
because only the port knows the root. An unconfined port answers the machine's
home, as R3 does.

**How `start` hears it.** The confined command line's environment answers
`HOME`, and `USERPROFILE` on Windows, with that home in local form.
`sys-start.reb` stays as borrowed, and `get-env "HOME"` agrees with
`system/options/home`, so the script cannot learn the machine's home that way
either. A program CALL starts runs outside the sandbox and still gets the
machine's real `HOME`. Editing `start` to prefer a home the host set was
rejected for two reasons: `get-env` would still give the machine's home away,
and an unconfined run would follow `user.home` where R3 follows `$HOME`.

What does not change: under R3's default SECURE policy home is read-and-execute
only (`sys-start.reb:224`), so `set-user/n` is refused at home in both
interpreters unless the run is given `-s`.

**How it was built.** `FilePort.findScriptPath` is the inverse of `hostPath`:
`FileSystemPort` follows every link and answers the path beneath its root, or
nothing for anywhere outside it, and a port rooted at the machine's own root
answers the path as given. The page's store and the carried files have no
machine paths, so they answer nothing and a page's home is `/`. The interpreter
asks the port when it is built, for home, `data` beside it and the start
directory, so an embedded host that confines a script gets the same answer as
the command line, and the two `system/options/home: %./` workarounds in
`SuiteHost` and `TheSafeSchemeFromTheSourceTest` are gone. The command line
wraps its environment in `ConfinedEnvironment` under `--root`: `HOME` and
`USERPROFILE` are the confined home where the machine sets them, `APPDATA` is
translated when it lies inside the root and absent when it does not, a SET-ENV
of any of them is the script's own, and `listWhatProgramsInherit` hands a
started program the machine's values.

Building it found a second leak of the same kind. The launcher written into
`system/options/boot` was told the data directory the interpreter held before
`start` ran, which was the machine's `user.home` plus `.jebol/`, so a child
started through it disagreed with its parent about data and was told a machine
path. The command line now names a data directory to its launcher only when it
was given `--data`; otherwise the child's own `start` works data out from the
environment it inherits, as its parent's did.

**Held by** `AConfinedScriptsHomeIsInsideItsRoot`,
`AConfinedCommandLineTellsStartTheConfinedHome` and
`AnUnconfinedScriptSeesTheMachinesDirectories` in `spec/embed.allium`, and
`APagesHomeIsTheRootOfItsStore` in `spec/web.allium`; tested by
`HostMachineTest.AConfinedScriptsHomeIsInsideItsRoot`,
`AConfinedCommandLineTellsStartItsHomeTest` and
`AConfinedScriptsHomeEndToEndTest`.

## 70. Values cross between interpreters by deep copy

Owner's decision, 2026-11-14.

A task's body used to cross to its child interpreter as molded text, so
anything that MOLD and LOAD do not preserve was lost on the way. R3 offers no
model to follow: `INCLUDE_TASK` is off in `rebol3.nest`, so `./r3-head` never
runs a body, and where it is on, `Launch_Task` takes a shallow `Clone_Block`
whose words stay bound to the sender's contexts. JEBOL cannot share contexts
between threads. So the receiver gets a copy that it owns:

- **Data copies, deeply.** Scalars, every series (each nested series keeps its
  position, finding 239), maps, bitsets, images, vectors, objects (as new
  objects the receiver owns), errors and tasks. A series reached twice in the
  sender is one series reached twice in the copy, and a cycle copies as a
  cycle.
- **Functions and closures copy** their spec and body, rebound as below.
  Natives and actions cross as the receiver's own of the same name.
- **What stands for something outside the interpreter is refused**: ports,
  handles, libraries, events, gobs, commands and java objects. The sender gets a
  catchable error naming the datatype, raised before anything starts. Commands
  were added while building it: a command is an extension's code reached
  through a handle, not a native in lib, so there is no receiver's own of the
  same name to hand over.
- **Binding.** A word loses the sender's context and is bound in the receiver
  as LOAD would bind it: lib, then the receiver's user context. A word bound to
  a copied object stays bound to that object's copy. A task body that works
  through MOLD and LOAD today answers the same.
- **Timing.** The copy is made on the sender's thread when DO is called. After
  that, a change in either interpreter never reaches the other.

The copier belongs to the domain, because goal 25's copied interpreter is its
second user.

**How it was built.** `Crossing` (`org.jebol.domain.eval`) works in two steps,
both on the sender's thread. `Crossing.prepare` walks the value when DO is
called, refuses what cannot cross before any interpreter is made, and notes the
contexts of the objects, modules and tasks the value reaches. `copyInto` then
copies it straight into the receiver -- `ThreadTasks` builds the child
interpreter on the sender's thread already -- because a copied object is a
child context of the receiver's user context, as an object made there would
be, and a native is looked up in the receiver's lib; neither can be known
without the receiver. The child's thread starts only after the copy is made.
Line breaks travel with each copied block's storage, and are written again on
the child's thread, because the mark a record carries is kept per thread.
`TaskPort.runBody` takes the `Crossing`, and `runsBodies` lets a port that
starts nothing -- a page's -- skip the walk, so DO there still answers the task
whatever the body holds, as R3 does.

What a script cannot build is not tested: a get-path such as `:append/only`
answers the plain action in R3 and here, so a refined native never reaches the
copier from a script, though the copier keeps the refinement if one does.

**Held by** `AValueCrossesAsACopyTheReceiverOwns`,
`DataCopiesDeeplyAndKeepsItsSharing`, `AWordIsBoundInTheReceiverAsLoadWouldBindIt`,
`FunctionsCopyAndNativesAreTheReceiversOwn` and
`WhatStandsOutsideTheInterpreterIsRefusedInTheSender` in `spec/values.allium`;
tested by `AValueCrossingToATaskIsACopyTest` and `DoOfATaskFromTheSourceTest`.

## 71. Which Rebol bugs JEBOL fixes, and which it matches

Owner's decisions, 2026-10-23, revised 2026-11-14 once
`src/testFixtures/resources/r3-bugs/probes.r3` had been run through `./r3-head` and the
jar.

**Fixed on purpose, each an entry in `docs/standing.md`:**

- **A binary search finds every byte.** R3's `Find_Str_Char` gives up on any
  byte above `0x7F`, under every refinement of FIND and in SELECT.
- **`make image!` reads a block of tuples**, which R3 refuses because
  `Create_Image` never steps past it. The block means what the C's
  `Tuples_To_RGBA` already makes it mean in APPEND and CHANGE: the fourth byte
  is transparency, stored as alpha `255 - byte`. Making it alpha, as a pixel
  and a fill read it, was rejected: it would put JEBOL's APPEND and CHANGE
  against R3's for the sake of one reading. A non-tuple in the block is
  `invalid-arg` naming that value.
- **`image-diff/part` clips at the edge**, where R3 subtracts the size twice
  and answers 0%. The suite assertion that asserts the 0% is recorded in
  `fails-on-rebol-too.txt` under a heading of its own, for lines a real 3.22.5
  passes and JEBOL fails on purpose, so the existing ratchet holds it.
- **A second OPEN raises `already-open` where it would leak, or where R3
  already refuses**: MIDI (which reconnects in R3) and the clipboard (which
  answers `expect-arg` in R3) join file, directory CREATE and crypt. checksum,
  dns, console and event answer the port, as R3 does, since a second open
  there holds nothing new. Raising on every scheme was rejected for that
  reason.
- **DETAB and ENTAB work from the position to the tail** (2026-11-14), where
  R3 passes the length from the position as where to stop and
  loses the tail of a series walked into.
- **ENTAB keeps leading spaces still pending at the end** (2026-11-14), where
  R3 writes them only when another character follows.

**Matched rather than fixed:** the authenticated ciphers. With `tag-length`
set, the 2026-10-23 measurement of GCM swallowing a message does not
reproduce. What remains is R3's shape: ChaCha20-Poly1305 takes its whole
first write as the header and ignores `aad-length`, GCM drops a header write
too short to hold the header, and CCM treats each write as a whole message.
Raising where bytes vanish was offered and declined; JEBOL matches R3,
including the three CCM shapes it got wrong, and the shapes are rules and a
finding.

**Matched too, owner's decision 2026-11-14: a false surrogate pair
resets a rejected UTF-8 decode.** `UTF8_Copy_Surrogates` retries
`Decode_Surrogate_Pair` at every byte after a reject, and the pair check only
masks bits, so six ASCII bytes of the right shape turn bytes that are not
UTF-8 into a string. Rebol's own pre-make depends on it: `u-parse.c` is not
UTF-8 and reads as a string only through this. Fixing it, so such bytes are
always binary, would leave JEBOL unable to run Rebol's build tools; decoding
every invalid byte as U+FFFD would differ from R3 on every file R3 answers as
binary. Where R3 answers a string its characters are the stored bytes with
U+FFFD for each invalid sequence, which is what its MOLD and `to binary!`
show; its `length?` and its walk over that string disagree with each other
and are not matched.

**Matched too, owner's decision 2026-11-14: DETAB counts a column for
each UTF-8 byte.** R3 stores strings as UTF-8 and `Detab_Bytes` counts stored
bytes, so `é` takes two columns. Counting characters was offered and
declined: pre-make detabs the natives' specs, and the file it writes would
change.

**What holds it.** `TheRebolBugsTranscriptFromTheSourceTest` runs
`r3-bugs/probes.r3` through JEBOL and compares it with `probes.txt`, line by
line: every line equals R3's except the deliberate ones it names, each of which
must differ from R3 and equal `probes-fixed.txt`, the same probes through an R3
built with `r3-bugs/fixes.patch`. Standing alone: `BinarySearchBoundsTest`,
`MakingAnImageFromABlockOfTuplesFromTheSourceTest`,
`ImageDiffPartClipsAtTheEdgeFromTheSourceTest`,
`AuthenticatedCipherShapesFromTheSourceTest`,
`APortsStateGatesItsVerbsFromTheSourceTest` and
`TheMidiPortFromTheSourceTest`, `DecodingAsTheCDecidesFromTheSourceTest`,
`EveryDecodeOfBytesToTextFromTheSourceTest` and
`DetabAndEntabFromTheSourceTest`. The rules are `FindingAByteInABinaryFindsEveryByte`,
`ABlockOfTuplesIsOneTupleAPixel`, `ARectanglePastTheEdgeIsClippedToIt`,
`OpeningAnOpenMidiPortIsRefused`, `TheClipboardRefusesToBeOpenedAgain`,
`CounterWithCbcMacIsOneMessageAWrite`, `AFalseSurrogatePairResetsARejectedDecode`,
`TabbingWorksFromThePositionToTheTail` and `EntabKeepsSpacesPendingAtTheEnd`;
finding 248 has the cipher shapes and finding 249 the decoder's.

## 72. DRAW refuses `effect` at SHOW, and GUI-METRIC/SET moves a window

Owner's decisions, 2026-11-14.

**No Rebol 3 paints `effect`.** 3.22 builds no DRAW at all: `host-draw.c`
and `host-effect.c` are in the tree and not in `make/rebol3.nest`, and the
`FX_*` routines the second calls are not in the tree. The 2010 builds
compiled DRAW's `effect` out. The behaviour lived in REBOL 2's View, so
painting it is a port from R2, and that is goal 16. Until then:

- **The error is `feature-na`**, "feature not available", which is what R3
  raises for something its build left out (`request-color`, a compression
  method). `dialect` naming `draw` and the block at `effect` was rejected:
  it is the C's shape for a draw block it cannot read, and says the script
  is wrong when the script is right. Rebol's suite asserts neither.
- **It is raised by SHOW**, which reads the draw blocks of what it is about
  to show on the interpreter's thread and refuses before anything is queued,
  and by painting a gob into an image. A draw block is otherwise read only
  while painting, on a toolkit's thread or between script steps, where no
  script can hear an error, and the paint-time reading keeps skipping what
  it cannot read so that a window is never taken down.
- **A gob whose content is an effect block still paints nothing and keeps
  the block**, as every R3 does. Raising there too was offered and declined.

**GUI-METRIC/SET goes past the C.** Both hosts list `restore`, `minimize`,
`maximize` and `activate` in the words `window.reb` hands them, and neither
handles them: each reaches `RXR_BAD_ARGS`, `command-fail`. Nothing in the
library calls `/set`, and the C never reads `val`. So:

- **`val` is the window gob**: `gui-metric/set 'maximize win`. A value that is
  not an open window is `invalid-arg` naming it; with no display at all the
  answer is `no-service`, as SHOW's is. A logic acting on the newest window was
  rejected, because a script may have several. It answers the window, as
  SHOW answers its argument. The twelve metrics keep
  ignoring `/set`, as the C does, and the four words without `/set` stay
  `command-fail`.
- **On the desktop** each does what its word says to the real window.
- **In a browser**, where every window is painted on one page and a page can
  neither minimise its tab nor go full screen unasked, they act on the page's
  surface: `maximize` makes the window fill the viewport, `minimize` stops it
  painting and hearing events while it stays open, `restore` puts back the
  size and offset it had, and `activate` brings it to the top with the
  keyboard. Refusing them in a browser was rejected.
- **The window says what happened.** R3's win32 host queues `minimize` when a
  window is minimised and `resize` followed by `maximize` or `restore` when it
  is maximised or restored (`host-event.c`, `WM_SIZE`). JEBOL queues the same,
  whether the script changed the window or the operator did, on the desktop
  and in a browser. Neither host queues anything for `activate`, and nor does
  JEBOL.
- **A desktop window's gob follows the window**, as `WM_SIZE` and `WM_MOVE`
  write `gob->size` and `gob->offset` in `host-event.c`. When the interpreter
  takes a desktop `resize` or `offset`, it writes the window gob's size or
  offset on its own thread; minimising writes neither. Owner's choice,
  2026-11-14: the plan assumed this already happened, and it did not.
- **A browser keeps its own stacking order.** The page paints its windows,
  and addresses events to them, bottom to top in an order `BrowserScreen`
  keeps: a window opens on top and `activate` lifts it there. The screen
  gob's pane is never reordered, as no desktop reorders it. Reordering the
  pane was offered and declined, 2026-11-14.

**What a desktop toolkit forced.** Swing reports a window's new state and its
new size as two events in no promised order, so `WindowStateReports` holds a
maximize or a restore until the resize that belongs to it arrives, and says
`resize` then the state; a resize that came just before stands for it if
none follows within half a second. Under GNOME on Wayland the compositor
ignores a program asking to un-minimise its own window, though it honours
minimising, maximising and restoring from maximised; so DesktopScreen shows a
minimised window again by hiding it and showing it, maximising it after if
asked, and says what it settled as once it has, holding back the state flips
the compositor makes on the way.

**A real window needs its own suite.** Every test JVM runs headless, and AWT
decides that once. The end-to-end tests tagged `opens-a-real-window` run in
`desktopWindowTests`, one fork with the toolkit on, part of `allTests`, and
fail rather than skip on a machine with no display. An operator un-minimising
from the dock cannot be acted out there, because the compositor refuses it to
a program; the test acts out the other three and has the script restore.

**Held by** `ShowRefusesADrawBlockThatUsesEffect`,
`AnImageOfAGobRefusesEffectToo` and `AnEffectGobPaintsNothingAndKeepsItsBlock`
in `spec/draw.allium`; `GuiMetricSetArrangesAnOpenWindow`,
`OnlyAnOpenWindowCanBeArranged`, `TheFourWordsNeedSet`,
`ABrowserArrangesAWindowOnItsPage`, `AWindowSaysWhenItsStateChanges` and
`ADesktopWindowsGobFollowsTheWindow` in `spec/screen.allium`. Standing alone:
`DrawRefusesEffectFromTheSourceTest`, `GuiMetricSetFromTheSourceTest`,
`ABrowsersWindowsArrangedOnThePageFromTheSourceTest`,
`WindowStateReportsTest`, `ArrangingAWindowEndToEndTest` and
`ArrangingAWindowOnAPageEndToEndTest`.

## 73. Android: API 33, Java 21, the one way of drawing, and a build of its own

Owner's decisions, 2026-11-14.

**Android 13 at the least (goal 19).** The app, its libraries and test APKs,
and apps packaged with jebol-devtools need API 33. We compile against and
target API 35. The original minimum, Android 15, gave us Java 21's
`SequencedCollection`. On the Pixel 4a the bundled demo failed at
`Stream.toList` and the interpreter at `SequencedSet`. D8 left those calls
and the new `List` operations in the APK. The shared core now uses the
collections API Android 13 has. See the [port notes](android-port.md) for
the checks and the changes at API 34.

**The project's level is Java 21.** The core already compiles at `release
21` for TeaVM, so the language JEBOL is written in is 21's; the project says
so, and Android's compiler reads it. The toolchain stays 25 (decision 55);
decision 76 takes it to 21.

**One way of drawing, still.** Building Android's screen from its own
widgets was considered, since Android's toolkit is close to Swing's, and set
aside: the 2010 GUI draws every widget itself in REBOL, and decision 35's
one executor and one adapter per platform holds. An Android look for the
app is to be looked at once it builds for the platform.

**An `android/` build in this repo, in Java.** Its own Gradle build, so the
root build, `allTests` and the shipped jar need no Android SDK and take no
dependency. The desktop and the web move into subprojects of their own
first (the owner's call, 2026-11-14), so the root is the core
every platform shares and Android takes it whole rather than a jar that
leaves the desktop out by name. `desktop/` holds the command line, the window,
the JVM's own machine and programs and the command line's page server, and
builds the shipped jar; `web/` holds the page and the browser's program. Each
keeps the tests of its own code, and the core's tests compile without either.
The browser's worker stood on `JavaHost` for its machine; it now stands on the
core's `PropertiesMachine`, which answers the same four things from the
system properties, makes no launcher (a page never grants programs, so none
was asked for) and refuses a process number openly where TeaVM had none to
give. The core's tests find the platform they run on as a `PlatformUnderTest`
through `ServiceLoader`: the desktop's on the JVM, and on a phone Android's.

**Android's suites match the other platforms'.** Unit, functional and
end-to-end, run on an emulator by `androidTests`, which is a gate of its own
beside `allTests`, as `networkTests` is. Installing the SDK, the emulator and
its system images is part of setting up a machine.

**The emulator is booted by the build, not by Gradle Managed Devices**
(2026-11-15). AGP 9.5's managed device called the x86_64 API
35 Google APIs image `sdkmanager` installs missing while it lay in its proper
place, used it once it was moved anywhere else, and its own download of the
same image stalled at 550 MB of 1.36 GB. So `android/emulator.sh` creates the
AVD from the installed image, boots it with no window on a port of its own
and waits for `sys.boot_completed`, and `androidTests` runs the device suites
with `connectedDebugAndroidTest` between starting and stopping it. A cold boot
under KVM takes about 19 seconds, and the first interpreter on ART about 1.2.

**The device run is split across emulators in shards** (2026-11-15). The
core's functional suite and Rebol's are 25,800 cases, nearly all
of which build an interpreter; the JVM gate spends 72 minutes of CPU on them
across twenty processes, while one instrumentation process on one emulator
took 2 hours 18 minutes. AGP's connected task runs every test on every device
it finds, so `deviceShards` runs them instead: it installs both APKs on each
emulator and starts `am instrument -r` with AndroidJUnitRunner's
`numShards`/`shardIndex` and android-junit5's runner builder on all of them at
once, reads each raw stream as it arrives, and writes `TEST-shard-i.xml` for
the archive. `emulator.sh start N` boots N read-only instances of the one AVD
on ports two apart, 1.5 GB each. `-Pemulators=N` (default 3) sets how many and
`-Pclasses=` passes the runner's class filter, for a quick device run of a few
classes.

- **Measured:** three emulators ran it in 63 minutes, every case passing. Each
  shard ran 47 to 60 minutes, since three emulators sharing the machine make
  each test slower, so three bought 2.2 times rather than 3.
- **Four do not fit beside an IDE.** Each emulator holds about 3.6 GB beyond
  what Android is given (the software GPU and the virtual machine), and four at
  2 GB, with IntelliJ and Gradle, filled the 22 GB the machine offers; the
  kernel killed Gradle's daemon.
- **Gradle Managed Devices' own sharding was not used,** for the reason above.

**What Android cannot run is named, with why.** Amended 2026-11-27 (goal
20.4c): a test a device cannot run says so with `@RunsOn` and its `because`,
and Rebol's suite withholds what `WhereRebolsSuiteEntriesRun` names for
`ANDROID`. The two text files that did this, `not-on-a-device.txt` and its
twin for Rebol's suite, are gone.
Withholding a suite test withholds every step of it, its setup included, and
a step holding several tests is judged by the tests inside it. The causes:
no programs, and at first no picture codec; the repository's own folders; a TLS
server that sends its chain out of order, which Android's BoringSSL refuses to
be; file creation times, which Android's file system does not keep; and jqwik,
whose engine reads generics through a method ART lacks. Hang guards in the
tests' interpreters are stretched ten times on the emulator
(`PlatformUnderTest.timeLimitFactor`).

**The carried library, fonts and fixtures are Java resources in the APK, not
assets** (owner's decision, 2026-11-14). The Android Gradle Plugin packages a
jar's resources into the APK and `getResourceAsStream` reads them on ART, so
`ClasspathFiles` and `LibrarySource` stay as they are and the suites' fixtures
arrive the same way; assets would need an `AssetManager` adapter for no gain.

**The gaps were closed on the JVM side, not around Android** (2026-11-14).
Measured from the class files by `AndroidApiGaps`: Java 9's
covariant `flip` on `ByteBuffer` and `CharBuffer` (now `Buffers.flip`, on a
`Buffer`), virtual threads and `Thread.Builder` (now named daemon platform
threads), the DTLS-only `NEED_UNWRAP_AGAIN`, and `ProcessHandle` (the JVM's
machine moved to `adapter.host`, Android's answers the process number its
own way). Everything left was the desktop's and the command line's, which
moved out of the core. `checkCoreForAndroid` fails the build on any new gap.
`docs/android-port.md` is the record.

**The root build takes `android/` in when it finds an SDK** (2026-11-16).
IntelliJ imports the root build, and a build nothing
includes opens as plain folders, so `settings.gradle.kts` looks for the SDK
where the Android Gradle Plugin does -- `ANDROID_HOME`, `ANDROID_SDK_ROOT`,
`sdk.dir` in `android/local.properties` -- then where Android Studio installs
it, `~/Android/Sdk` on Linux and `~/Library/Android/sdk` on macOS, and takes
the first holding a `platforms` folder. Finding one, it `includeBuild`s
`android/` and writes `android/local.properties` if it is missing, as Android
Studio would; finding none, it includes nothing and the build is exactly as
before. The two builds include each other -- `android/` takes the core with
`includeBuild("..")` -- and Gradle 9.6 accepts the pair, so the fallback of
making `android/`'s projects subprojects of the root was not needed; the gate
is still `./gradlew -p android androidTests`. Checked: with the SDK hidden
the root writes nothing and plans `allTests` task for task as it did, and
with it found it plans the same, so `allTests` depends on no Android task.
`android/build.gradle.kts` finds the SDK in the same order for the emulator
script.

- **The IDE needs JetBrains' Android plugin** to read the modules' Android
  model: IntelliJ 2026.3 no longer bundles it, and without it the sync lists
  `android.host` and `android.suites` with no source roots.
- **A Mac gets an SDK too.** `scripts/setup-machine.sh` installs it on macOS,
  with the command-line tools for the Mac's processor and the API 35 image it
  runs (`arm64-v8a` on Apple Silicon, under the Mac's own hypervisor);
  `android/emulator.sh` picks the image by `uname -m` and names the AVD after
  it. `scripts/check-android-build.sh` runs one class on one emulator on any
  machine and writes `build/android-check.txt`.

**Rejected:** a lower API level with the sequenced calls replaced; native
widgets; a Kotlin app; the Android build inside the root build unconditionally,
which would make every machine install the SDK.

## 74. R3's Bulk compressors are optional parts of the core

Owner's call, 2026-11-15.

**What R3 does.** Brotli, LZMA, LZ4, LZAV, LZW and Crush are C core code in R3
behind compile switches (`INCLUDE_BROTLI`, `INCLUDE_LZMA`, ...): its Bulk
product builds them in, its Core product leaves them out. Every method, the
base three included, is registered at boot by `Init_Compression` through the
same `Register_Compress_Method` an extension uses, so a Bulk build catalogues
`[deflate zlib gzip br crush lz4 lzav lzma lzw]` and a Core build
`[deflate zlib gzip]`. Nothing in R3's base library needs the six: compressed
scripts, SAVE, HTTP, zip, PDF and extensions use the base three, and their
optional uses ask first -- prot-http adds `br` to Accept-Encoding only when
the catalogue holds it.

**What JEBOL does.** The core is R3's Core product. Each of the six is a
project of its own under `optional/`, built by the `jebol-optional` convention
plugin, holding its codec, its tests, its fixtures and an `OptionalCompression`
provider named in `META-INF/services`. `OptionalCompressions` finds the
providers once per process through `ServiceLoader`, which the JVM, ART and
TeaVM all support, and each interpreter registers what it finds in R3's
order, whatever the classpath order. `CompressionMethods` holds two layers:
the optional methods found at boot, and extensions' registrations over them,
so an extension that registers `br` and is restored brings the optional one
back. What a method's decoder answers for data it cannot read -- its
`bad-press` code, Crush's length field, LZ4's and LZAV's sizing by their own
decoder -- lives in its `CompressionMethod`, not in the natives.

**Absent answers `invalid-arg`, naming the method, to both COMPRESS and
DECOMPRESS.** Settled from a build, not from reading: R3's Core product built
from the checkout (`scripts/build-r3.sh core r3-core`) answers exactly that,
as `u-compress.c`'s `Trap1(RE_INVALID_ARG, method)` reads, though Rebol's own
`compress-test.r3` expects `feature-na` there (rebol-findings 252). An LZMA
movie or zip entry raises the same through the SWF and ZIP codecs (253).

**How an optional part differs from an extension (decision 58).** An
extension is imported: it has a descriptor, a module, commands, and it is in
the catalogue only once a script asks for it. An optional part is never
imported and has no descriptor; on the classpath its method is simply there
from boot, as in a Bulk build, and off it the method is unknown, as in a Core
build. Both are carried the same way: the shipped jar merges the six as it
merges the nine extensions, with one services file merged from theirs, and
the site puts them on TeaVM's classpath. The core and Android carry none.

**Rebol's suite runs both ways.** The core's run takes the branch a Core
build takes; `needs-an-optional-part.txt` names the assertions that need one
of the six (by file, group, test or single assertion), the core expects none
of them, and each optional project grades its own with the method present,
so every one is still checked against R3 somewhere. `codecs-test.r3` is split
in place so an LZMA load stops only its own test (`edited-here.txt`).

**Why.** None of the six is needed to run REBOL, and two of them are large:
Brotli carries its 122,784-byte static dictionary and the three tables that
index it, about 190 KB of the jar, and
its levels 10 and 11 were the slowest thing the device suite ran, 25 of its
165 emulator-minutes. Android's APK and the core jar every platform carries
lose them; a build that wants them puts the jar on the classpath.

**Rejected:** answering `feature-na`, as Rebol's test expects, when no build
of R3 does; making the six extensions, which a script would have to import
where R3's Bulk product answers them from boot; and leaving them in the core,
which is what a Bulk product is and not what every platform should carry.

## 75. The Android app: one surface, the life Android gives it, and parity painted ahead

Owner's decisions, 2026-11-16, before the app was built; the rest settled
building it.

**A phone is a page, not a desktop.** Every window is painted on the one view
the app owns, so the page's one-surface screen moved into the core as
`org.jebol.application.OneSurfaceScreen`, with the page's in-memory files as
`MemoryFiles`. It takes its `NavigationPort` rather than building the page's:
the page passes `PageHistory` through `PageScreen.showTo`, Android its own
`AndroidHistory`. Its `Viewer` keeps only what any one-surface platform does;
the page's `PageViewer` adds the history calls and the cursor message. A
viewer answers its own dpi -- the page CSS's 96, Android 160 times the
density -- and sizes on Android are dp, the view's pixels divided by the
density, rounded down so a window never reaches past the view. The view sits
inside the system bars, which an app targeting API 35 is otherwise drawn
under, and has no action bar: an app owns its whole screen (decision 64).

**A rotation is a resize.** The activity declares the configuration changes a
turn brings, so it is kept; the view's new size is measured into the screen,
a maximised window refits as on a resized page, and the script hears
`resize`.

**The background is `minimize`, coming back is `restore`.** `onStop` asks the
screen to hide its surface and `onStart` to show it again, each taken on the
interpreter's thread as every report is: hiding minimizes every window not
already minimized, showing restores exactly those, so a window the script had
minimized stays so and a maximized one comes back maximized with no resize.
The view stops painting in between, and the keyboard is lowered.

**A process Android ends resumes at its place.** The script hears nothing --
there is nothing left to hear it with -- but the current place's address is
saved whenever Android asks, and a relaunch starts the history there, as a
reloaded page starts at its address. Only the place is kept, at index 0: the
places behind it went with the process, so Back from there leaves the app.

**Back is the history's.** The activity takes Back, through
`OnBackInvokedCallback` at `PRIORITY_DEFAULT`, only while the history has a
place behind the current one or unsaved work is flagged; otherwise Android's
own Back leaves. Taken, it moves the history -- `AndroidHistory` follows the
operator and the script hears `back` -- and at the first place with unsaved
work it asks with the app's own dialog, Cancel staying.

**Printing is logcat.** One line per finished line under the tag `jebol`, at
info, or error for error output; a part line is held until it ends. Whether
printing also shows on the screen is decision 77's.

**A debug build runs the script it is given.** The launch intent's `script`
extra replaces the carried app, so an end-to-end test starts the app on its
own few lines; a release build ignores it. The carried app is
`examples/r3-gui`, as Java resources under `jebol-app/` with an `app.json`
written as `assembleSite` writes one, copied into `MemoryFiles` and run from
`/`.

**Parity is checked against Java2D's pictures painted ahead.** The two
renderers cannot paint in one process on a device, so the four shape scenes'
Java2D pictures are checked in (`src/testFixtures/resources/parity/`, width,
height and RGBA), a desktop test keeps them current, and the device compares
its own against them within decision 35's bound. The text scenes are judged by
where the ink falls, since hinting differs by platform.

**The examples are proved on a tablet.** Both windows fit a Pixel Tablet's
1280 by 800 dp -- laid out, sliders is 330x399 at 20x20 and the survey
465x431.5 at 620x20 -- so every device suite runs on that AVD; fitting a
phone's screen is decision 79's. The default is two emulators: three left under
2 GB free beside IntelliJ, the condition that ran the machine out of memory
on 2026-11-15.

**The end-to-end suite drives the app from outside.** A self-instrumenting
`com.android.test` APK, since one that instruments the app runs in its process
and is ended with it; UI Automator taps and drags in the view's own
coordinates, and the tests read what the script printed from logcat.

**Speed is the owner's judgement on their own phone.** `AndroidTimingsTest`
measures cold start to the first picture, tap to repaint, and frame times
while the slider is dragged; `scripts/android-on-my-phone.sh` runs it on a
phone over USB and leaves the app installed to be used by hand.

**QUIT leaves the app** (added 2026-11-17, found on the owner's phone). The
app had treated every end but a value as an error. So a script's QUIT left
its last picture on screen with no interpreter behind it, and logged
`#(unset)` as an error. Now:
- QUIT finishes the activity, as it ends the command line's process. An
  app has no exit code to give what QUIT carries.
- A script that runs to its end leaves its windows showing.
- The app ending its own interpreter is not logged as an error.

`spec/android.allium`'s "How a script ends" holds the three rules, and
`AScriptInTheAppEndToEndTest` drives the first two.

**A debug build restarts in place** (added 2026-11-18, the owner's request
on watching the suite relaunch the app for every test). An intent that
carries the extra `restart` reaches the running activity's `onNewIntent`.
The test sends the launcher intent with `FLAG_ACTIVITY_SINGLE_TOP`. The
activity then:
- cancels the interpreter, and cancels again every 100 ms until its thread
  ends. A restart can come while the last interpreter is still booting, when
  there is no session to cancel yet, and `Interpreter.run` clears a cancel
  that arrives before it starts;
- drops the session, so the history, Back and the unsaved-work flag go with
  it, and dismisses its dialog and lowers the keyboard;
- clears the view, logs `restarted <n>` under `jebol`, and runs the script
  in a fresh interpreter;
- calls `setIntent`, so a process Android ends comes back running the
  restart's script and not the first launch's.

The manifest keeps the default launch mode. A release build ignores the
extra, and a launcher tap delivers no new intent to a running app.

`TheApp.runningScript` restarts whenever the app is in front and launches
cold when it is not. So the suite launches the app once and again only after
a test leaves it, not once a class as the goal first proposed. The restart
leaves nothing of the last script, and
`ARestartInPlaceLeavesNothingBehindEndToEndTest` proves that. The GUI is
not shared between interpreters: each restart of the examples loads `r3-gui`
again, about 1.7 s on the emulator. Sharing it would let one test's widgets
reach the next, which is exactly what the restart is meant to rule out. Only
`TheAppOpensEndToEndTest`, `AndroidTimingsTest` and the restart-while-booting
test launch cold on purpose.

**Rejected:** Android's own widgets (decision 73); recreating the activity
on a turn, which would restart the script; keeping the places behind the
saved one, which would need the whole history in the saved state for a case
Android rarely reaches; and a `com.android.test` APK in the app's process.

## 76. Every JVM the build uses is 21, and AGP is the IDE's newest

Owner's decisions, 2026-11-17. Decision 78 changes it: the
desktop and the shipped jar move to 25 for FFM, and the core and Android
stay at 21.

**One Java, 21, for everything the build runs.** The toolchain that compiles
every source set, the launcher every test runs on (already 21), the launcher
for `checkCoreForAndroid`, and Gradle's own daemon, which
`gradle/gradle-daemon-jvm.properties` and
`android/gradle/gradle-daemon-jvm.properties` pin to 21 (written by
`./gradlew updateDaemonJvm --jvm-version=21`), so the JDK on the PATH no
longer decides it. The IDE's Gradle JVM and project SDK are 21 too. Decision
73 had made 21 the project's level and kept a 25 toolchain only to write it;
a second JDK on every machine bought nothing.

**What was checked before the switch.** The five TLS probes in
`src/testFixtures/resources/tls/probe/` -- the JDK's TLS defaults with and
without the legacy algorithms disabled, `CertPathBuilder`'s reasons, JSSE's
chain order and the resolver's loading -- give the same answers on 21.0.13
as their transcripts record from 25.0.4, apart from the version line, so the
transcripts stand.

**`AndroidApiGaps` reads class files itself.** It used `java.lang.classfile`,
final only in Java 24, so on 21 it no longer compiled and the first Android
gate after the switch failed at `checkCoreForAndroid`. It now walks the
constant pool, fields and methods with a reader of its own, about a hundred
lines and no dependency. Its report on the core jar and on the shipped jar
(90 missing classes, 4 missing members) is identical, line for line, to the
old checker's run on 25.

**What stays 25.** `LaunchingOnAJavaTooOldEndToEndTest` launches the shipped
jar on 21 and on 25, because a user may run either: that is the product's
reach, not a JVM the build uses. Its 17 checks the refusal.

**AGP is 9.3.0, the newest the IDE's Android plugin reads.** IntelliJ
2026.3's Android plugin (263.7307.200) refuses to sync AGP 9.5.1 ("Latest
supported version is AGP 9.3.0"), and the Marketplace has nothing newer, so
`android/build.gradle.kts` dropped to 9.3.0 rather than leave the IDE unable
to read the Android modules. Raise it when the plugin does.

**Rejected:** keeping 25 as the toolchain with 21 everywhere else, which is
where the build stood and what made two JDKs necessary; keeping AGP 9.5.1
and an IDE that cannot see `android/`.

## 77. Android's ports

Owner's decisions, from 2026-11-17. Each open question about Android's ports
is answered here as the owner answered it.

**What a script prints goes to the console alone: on Android, logcat.**
Nothing printed shows on the app's screen. A developer reads the console,
and an app owns its whole screen (decision 64). A script that wants text on
its screen draws it. The owner may come back to this when layout across
every platform is taken up, as Flutter does layout; until then nothing
here plans for a console view.

**GIF works on Android as on the desktop: every frame decodes, and a picture
saves as GIF.** Android gives no frame-by-frame GIF decoding, since
`ImageDecoder` hands an animated GIF back as a drawable, and it has no GIF
encoder at all. So JEBOL has a GIF codec of its own (in `optional/image-codecs`
since decision 99), written from the
GIF89a specification. Refusing a later frame, or refusing to save, would have
been a difference from the desktop that a script cannot detect in advance.
The desktop takes the same codec for GIF, so one quantiser decides a picture
of more than 256 colours everywhere, where ImageIO's own decided it before.

**Host names go through the platform's own IDNA.** On Android that is
`android.icu.text.IDNA`, as the phone's other apps use it. `Uts46`, JEBOL's
own UTS #46 with its 55 KB of tables, becomes the desktop's alone and leaves
the core. IDNA becomes a port that `JavaSocket` is handed, the same split
decision 65 made for TLS: each platform's own, behind a port the domain
names. Where ICU answers a case differently from `Uts46`,
`docs/android-port.md` lists the case with both answers.

**The environment answers what a standard configuration would, wrapped to the
app's own places.** An Android app's process environment is the system's
plumbing (`PATH`, `ANDROID_DATA`, `BOOTCLASSPATH`), which means nothing to a
script and describes the device. So it is never shown. `AndroidEnvironment`,
the app's `EnvironmentPort`, answers the variables a script on a desktop
would expect, with values that mean the app's own places:
- `HOME` is the root `/`, by decision 69's rule;
- `TMPDIR` is a folder in the app's cache;
- `LANG` is the device's locale.

A script's `set-env` is its own.

**The APK's files are read in place, beneath the app's storage.** This is how
Android expects an app to treat what it ships: the APK is read-only, and an
app's data goes in `Context.getFilesDir()`. A layered `FilePort` in the core
lays the writable store over the carried files. A read finds the script's
own file first, a write always lands in the store, and a directory lists
both. Copying the APK's files into storage on the first run was rejected:
after an update the old copies stay unless versions are tracked and copied
again.

**Plain http is refused in the port where Android's policy refuses it.**
Since API 28 Android allows no cleartext traffic unless the app's manifest
says so. Its own HTTP stacks enforce that, but a raw socket is not checked,
and JEBOL's `http://` runs over a raw socket. So the network port answers
whether a host may be reached in the clear. Android's answer is
`NetworkSecurityPolicy.isCleartextTrafficPermitted(host)`, and the http
scheme asks before it opens, so a script gets a REBOL error that names the
policy. Letting `http://` through as the desktop does was rejected: it
would quietly break the rule every other app on the phone keeps. A raw
`tcp://` is not HTTP, and is not asked.

**A release app trusts the system's certificate authorities alone; a debug
build adds the user's.** This is Android's own default for apps since API
24. The debug build's `<debug-overrides>` lets a developer watch the app's
HTTPS through a proxy of their own, with its root installed on the phone,
and a shipped app keeps the strict default. The desktop's `--cafile` has no
Android equivalent.

**A GIF's frame is composed by the disposal methods, on every platform** (the
owner, 2026-11-18). `JavaImage` built frame N by drawing every earlier frame
over the last and ignored each frame's disposal method, so a frame that
restores the background or the previous picture came out as no viewer shows
it. JEBOL's codec follows GIF89a's four methods, and the desktop decodes
GIF with it too: a frame that disposes by 2 or 3 now answers differently on
the desktop, and correctly. Matching `JavaImage` was rejected, as it would
carry a known wrong answer onto a second platform.

**A picture of more than 256 colours is quantised by median cut with
Floyd-Steinberg dithering** (the owner, 2026-11-18). The owner chose it on
the phone from sheets `scripts/GifQuantiserComparison.java` draws: a
photograph, a hue sweep and soft shading, each through ImageIO's own,
octree and median cut, with and without dithering. Undithered palettes
banded every gradient; median cut fits its palette to the picture's own
colours where an octree divides a fixed cube.

**USER and LOGNAME are the app's identifier** (the owner, 2026-11-18), the
`applicationId` the app was built with, so a script can tell which app it
runs in, and nothing about the device or its user is told.

**TMPDIR is `/tmp` in the store, emptied as the app starts.** The goal asked
for a folder in the app's cache. The cache sits outside the store, which is
the script's whole world, so a path there would name a place the script
cannot reach. A folder in the store that the app empties at each start is
what a temporary folder promises, and the script can use it.

**The app's bounds hold a memory ceiling.** The evaluator already turns an
`OutOfMemoryError` on its own thread into REBOL's `no-memory`. On Android the
danger is another thread meeting the full heap first, since Android ends the
process on any uncaught one. So `Bounds` gains a ceiling below the heap: every
so many steps the evaluator compares the heap in use with it, collects once
when it is over, and raises `no-memory` when it is still over. The desktop's
bounds hold none and behave as before.

**Plain http is asked in `TcpPort`, not in `prot-http.reb`.** The http scheme
opens a `tcp://` port whose parent is the http port, before it opens it. The
tcp scheme's open asks the network port whether the host may be reached in
the clear only when that parent's scheme is `http`, so Rebol's file is not
edited and a `tcp://` a script opens itself is never asked. A refusal is R3's
own `access no-connect`, with Android's policy as its reason.

## 78. The camera, location and notifications are ports on every platform

Owner's decisions, 2026-11-18.

**Every platform, not Android alone.** Each of the three -- notifications,
location and the camera, in that order -- is a feature of the
web, of the desktop on Linux, macOS and Windows, and of Android, and of iOS
when goal 3 arrives. The goal had planned one extension jar each, led by
Android.

**A port scheme in the core: `camera://`, `location://` and
`notification://`.** Each is a `HostPorts` port that every platform answers
with an adapter of its own, behind a `HostService` grant, as the clipboard
is. Rebol has nothing for any of the three -- its C, its mezz and its suite
were searched on 2026-11-18 -- so the REBOL is JEBOL's own, written in
`spec/` before any code.

**The desktop reaches each operating system through the Foreign Function and
Memory API, and so needs Java 25.** The JDK has none of the three, and FFM is
final only from Java 22, so `desktop/` compiles at 25, the LTS, and the
shipped jar requires 25 to run. The core stays at 21, Android's level. Nothing
is compiled in C, and no native binary is shipped or fetched. This changes
decision 76: the build uses 21 for the core and Android and 25 for the
desktop, and `LaunchingOnAJavaTooOldEndToEndTest` moves its line from 21 to
25.

**The camera gives stills and a frame stream.** `read camera://` is one
`image!`; an opened port delivers frames as events, which a script draws in a
gob for a live preview. Recording video is out.

**The command line keeps what each system gives an unpackaged program.**
On Linux that is notifications and the camera; on Windows, location behind
the desktop-apps switch. Where a system serves only an app it can name,
`java -jar` refuses with `no-service` and says a packaged app is needed.

**Location comes coarse and fine,** in a scheme whose form leaves room for
both and for what follows (decision 83).

**One kind of notification, for now.** Android has several flavours (heads-up,
ongoing, progress, messaging, big picture, actions, groups). JEBOL does the
plain one alone: a title and a body, on one channel, with a click and a
dismissal heard. The other platforms match that and nothing more.

**JEBOL provides a packager, not an app.** Each operating system gives the
three only to an app it can name: a bundle identifier with usage strings on
macOS, a Start-menu shortcut carrying an AppUserModelID on Windows, a desktop
ID on Linux. So someone writing REBOL packages a directory of it as an app of
their own, for the web, Android, Linux, macOS and Windows. The app's name,
identity, icons and the services it uses are declared once. The packager is
widened from Android alone, and the move to Java 25 is its first step. JEBOL
builds an example app with it to prove it works, and ships no app of its own.

**Each platform follows the convention other frameworks use.** On Windows
the developer declares the app's ID once. The packager's installer sets it on
the Start-menu shortcut, as Electron's installers do, and the app declares the
same ID when it starts. A portable app, run without installing, registers its
ID in the registry on first start, as the Windows App SDK and Firefox do, and
this is in the packager rather than later. A bare `java -jar` never
registers. On Android the example app is signed with the debug key. A developer's release
build is signed with their own key, through `android-signing.properties` with
Gradle's four field names, or the `JEBOL_ANDROID_*` variables in CI, kept out
of version control as Flutter's `key.properties` is, and the packager makes an
app bundle for the Play Store as well as an APK.
Store registration and signing with the store stay the developer's own.

**The example app on macOS is signed ad hoc,** which is enough to prove the
packager on the owner's Mac. Signing with a Developer ID and notarising, so
an app can go to anyone, is left to a later goal.

**macOS and Windows are checked by scripts the owner runs** on the owner's
own machines, which paste their results back. The build gains nothing for either,
because jpackage only builds for the system it runs on.

**Rejected:** an extension jar each, since a feature every platform carries
belongs in the ports the core names; a C shim built from source for each
operating system through JNI, which needs a C toolchain on every build
machine; calling system tools such as `gdbus` or `ffmpeg`, which ties a
script's reach to what a machine happens to have installed; a multi-release
jar that keeps 21 users running with the three answering not-present, which
needs both JDKs in the build again; stills only; recording; a JEBOL app of
its own for each desktop; a Windows virtual machine or a CI runner, which
would add to the build.

**The app declares itself in `app.reb`, at the top of its directory** (owner,
2026-11-21). Most of what one platform needs, every platform needs, so it is
said once, in REBOL: the point of the language is that data, its types and
its structure are not split. The file is a block the packager loads and never
evaluates, read by JEBOL's own `load` through the core the build includes, so
there is no second parser. A value's type is part of its meaning:

```rebol
title:     "Notes"
id:        com.example.notes
version:   1.2.3
build:     7
icon:      %icon.png
summary:   "Quick notes that sync nowhere"
publisher: "Example Ltd"
contact:   dev@example.com
website:   https://example.com/notes
category:  productivity
colour:    0.120.215
uses: [
    notifications "Notes reminds you of a note at the time you set"
    camera        "Notes attaches a photo to a note"
]
```

- `title`, `id` (a word of two or more dotted parts), `version` (a tuple),
  `build`, `icon`, `summary`, `publisher` and `contact` are required, each
  because some platform refuses without it: a `.deb` needs a Description
  and a Maintainer, built from `publisher` and `contact`; Android and macOS
  need a number that only goes up.
- `version` and `build` are two fields, as Flutter keeps a name and a build
  number. Flutter's `1.2.3+7` is not one value in REBOL (`invalid "tuple"`),
  and deriving the build from the version breaks at 1.100.0.
- `category` is one word from a fixed list -- utility, productivity, game,
  education, graphics, audio, video, developer, network -- which the packager
  maps to each platform's own words; free text cannot meet macOS's fixed list.
  Absent, it is utility.
- `colour` is the web manifest's theme and the adaptive icon's background;
  absent, white. `website` is optional.
- `requires` names the extensions the app uses, `requires: [sqlite]`, and
  the packager carries each (below). The owner chose the word over
  `needs`, which says it less exactly. Absent, the app uses none.
- `entry` chooses another script to start from, for an app that does not
  follow the `main.reb` convention: a `file!` relative to the app's
  directory, inside it, naming a script that is there. Absent, it is
  `%main.reb`. Every platform starts the app from it.
- `icon` is a square PNG of at least 1024 pixels. An optional
  `icon-foreground`, a PNG of the same kind, gives Android's adaptive icon
  its foreground; without one the icon is shrunk into the safe zone over
  `colour`. SVG was asked for and dropped (owner, 2026-11-21): nothing in
  JEBOL reads it, and drawing it would need a library or a renderer of
  JEBOL's own.
- `uses` names `notifications`, `location` and `camera`, each with the
  sentence the system shows. The packager reads it, checks it and writes it
  into Android's manifest and macOS's `Info.plist`; notifications, location
  and the camera (decisions 82, 83 and 85) each turn their own entry into the
  `HostService` grant the app's interpreter is given.
- A wrong file is reported whole: every fault at once, each naming the field
  and what was expected, and nothing is made until the file is clean.
- Signing stays out of it. `app.reb` is committed; keys and passwords are in
  `android-signing.properties` or the environment, as above.
- No block of any one platform's own settings: they are made in that
  platform's generated project (below).

**The packager is Gradle, and so is the app's Android build** (owner,
2026-11-21). An Android app is built with Gradle and the Android Gradle
plugin, which is what Android developers do, so the packager builds the
APK and the bundle that way rather than repacking a prebuilt APK, and needs
the Android SDK on the machine that builds for Android. The other platforms
are kept as simple: jpackage for the desktops and `assembleSite`'s work for
the web, each run from a Gradle task over the same `app.reb`. Dependencies
are kept to the least: Gradle and the platforms' own tools, nothing more.
How iOS joins, since Xcode builds it, is decision 92.

**The packager is `jebol-devtools.jar`, a Gradle plugin a developer applies
to their own app's build, as Flutter's tool is** (owner, 2026-11-21). It is
a project of its own in this repository, outside the core, so the core
carries none of it; it is released at the core's version, and the two are
kept in step. The build makes it and publishes it locally; the example app under
`examples/` applies it exactly as a developer outside JEBOL would, which is
the proof that it works.

- **It generates a project a platform, once.** A task writes `android/`,
  `linux/`, `macos/`, `windows/` and `web/` into the app's directory, each
  only if it is not there already, and never overwrites one. They are the
  developer's from then on: committed, and edited where an app needs
  something of its own. Android's is a whole Gradle project; each desktop's
  is the files jpackage takes to change what it makes (the `Info.plist`
  template, the WiX files, the `.desktop` file, the icons) with the build
  that runs jpackage over them; the web's is the page and its manifest.
- **`app.reb` still rules after generation.** What every platform shares --
  the title, the identity, the version and build, the uses -- is read from
  `app.reb` at build time, never copied into a generated project, so an edit
  to `app.reb` reaches every platform. Only what a developer may change for
  one platform is written into its project.
- **The REBOL source is shared, and a platform overlays it.** The app's
  scripts stay at the top of its directory and no project copies them. Each
  generated project has an optional folder of its own files, and at build
  time a file there wins over the shared file of the same name, as JEBOL's
  own `LayeredFiles` lays the store over the carried app. So one platform
  gets code of its own by adding a file, with no link. Symlinks were
  proposed and set aside: on Windows making one needs Developer Mode or an
  administrator, and git checks them out as text files unless
  `core.symlinks` is set.
- **A dev release is built from the generated projects:** Android signed
  with the debug key, macOS signed ad hoc. A release build signs with the
  developer's own key, as above.
- **One task a platform, and `packageAll`,** which runs every one this
  machine can build: on Linux the web, Android and the `.deb`; on a Mac the
  web, Android and the `.app`; on Windows the web, Android and the
  installer.
- **Each platform's own settings belong in its generated project,** so the
  per-platform blocks once proposed for `app.reb` are not needed.
- Java 25 for the desktop is the packager's first step, ahead of
  notifications, and is committed on its own once `allTests` passes.

**What the packaging takes from JEBOL** (owner, 2026-11-21).
- **JEBOL's Android runtime becomes a library.** The activity, the view and
  the session move out of `android/app` into `android/runtime`, an Android
  library with the adapters, published as `org.jebol:jebol-android`; a
  generated `android/` depends on it as any app would. `android/app` stays
  as JEBOL's own app over it and keeps the Android suites' test APK. No
  other way lets an app of someone else's use them.
- **A packaged desktop app keeps its files as Android does.** The app's
  files are carried read-only in the package, with a store of its own over
  them in the user's data folder, named by the identity
  (`~/.local/share/<id>`, `~/Library/Application Support/<id>`,
  `%APPDATA%\<id>`), so an app installed under `/opt` or Program Files can
  still write. `java -jar` with a script is unchanged.
- **`requires` resolves to JEBOL's own extension jars at the same version.**
  The desktop package carries each beside the jar and the APK through its
  `android` setup. A site's extension has to be compiled into
  `jebol-web.wasm` by TeaVM, so the web runtime is published prebuilt twice,
  plain and with every JEBOL extension, and a site takes the second only
  when `requires` is not empty; the plugin carries no TeaVM. An extension
  that is not JEBOL's own is a later goal's.
- **`publishDevtools` publishes into a Maven repository in
  `build/devtools-repo`**: the plugin, the core, the shipped jar, the web
  runtimes, `jebol-android` and the extensions. The example app takes them
  from there, as a developer would from a published repository. Publishing
  for the world is a later goal's.
- **Build machines.** The owner means to add two more machines later. A
  Windows build could then run in a virtual machine on Linux; a Mac one
  cannot, since macOS runs only on Apple's hardware. Until then the Mac and
  Windows packages are checked by the owner's scripts, as above.

**What building the packager settled** (2026-11-21).
- **`jebol-devtools.jar` carries the runtime an app is made from**, rather
  than each piece being published beside it: the shipped jar, the web
  runtime, SQLite's jars and page files, and Android's runtime (its two AARs
  and the core jar), listed in the jar's `carried.txt`. Its versions match
  the plugin's by construction, and an app's build needs no repository but
  the plugin's. `publishDevtools` publishes the plugin and the core it reads
  `app.reb` with, and nothing else; this replaces the bullet above that
  publishes every piece. The jar is about 15.8 MB.
- **One web runtime.** The build with every JEBOL extension is 215 KB bigger
  than the plain one in eighteen megabytes, so every site takes it, and an
  extension's page files only when `app.reb` requires it.
- **Android's runtime is carried only by a build that includes `android/`,**
  which the root build does when it finds an SDK. An included build cannot
  depend on the root build's tasks, so `android/`'s own Android tests run the
  core build as a separate invocation to publish the plugin and to run its
  Android packaging tests, after building every Android module themselves.
- **Android's runtime is the library `android/runtime`,** namespace
  `org.jebol.android.runtime`, since an app and a library may not share one;
  a generated manifest names `org.jebol.android.JebolActivity`.
- **A packaged desktop app's launcher sets `jebol.packaged`, `jebol.carried`,
  `jebol.icon` and `jebol.entry` as Java options,** and JEBOL turns them into
  `--packaged <id> --carried $APPDIR/jebol-app --icon … --screen=window
  <entry>`, followed by whatever the launcher was given. They are not
  jpackage's `--arguments`, which a launcher uses only when it is given no
  arguments: `Notes.exe --uninstall` then started a plain console (found by
  `ci try-windows --app`, 2026-11-28). Its store is the script's root, as
  `--root` makes a folder one, with the carried files beneath it through
  `LayeredFiles`; R3's data folder, `.rebol/`, lands in the store. jpackage
  expands `$APPDIR` in Java options.
- **A `.deb` installs its desktop entry as `<identity>.desktop`,** with
  install scripts of its own calling `xdg-desktop-menu --novendor`, since
  jpackage's would name it `<package>-<launcher>.desktop` and the desktop ID
  must be the identity.
- **The trimmed runtime** is `java.base`, `java.desktop`,
  `java.datatransfer`, `jdk.httpserver`, `jdk.charsets` and `jdk.crypto.ec`,
  with `java.sql` when SQLite or Postgres is required: `jdeps` on the shipped
  jar and on sqlite4j, the Postgres extension's tests run on those modules, and the example's `.deb` running on it.
- **SQLite on Android runs over `android.database.sqlite`** (step 3a),
  emulating SQLite's statement interface: typed parameters bound on the
  `SQLiteQuery` through a cursor factory; a statement with no columns run as
  a compiled statement, which raises SQLite's errors; a finished statement
  starting again when stepped, as `sqlite3_step` does; the database held in a
  file in the app's temporary folder, so serializing is reading it. It is
  opened with `NO_LOCALIZED_COLLATORS`, so Android adds no `android_metadata`
  table, and a new one with `auto_vacuum = NONE`, since Android builds SQLite
  with automatic vacuum on and Rebol-SQLite's SQLite has it off. Its
  statement splitter, parameter count, expanded SQL, read-only test and
  result-code messages (`SqlText`, `ResultCodes`) are checked against real
  SQLite through sqlite4j. The version is the phone's, 3.44 on API 35, and
  none of SQLite's 131 tests that run on a device needs newer, so requery's
  bundled SQLite is not taken. `memoryUsed` answers 0, as Android tells
  nothing of SQLite's allocator. A descriptor names an `android` setup, and
  an Android app reads those.
- **Android's signing, as Flutter's.** A dev build is signed with the
  machine's debug key and says so. A release build (`-Pjebol.release=true`)
  is signed with the developer's key, named in `android-signing.properties`
  beside `app.reb` with Gradle's four field names -- `storeFile`,
  `storePassword`, `keyAlias`, `keyPassword` -- each overridden by
  `JEBOL_ANDROID_STORE_FILE`, `JEBOL_ANDROID_STORE_PASSWORD`,
  `JEBOL_ANDROID_KEY_ALIAS` or `JEBOL_ANDROID_KEY_PASSWORD`, so a CI machine
  writes no password to disk; with neither, it refuses, giving the `keytool`
  command. It warns when the signing file or the keystore is tracked by git.
  A bundle (`.aab`) is made beside the APK, since the Play Store takes
  bundles. A PKCS12 keystore, `keytool`'s default, keeps one password for
  the store and its key.
- **Driving the `.deb`'s window.** On this machine's GNOME Wayland session
  Xwayland lets no client inject input or read the screen: `java.awt.Robot`
  can click and capture nothing, even in its own JVM. So the `.deb`'s
  end-to-end test proves its window from outside -- mapped with its title,
  the app saying it is open, its store made -- and the example's button is
  clicked in Chrome and on the emulators.
- **Windows' shortcut carries the AppUserModelID**, through a WiX fragment of
  JEBOL's own (`devtools/src/templates/windows/os-condition.wxf`), and CI's
  Windows app stage reads it back. The same stage's probe answered that a
  registration under `HKEY_CURRENT_USER` alone lets an app no installer placed
  raise a toast.
- **Every packaged app on Windows registers itself as it starts, installed and
  portable alike, and removes itself with `--uninstall`** (owner, 2026-11-28).
  The registration is the AppUserModelID's display name, icon and activator,
  with the activator's COM server pointing at the app's own launcher. The
  installed app's uninstaller removes the same keys. A simply deleted app
  leaves them, which costs nothing worse than its name in Windows'
  notification settings.
- **A notification's click reaches its app even when the app is not running,
  on every platform** (owner, 2026-11-28): the click starts the app, and its
  script hears the click on the `notification://` port it opens. The packager
  registers Windows' activator; the receiving end, everywhere, is decision 82.

## 79. Touch, and layout for every screen

Owner's decisions, 2026-11-18.

**Layout follows the mobile world's answer, and it is the same on every
platform.** An app written for the screen lays itself out responsively: it
reflows to the width it has, within its faces' minimum and maximum sizes,
and scrolls down when it is taller. Fixed content written for another
screen gets a compatibility mode, as Android 12L letterboxes such an app and
a phone browser scales a desktop page. So r3-gui's windows reflow to their
space, and scroll by drag when they are taller than it. Only a window that
cannot be made to fit, or a plain gob window bigger than its space, is
scaled down by one factor until it fits, keeping its proportions, with the
script still seeing its own size and the pointer mapped back. A window's
space is the screen on a one-surface screen, and its frame on the desktop.
So a desktop window narrowed by its user reflows exactly as a phone's width
does, and a window bigger than the monitor is scaled the same way.

**Size classes, as Android names them:** `compact` under 600 dp wide,
`medium` to under 840, `expanded` from 840, measured on the window's space
rather than the whole display, as Android's window size classes are. A
script asks `size-class?`, which needs no r3-gui.

**The examples lay themselves out.** `examples/r3-gui`, `draw`, `blend2d`
and `cursor` read their size class and arrange themselves for it, since an
example is there to show how a script is written for every screen. The
fallback is for scripts that do not.

**A finger is told from a mouse by a `touch` flag** in `event/flags`, after
R3's `double`, `control` and `shift`. It is JEBOL's own addition, since R3's
events carry nothing about the pointer. r3-gui reads it: a touch drag
scrolls where a mouse drag would select.

**The keyboard is R3's own `show-soft-keyboard/attach gob`,** found in
`boot/window.reb` once the plan was committed. Neither of R3's hosts serves
it, and JEBOL's answered unset. It now raises the keyboard and keeps the
attached gob above it. R3 has no command to hide it, so it goes as Android's
does: on a touch outside the gob, when the gob leaves the screen, or on the
keyboard's Done. That needs no REBOL of JEBOL's own.

**A window's `resize` flag says which way it fits,** settled while the tests
were written. R3's own VIEW raises `resize` for every layout and image
window, and leaves a plain gob window without it. So a window with the flag
that does not fit its space is made to fit by the screen and hears RESIZE,
as a desktop frame its monitor clamps does, and the 2010 GUI reflows it on
that RESIZE as it always has. A window without the flag is the one shown
smaller. The GUI needed no new VIEW for this, and the screen needed no way
to tell the GUI's windows from anyone else's.

**The 2010 GUI only ever grew a panel.** `layout-panel` took
`max 0x0 psize - natural`, so a column was never narrower than its faces'
natural widths and a window narrower than its layout ran its faces off its
edge. It now shrinks every column but the last towards its minimum width, in
proportion to how far each can shrink; the last already takes what is left.
Heights do not shrink: a window shorter than its layout keeps its top panel
at the layout's height, shows what fits, and scrolls.

**A group that names no column count wraps, as CSS's `flex-wrap: wrap`
does** (owner, 2026-12-11: "the correct behaviour when no style is specified
is to flow to the next row"). Shrinking alone squeezed the survey's three
radios below their labels on a 412-wide phone, as a radio's minimum width is
the button's 50 it inherits. Now a group whose faces the layout wrote and
whose column count it did not name takes the most columns whose faces fit at
their natural widths, the rest wrapping onto further rows; the window lays
out again so each row makes room, and a window that showed all it held grows
with them. A group given a count (`group 3 [...]`) keeps it and shrinks, and
a style's own parts, as an area's text and scroller, never wrap. Wrapping
also showed a fault in R3's `collect-sizes`: a grid whose last row is short
summed its width from the column the last row stopped at, so it counted only
the last column.

**The page says it is laid out for the phone's width.** `runner.html` had no
viewport tag, so a phone's browser laid it out 980 pixels wide and scaled it
down, and every script measured a screen wider than the phone. It now has
`width=device-width, initial-scale=1, interactive-widget=overlays-content`:
the page is the phone's width, and the keyboard overlays it rather than
resizing it, which is what the picture's move above the keyboard expects.

**The soft keyboard is shown what was typed.** The app's input connection
is a full editor, `BaseInputConnection(view, true)`, holding what has been
typed since the keyboard rose. After every call that edits it the app tells
the script the difference since it last told it, as deletes and then
typed characters (`KeyboardEdit`). A keyboard that can read the word before
the cursor can replace it with a suggestion and put a space before the next
word. Gboard, logged on the owner's phone, commits a swiped word whole and
replaces it with Android 14's `replaceText` when a suggestion is tapped,
which the first version did not hear; `TheSoftKeyboardsEditsTest` replays
that sequence.

**Text is measured by whatever draws it.** The core measured text with the
carried font for every screen, so that a window and a page would agree. They
did not agree with themselves. Android rounded each advance, kerned and drew
emoji from the phone's font; Java2D rounded each advance; a browser kerned
and drew its own emoji. A caret after a line sat 5 to 7 dp past the text's
ink, and one after three emoji 20 dp short of it. `OneSurfaceScreen.Viewer`
now supplies the measurement, handed the carried font for a viewer that
draws with it: Android measures with the `Paint` it draws with, so its
rounding is in both; the page's worker measures on its own canvas in the
font the page draws with; Java2D draws with fractional metrics, which makes
the carried font's measure its own. Lines may break differently on
different platforms, which is the cost. A test on each platform puts the
caret after five texts, kerned pairs and emoji among them, and finds it
where the ink ends.

**A second press is the platform's to count.** No screen set `double`, so a
double tap on a field placed the caret and selected nothing, though R3's GUI
selects the word on a `down` that says it. The screen now reports a press it
counts as the second as `PressedTwice`, wrapping the `At` or `Touched` it
would have reported, and WAIT raises `double` beside whatever that press
raises. What counts is each platform's, as measuring is: Android's
`DoubleTaps` takes `ViewConfiguration`'s double-tap timeout, touch slop and
double-tap slop, with the comparisons `GestureDetector` makes. The desktop
and the page report no second press yet; there a drag selects, and a
double click is the next step.

**Commits:** the plan, then one commit after `allTests`, `androidTests` and
the owner's phone all pass, as in 2c.

**Rejected:** scaling every window that does not fit, which makes text too
small where a reflow would have kept it; panning the screen as a desktop
larger than the phone; telling touch apart by a screen-wide metric, which
would make a mouse on a tablet scroll as a finger does.

## 80. The user's own files on Android, and the dialogs a script asks for

Owner's decisions, 2026-11-20.

**A picked file is the user's file, not a copy.** `request-file` and
`request-dir` open Android's own picker (`ACTION_OPEN_DOCUMENT`,
`ACTION_CREATE_DOCUMENT`, `ACTION_OPEN_DOCUMENT_TREE`), and the `content://`
reference it answers is read and written in place through
`ContentResolver`. An edit reaches the user's document, and a folder on a
cloud drive is walked rather than copied whole. The page copies each pick
only because a browser lends bytes and never a live file.

**The path is the page's.** A pick is mounted at `%/picked/N/name`, N one
past the highest used, and the name the document's own `DISPLAY_NAME`; a
folder at `%/picked/N/<its name>/`. A script that picks a file and reads it
runs unchanged on the page and on a phone. Exposing the `content://`
reference as a `url!` was rejected: honest about what it is, and unlike
every other platform.

**A pick survives a restart.** The grant is taken with
`takePersistableUriPermission`, and the table from N to reference is kept
in the app's store, so a path a script saved names the same file the next
day, as on the page.

**Every dialog answers on a phone.** Android granted `WINDOWS` and gave no
window port, so all five dialogs refused as if there were no screen.
- `browse` opens its target with `ACTION_VIEW`.
- `request-password` is a platform `AlertDialog` with a password field, so
  the keyboard suggests nothing and learns nothing.
- `request-color` is an `AlertDialog` of JEBOL's own, built from platform
  widgets: hue, saturation and value sliders, a swatch and a hex field.
  Android has no system colour picker. Drawing it with r3-gui, or taking a
  library for it, was rejected.

**`browse` of a file opens it in the user's viewer**, whichever file the
script can read (owner, 2026-11-20). A picked file is offered by its own
reference. A file in the store or carried in the APK is copied into the
app's cache and offered through a small `ContentProvider` of the app's own,
read-only and granted per intent, as the page sends the file's bytes. Offering
only picked files and URLs was rejected. So was AndroidX's `FileProvider`,
since the app takes no library.

**A save the script never writes leaves an empty file** (owner, 2026-11-20).
`ACTION_CREATE_DOCUMENT` makes the document when the user taps Save, as it
does for every Android app. Deleting it again if nothing was written was
rejected.

**`%/picked/` is a mount, not a layer of `LayeredFiles`.** A core
`MountedFiles` sends every path under one folder to another `FilePort` and
everything else to the one beneath. It keeps the working directory itself,
so `change-dir` into a picked folder works. Putting the routing inside
`LayeredFiles` would have mixed a third concern into a class about carried
files.

**The provider the functional tests read is the debug build's.** A
`DocumentsProvider` must be protected by `MANAGE_DOCUMENTS`, which only the
system holds, so the test APK's process could never call one of its own. A
provider in the app's debug source set shares the app's identity, and the
app may always reach its own provider. A release build carries none.

**The table of picks is outside the store.** It is kept beside the store
folder rather than in it, so a script can neither read the references nor
break the table by deleting a file.

**The platform's own password dialog comes before the screen form.** The
plan said all five dialogs refused on a phone. `request-password` did not:
wherever the screen has a display, the core asks through the form it draws
itself, and the keyboard was not told that field held a password.
`WindowPort.hasOwnPasswordDialog`, false unless a platform says otherwise,
lets Android's dialog answer instead. The desktop and the page keep the
form.

**Commits:** the plan, then one commit after `allTests`, `androidTests` and
the owner's phone all pass.

## 81. foreground-service, scheduled-job and alarm, on every platform

Owner, 2026-11-28. Three words of JEBOL's own, in the
core, not an extension: `foreground-service` keeps a running script going
while its app is off screen; `scheduled-job` runs a script every so often;
`alarm` runs one at a set time; `cancel` and `scheduled` take them back and
list them. Each is gated by a `HostService` grant and gives `no-service` where
the platform, the bounds or the port has none. A firing reaches the script as
a `job` or `alarm` event on `system/ports/event`, its name in `event/data`;
WAIT runs the firing's script in the running app, asking the background for
it (`BackgroundPort.scriptOf`), since a one-off alarm is off the schedule once
heard. A firing that starts the app runs its script in place of the entry.
A running app hears a firing through a socket of its own, which the launcher
the platform starts hands it to.

As built:

| | foreground-service | scheduled-job | alarm |
| --- | --- | --- | --- |
| Android | a special-use foreground service, its notification shown at once | a persisted `JobScheduler` job, 15 minutes at least | `AlarmManager`, exact where the app may, inexact otherwise; set again at boot |
| Web | `no-service` | Periodic Background Sync through JEBOL's service worker; with no page open, the service worker boots JEBOL and runs the script | `no-service` |
| Linux desktop | a tray icon | a systemd user timer | a systemd user timer |
| Linux server | | a systemd timer of the system unit `packageService`'s `.deb` installs | the same |
| Windows desktop | a notification-area icon; sleep and EcoQoS held off | a Task Scheduler task made from its XML by `schtasks`: any task of its name is deleted first, as `/Create /F` keeps the old task's security, and the XML's `SecurityDescriptor` gives the user full access, as a task an elevated app registers is otherwise the Administrators' and the user's limited run of it may only read it | a Task Scheduler time trigger that wakes the computer; the app it starts deletes a one-off's task, and runs its script even if Windows refuses |
| Windows server | the launcher is the Windows service, answering the service control manager through `advapi32` over FFM; the installer runs `sc.exe` | a Task Scheduler task | the same |
| macOS desktop | a menu-bar item; `caffeinate` holds off sleep | a launchd agent, `StartInterval` | a launchd agent: a one-off counts the exact seconds to its time, as launchd's calendar never fires the minute it is loaded in, and is set again for what is left if launchd fires it early after a sign-in; a daily one is a calendar interval. The agent opens the app with `open -n`, so cancelling the alarm cannot stop the app |
| macOS server | a launchd daemon, which `packageService`'s `.pkg` installs and loads | | |

Settled with the owner, 2026-11-28:

- The timing block is the part of Rebol's `scheduler` dialect every platform
  keeps: `every n unit` for a job; `at time`, `at date/time`, `in n unit` and
  `every day|weekday at time` for an alarm. The rest is refused, naming the
  word, so no script sets a timing one platform drops. `scheduler` itself is
  unchanged.
- A job is "at least this often", a floor the platform may stretch; an alarm
  is exact where allowed, and `scheduled` says `inexact` where it is not.
- What runs is a script of the app's, named by file, since it runs while the
  app may not be running. The name is required, and setting it again replaces
  it.
- On a server `foreground-service` does nothing and answers true: the service
  manager keeps it running.
- `app.reb` declares `foreground-service` and `alarm` under `uses`, with the
  sentence Android shows; a job needs no entry.
- A job or alarm needs a packaged app's or service's identity: a bare
  `jebol script.reb` gets `no-service`, and its foreground-service only keeps
  the process running.
- A firing that finds the app running runs there, never in a second copy, so
  two copies never write the same files; a notification's click reaches the
  app the same way.

A Mac with no window server, over SSH or as a daemon, runs headless: JEBOL
asks the Security framework's `SessionGetInfo` for graphic access, as the
JDK does before AWT starts. iOS's three are goal 3's.

**Proved by** a test on each platform: systemd and Task Scheduler alarms
starting the packaged app, and the Windows service, on CI's machines; the
Mac's alarms, service package and headless start through `ci try-mac`; the
foreground service under forced Doze on a phone; the page's job in Chrome,
with a page open and with none.

## 82. notification://, as each platform shows and answers it

Settled with the owner and by spikes on CI's machines, 2026-12-06.
The rules are `spec/notification.allium`.

- **The REBOL.** `write notification:// [title: .. body: .. tag: ..]` shows
  one; an open port shows more, and its `close` takes back what it showed. A
  click is an `active` event and a dismissal a `close` event on the port,
  with the tag in `event/data`, as an alarm's name is; an untagged
  notification is never replaced and is heard with `none`. A click with no
  port open is held until the script opens one, which is how a click that
  started the app is heard.
- **The grant** is `HostService.NOTIFICATIONS`. A packaged app is given it
  when its `app.reb` lists `notifications` under `uses`; the command line is
  given every service, as decision 42 gives it the machine. On macOS and
  Windows a bare script answers `no-service`, saying a packaged app is
  needed; Linux shows its notifications through the freedesktop service.
- **Linux: GNOME's own service for a packaged app, freedesktop elsewhere**
  (owner). Linux here is Ubuntu (GNOME), where it is built and tested
  (owner, 2026-12-07); other desktops are untested. GNOME 50's `notificationDaemon.js` was read for what a click does:
  only `org.gtk.Notifications` reaches a stopped app with the notification's
  identity, by D-Bus activation and `org.freedesktop.Application.ActivateAction`
  on the app's own bus name. It reports no dismissal, so on GNOME `close` is
  never heard. A packaged app owns its identity as a bus name, its desktop
  entry is `DBusActivatable`, and the `.deb` installs a D-Bus service file
  that starts its launcher. A bare script, or a desktop without GNOME's
  service, uses `org.freedesktop.Notifications`, hearing a click and a
  dismissal while it runs. Proved on CI's machine: a real click on GNOME's
  banner started an app that was not running, which heard
  `ActivateAction("notification-clicked", ["<tag>"])`.
- **An app started while its last copy is quitting queues for its bus name.**
  Asking for the name with `DO_NOT_QUEUE` was answered "exists" while the copy
  D-Bus had just started for a click was still letting it go, so the next click
  started a third copy, which heard nothing. The app now asks to queue
  (`RequestName` flags 0, answered 1 or 2) and is given the name when the
  quitting copy's connection closes; `TheLinuxNotificationsTest` holds both
  copies on one bus and sees the owner pass from one to the other.
- **Clicking on GNOME is Mutter's remote desktop.** GNOME 50 has no X11
  session, so CI's desktop is Wayland and `java.awt.Robot` reaches nothing of
  the shell's. The end-to-end test opens a `org.gnome.Mutter.RemoteDesktop`
  session with a `ScreenCast` stream of the monitor, which gives absolute
  pointer motion in the stream's logical pixels and a picture of the screen
  through PipeWire, and clicks the banner at the top centre. A locked session
  shows no banner and takes no input, so CI's desktop never locks
  (jebol-ci 2a21668).
- **The test reads the banner from gnome-shell's accessibility tree, and
  clicks until it is gone.** `GetItems` on gnome-shell's AT-SPI cache gives
  every item's parent, name and role; the test finds the item saying the body,
  climbs to the `notification` role (101) above it and reads every name under
  that, so it asserts the title and body the banner shows, not only that one
  appeared. A banner's extents are never on screen in AT-SPI, so the place is
  the top centre, and a click during the banner's entrance is taken by
  nothing: the test clicks every 100 milliseconds until the notification
  leaves the tree, which a clicked one does. It fails if either takes longer
  than three seconds.
- **macOS: Objective-C blocks over FFM work, and ad-hoc signing is enough
  from an Applications folder.** A probe built with jpackage and signed ad hoc
  passed `getNotificationSettingsWithCompletionHandler:`,
  `requestAuthorizationWithOptions:completionHandler:` and
  `addNotificationRequest:withCompletionHandler:` global blocks made in Java
  (`_NSConcreteGlobalBlock`, `BLOCK_IS_GLOBAL`, the invoke function an upcall
  stub), and a delegate class made at run time with `objc_allocateClassPair`
  and `class_addMethod`; each block was called back. Run from `/tmp` the
  system answered "Notifications are not allowed for this application"
  without asking; copied to `~/Applications` it asked. A packaged app is
  installed into `/Applications`, so no Developer ID is needed for 2f.
- **The Mac's real presses are a Swift program in a launchd job of its own.**
  macOS charges an Accessibility grant to the responsible program, and the
  privacy database holds the test's own `java` refused, so the test does not
  press from the JVM. It writes `press-in-a-process.swift` and a job plist to
  a folder, and `launchctl bootstrap`s it into the signed-in session: the job
  is `/bin/bash` running `xcrun swift`, and `/bin/bash` holds Accessibility,
  Screen Recording and Full Disk Access. SIP is on, so no play can give them:
  the owner gave them once at the Mac (macOS 27 calls Accessibility "Device
  Control and Data Access"), and the Mac play reads them from the privacy
  database and stops, listing the steps, if one is missing. The presser walks
  the `NotificationCenter` process's accessibility tree and presses the
  element whose text holds the body, the prompt's Allow by name, and says
  what it pressed, which the test asserts holds the title and the body. A
  process in no bundle never touches `UNUserNotificationCenter`, which raises
  an Objective-C exception there that ends the JVM: it answers `no-service`
  first.
- **An app in front asks macOS to show its banner.** macOS shows no banner
  for the app in front unless the delegate's
  `willPresentNotification:withCompletionHandler:` answers banner, list and
  sound, so the adapter answers that, and a write from the app in front
  waits until macOS has asked.
- **Windows: WinRT over FFM, and the activator the packager registers.** A
  toast is shown with `CreateToastNotifierWithId`, tagged with the key (hashed to 64
  characters past that) in the group `jebol`, and taken back from the
  history. `Setting` answers `ERROR_NOT_FOUND` for an app registered only
  under `HKCU\Software\Classes\AppUserModelId` until Windows has recorded it;
  then the user's switch is read from
  `…\Notifications\Settings\<id>\Enabled`, and an unregistered id is
  `no-service`. Once Windows' notification platform has recorded the switch
  off, writing `Enabled=1` does not turn it on again (seen on CI's machine), so
  the refusal test uses a fresh identity each run. A click reaches the app
  through the `CustomActivator` class the app registers with
  `CoRegisterClassObject` at launch: a running app is called, and a stopped one
  is started with `-Embedding`, which the launch drops. The functional test
  makes that call from PowerShell as the shell makes it; dismissals come from
  the toast's `Dismissed` event, `UserCanceled` alone.
- **Windows' app stage presses the toast on screen.** The toast is a
  `Windows.UI.Core.CoreWindow` titled "New notification" belonging to the
  shell, which neither UI Automation's root nor `EnumWindows` lists, so the
  stage finds it with `FindWindowEx` by its class. UI Automation reads the
  toast's text, "New notification from <app>, <title>, <body>", and invokes
  it. A press during the toast's entrance does nothing, so the stage presses
  every 100 milliseconds until the toast leaves the screen, and asserts the
  text it read. A running app started from the desktop hears the press
  through its activator, and a stopped one is started and hears it. Windows
  holds the next toast back about seven seconds after one is pressed
  (6.9 and 7.2 measured), so the stage waits ten for a toast, not three.
- **Android:** a `PendingIntent` to the activity that showed it, whose flags
  are set rather than added to, since the launch intent carries
  `CLEAR_TASK`, which would rebuild a running activity instead of reaching
  `onNewIntent`. `POST_NOTIFICATIONS` comes from `uses`; an app without it is
  `no-service`, rather than the silent denial Android gives.
- **The web:** the page's prompt asks before the browser's, and the service
  worker shows, clicks and closes, posting the answer to the page, or opening
  it when none is open.
- **WAIT on the window and a notification port together** delivered nothing
  from the notification port: with `system/ports/event` among the ports, WAIT
  listened to the screen alone. It now also delivers what the other ports
  were posted.
- **CI runs the GNOME test in the signed-in session** (owner: CI runs every
  test). CI's Linux suites run under Xvfb as `laminar`, where GNOME's banner
  does not exist, so the test needs `GNOME_DESKTOP` and is left out there; a
  job of its own, `desktopSessionTests-linux`, runs `:devtools:windowTests`
  with `-PrequirementsMustBeMet=true` in the desktop user's GNOME session
  (jebol-ci 6fde303). The Mac's tests run in CI's Mac job. A try and a CI job
  never share a machine's desktop: each holds it while it runs, and CI's Mac
  job has an agent and a folder of its own, since run 13 read a try's result
  as its own.

## 83. location://, as each platform finds and asks for it

Settled with the owner and by spikes on CI's machines, 2026-12-07.
The rules are `spec/location.allium`.

- **A scheme, as R3's own services are** (owner). `read location://` answers
  one position and an open port hears each move as a `read` event with the
  newest position in `port/data`, as `midi://` and `notification://` serve
  theirs. Both spellings load: `location://fine` and `location:fine`, as R3
  writes `checksum:md5` and `midi:1`. The words are a precision, `coarse`
  (the default) or `fine`, then `always`, which is optional and so comes last
  (owner): `location://fine/always`, `location:always`. Any other word is
  `invalid-spec`. `write` is `no-port-action`.
- **The position is an object**: `latitude`, `longitude`, `accuracy` in
  metres, `altitude` in metres above the WGS84 ellipsoid or `none`, `time` a
  `date!` in the machine's zone, and `precision`, the word for what the user
  allowed (owner). Altitude is the ellipsoid's height because the web gives
  only that and every platform can give it: Android's `getAltitude`,
  CoreLocation's `ellipsoidalAltitude`, Windows' point when its reference is
  the ellipsoid. Android's `getMslAltitudeMeters` put 34 m above the
  ellipsoid in Berlin at -5.6 m above the sea.
- **A read waits for the port's `timeout`, 30 seconds by default** (owner),
  read from `port/spec/timeout` as an integer, a decimal or a `time!`, and no
  fix in that time is `access timeout`, R3's own "port action timed out".
- **The grants.** `HostService.LOCATION` for `coarse` and `fine`, and
  `HostService.LOCATION_ALWAYS` for `always`, each refused `no-service` with
  its name when not granted. In `app.reb`, `location "why"` declares both
  precisions and `location always "why"` declares the background too (owner),
  which `jebol-devtools` turns into each platform's declaration: Android's
  coarse, fine and background permissions; the Mac's when-in-use and always
  usage strings, with `JebolFineLocation` as the purpose key a request for
  full accuracy names; the `.deb` entry's `X-Geoclue-Reason`.
- **Off is `no-service`, refused `cannot-open`** (owner). Location switched
  off, or no source, is `no-service`, "location is off", and nothing is asked.
  The user's refusal is `cannot-open`, "the user refused". A platform asks at
  the first read, and asks again when a script wants more than it has (owner):
  Android asks for fine when only coarse is held and for the background when
  `always` is wanted; the Mac asks for always and for temporary full accuracy.
  What the user would not give is not an error: fine with only coarse allowed
  answers coarse, and `always` with only in-use allowed hears while in front.
  GNOME's agent asks once and never again, so there more is never asked for.
  Windows has one precision and no prompt for desktop apps, so it says `fine`.
- **The web has no `always`** (owner): a hidden page stops hearing moves, so
  `LOCATION_ALWAYS` is unavailable on the page. Chrome's
  `Emulation.setGeolocationOverride` reaches a page's `watchPosition`, which
  hears `POSITION_UNAVAILABLE` before each new position and alone for an empty
  override, so a watch ends only on `PERMISSION_DENIED`, and code 2 in a read
  is "location is off".
- **Linux is Ubuntu (GNOME): GeoClue, through GNOME's agent** (owner). The
  `.deb`, GNOME Shell's agent, its switch and its permission store are what
  is built and tested; KDE's agent and other desktops are untested, and a
  desktop with no agent refuses an app GeoClue does not whitelist. GNOME's switch
  (`org.gnome.system.location enabled`) off leaves the manager's
  `AvailableAccuracyLevel` 0 and refuses `Start` with "Geolocation disabled
  for UID 1000", which is off. GNOME Shell's agent finds the app by
  `<DesktopId>.desktop`, so a bare script, with no desktop ID, is `no-service`,
  a packaged app being needed. GNOME never asks the user about a `.deb`
  app. GeoClue 2.7.2 (`gclue-service-client.c`) counts any client outside a
  Flatpak sandbox as a system app and starts it without calling the agent's
  `AuthorizeApp`, so GNOME's "Allow location access" dialog and its
  permission store are for Flatpaks alone. This was seen on coding-one,
  where a fresh desktop ID is given a position at once and gnome-shell makes
  no `Lookup`. GNOME's switch is the user's only control, so a packaged app
  gets a position or `no-service`. GeoClue caps the level asked for at
  `AvailableAccuracyLevel`, the agent's maximum from
  `org.gnome.system.location max-accuracy-level`, so `fine` reads as `coarse`
  when that is below exact. CI's machine reads its place from GeoClue's static
  source, `/etc/geolocation`, with the Wi-Fi source off, so no test depends on
  a lookup on the internet (jebol-ci 1b52a3d). The end-to-end test switches
  GNOME's setting with `gsettings` and puts it back as it found it.
- **Windows: the Geolocator over WinRT and FFM.** A desktop JVM in the
  signed-in session reads a position with no prompt; over SSH the call is
  refused. The read's `IAsyncOperation<Geoposition>` and the event delegates
  are named by IIDs derived from their signatures by WinRT's UUIDv5 rule,
  checked against the SDK's IID for `IIterable<String>` and proved by the
  operation answering `QueryInterface` for its own. The three delegates are
  made once and route each call by the operation's or the geolocator's
  address. Any of Settings' three switches off fails with `0x80070005` at
  once, so the adapter reads the registry they write to tell why: the
  machine's or the user's switch off (`ConsentStore\location`) is off, the
  desktop apps' (`...\NonPackaged`) the user's refusal. Writing the registry
  does not move a switch, and a write of the spike's own left HKLM stale until
  it was written back. The tests flip the user's and the desktop apps'
  switches through UI Automation; an unelevated session cannot flip the
  machine's, which springs back, so it rests on.
- **macOS: CLLocationManager on a run loop of its own.** CoreLocation calls a
  manager's delegate on the run loop of the thread that made it, so the
  adapter keeps one daemon thread in `CFRunLoopRun` and gives it work with
  `CFRunLoopPerformBlock`, one global block draining a queue. A run loop with
  no source returns from `CFRunLoopRun` at once and its thread ends, so the
  thread adds an `NSMachPort` to it first. The `CLLocation` handed to
  `didUpdateLocations` is autoreleased, so the position is read inside the
  callback and never after it. A process in no bundle is `no-service`, a
  packaged app being needed. On macOS 27 no script can switch Location
  Services: root's write to locationd's preferences fails with "Operation
  not permitted", over SSH and in the signed-in session alike (2026-12-07).
  So the end-to-end test reads a position once the prompt is allowed, and
  `no-service` for Location Services off is not tested on the Mac (owner,
  2026-12-07). The test clears the app's saved window state and sets
  `ApplePersistenceIgnoreState`, since after a killed run the "reopen
  windows" alert otherwise holds the app at launch.
- **Android: LocationManager, the fused provider first.** A runtime grant
  leaves the location app-op at `foreground`, so an instrumented process with
  no activity in front is not permitted (its registration is `{na}` and
  `getCurrentLocation` answers null at once) until it holds the background
  permission too. A request's minimum update interval defaults to its
  interval and a position sooner than that is dropped, so it is 0 and every
  move is heard. Tests set positions through test providers for fused, gps
  and network, and switch location with `cmd location set-location-enabled`.
  A refusal leaves `USER_SET` on the permission, which `pm revoke` keeps, and
  a second refusal stops Android asking, so the example app's test clears its
  own package's flags with `pm clear-permission-flags` beside each revoke.

## 84. Windows calls back on one thread of JEBOL's own

CI run 24, 2026-12-07: one of Windows' four desktop functional forks froze in
`HostMachineTest` and Gradle waited until the job was killed. Measured with
`scripts/probes/upcall-thread-exit.sh`, whose transcript is beside it.

- **What freezes.** On Windows a JVM freezes for good when a native thread
  that made a Java upcall exits while Java starts a thread. The upcall
  attached the thread to the JVM, its exit detaches it while Windows holds
  the loader lock, and the detach needs the JVM's `Threads_lock`. The probe
  freezes JDK 25 within a second, three runs in three, with `Threads_lock`
  held by a thread the JVM does not list; with no threads started beside it,
  or with allocating or loading a library instead, it runs thirty seconds.
  No OpenJDK bug names it (JDK-8391662 is the same detach after the VM has
  exited).
- **How CI met it.** The frozen fork ran `WindowsLocationTest`, whose WinRT
  callbacks ran as upcalls on Windows' thread pool, and a minute later
  `HostMachineTest`, which starts threads with each interpreter: Windows
  retired an idle pool thread while it ran. The fork's GC log stopped at the
  same second, and its results stopped mid-class. A packaged app reading
  location, showing a notification or running as a service could freeze the
  same way.
- **So no Java upcall runs on a thread Windows made and will end.**
  `SingleThreadCallback` is one daemon thread in a single-threaded COM
  apartment pumping messages. A callback object is built there and marshalled
  from there, and WinRT, in the multithreaded apartment, is handed the proxy:
  Windows' pool threads call the proxy, and COM delivers the call to that
  thread. Windows registers a marshalling stub for each interface handed over
  (`HKCR\Interface\{iid}\ProxyStubClsid32`, read on the CI machine): the
  location's completion, move and status handlers, the toast's dismissal
  handler and its activation callback. The objects no longer answer
  `IAgileObject`, which would let COM skip the proxy.
- **An object carries an id, not an address.** Through a proxy, the sender and
  the operation a callback is given are proxies too, with addresses of their
  own, so a read or a watch is found by the id its callback object carries
  after its method table. A toast's class factory carries the address of its
  activation callback the same way.
- **The toast activator is registered from that thread**, so COM delivers an
  activation from another process there rather than on its RPC threads.
- **A Windows service's `ServiceMain` never returns.** Its thread is made by
  the service dispatcher and attached by its upcall; it reports
  `SERVICE_STOPPED` and parks, `StartServiceCtrlDispatcher` returns on that
  report, and the process ends with the thread still attached.
- **Held by tests.** `AWindowsCallbackIsBuiltOnlyBySingleThreadCallbackTest`
  allows a callback object to be built only by `SingleThreadCallback` and an
  upcall stub to be made only by `WinRt`, `ObjC` (the Mac, where a thread's
  exit takes no such lock) and the service host; `SingleThreadCallbackTest`
  calls a handed-over object from other threads and finds the call on its
  thread; the location and toast tests record the thread each callback
  arrives on; the app stage checks that a service whose script ends stops and
  leaves no process.

## 85. camera://, as each platform opens and asks for it

Settled with the owner and by spikes on CI's machines, 2026-12-07 and
2026-12-08. The rules are `spec/camera.allium`.

- **The URL chooses the camera, the spec block its picture** (owner).
  `camera://2` is the second in `query`'s list, `camera://front` and
  `camera://back` the first facing each way, and
  `open [scheme: 'camera size: 1280x720 rate: 30]` asks for a size and a
  rate, of which the camera's nearest mode is given.
- **Production code uses each system's own camera interface and nothing
  else.** No adapter knows a make of camera. What a test reads from is an
  emulated camera, never the machine's own: a camera on the owner's USB switch
  follows the owner between machines, so CI cannot count on one.
- **Windows is tested against an ONVIF camera served by the test itself.**
  Windows takes network cameras that conform to ONVIF Profile S into Media
  Foundation's list once they are paired, so `AnOnvifCamera` answers
  WS-Discovery, the device and media services and RTSP from inside the test
  JVM, on the address the machine reaches the discovery group from, and
  `NetworkCameraPairing` pairs it through WinRT with no click:
  `DeviceInformation.CreateFromIdAsync` for `NetworkCamera#urn:uuid:...` as
  an association endpoint, then the custom pairing for `ConfirmOnly`, whose
  `PairingRequested` handler calls `Accept`. The basic `PairAsync` fails for
  a network camera, from SSH and from the signed-in session alike.
- **Windows reads the stream once, when it pairs.** Pairing ends in an RTSP
  `DESCRIBE` and Windows keeps the media types it found. A camera whose
  stream changes after pairing fails to open with `MF_E_NOT_FOUND`
  (`0xC00D36D5`) straight after its next `DESCRIBE`, never reaching `SETUP`,
  while Media Foundation's own RTSP source, given the same URL, reads it.
  Microsoft says the same in its own words: a camera another ONVIF client
  reconfigured stops working until it is paired again. So the test unpairs
  and pairs before its tests and unpairs after them, and no machine keeps a
  camera that is not there. Windows also keeps the camera's service address
  from discovery, so the camera serves on fixed ports, 8902 and 8903.
- **The stream is uncompressed H.264.** The camera's first stream was RFC 2435
  JPEG, which failed the same way, but only under a stale pairing, so whether
  Windows reads it is not known; H.264 is what every ONVIF client reads. `ColourBarsInH264`
  writes each picture as an instantaneous-refresh slice of `I_PCM`
  macroblocks, raw samples with no transform, so the encoder is a page of
  bit-writing rather than a codec, at 320x240 and ten pictures a second, the
  parameter sets in the SDP and before every picture, sent as FU-A
  fragments. GStreamer's `rtspsrc ! rtph264depay ! avdec_h264` decodes it to
  the eight bars exactly, and its parameter-set bytes are pinned by
  `AnOnvifCameraStreamsUncompressedH264Test`.
- **Windows' pairing calls back on `SingleThreadCallback`** (decision 84).
  The pairing's completion and `PairingRequested` handlers are handed over as
  proxies, as location's and the toasts' are, so no Windows pool thread that
  ran a Java upcall is left to exit.
- **Windows is switched off through Settings, as location is.** The tests
  and the app stage flip the two camera switches on `ms-settings:privacy-webcam`
  through UI Automation, `WindowsPrivacySwitches` serving both pages, and the
  app stage serves and pairs the ONVIF camera from a Gradle task,
  `:desktop:pairAnOnvifCamera`, until its input closes.
- **Linux reads V4L2 over FFM,** YUYV first and MJPEG or JPEG where that is
  all a camera has, and asks nobody: the device file's permissions decide. The
  tests write colour bars into a `v4l2loopback` camera at `/dev/video42`,
  and a `.deb` of the example app reads them.
- **The web draws the newest frame of `getUserMedia`'s stream into a canvas**
  and hands the worker its pixels when asked. Chrome's test camera plays a
  file of the bars; Firefox's own fake is read for its size.
- **Android reads Camera2 through an `ImageReader` in `YUV_420_888`,** with
  no `androidx.camera`, under the `CAMERA` permission `app.reb` declares.
  The emulator's back and front cameras are what the tests read.
- **CI's Mac has no camera and gets no virtual one.** From macOS 14 a virtual
  camera is a camera extension that a person approves in System Settings,
  which nothing unattended can do. So the Mac's end-to-end test presses
  AVFoundation's prompt through accessibility and accepts a still or
  `no-service` after Allow, and `cannot-open` after Don't Allow.

## 86. Material 3, the GUI's default look

Settled with the owner, 2026-11-30 and 2026-12-10. The rules are
`spec/gui-look.allium`.

- **Material 3 is the default on every platform** (owner). The borrowed
  `r3-gui.reb` keeps its code, and its 2010 stylesheet stays as the second
  look, `r3-2010`, unchanged.
- **The colours come from the app's `colour:`** in `app.reb`, with Material's
  baseline `#6750A4` when there is none (owner). Light only for now.
- **Tonal Spot, by the 2021 rules** (owner). Google's
  `material-color-utilities` builds a scheme from a seed two ways: the
  classic fixed-tone `Scheme`, which Google has deprecated and which has no
  surface-container roles, and the dynamic schemes. Tonal Spot is Android's
  own default and has every role the theme uses. Of its three rule sets, 2021
  is the library's default and what Android 12 to 15 shipped; 2025 and 2026
  (Expressive) are left out. The Java is Apache 2.0 and is carried with
  Google's headers, its licence in `NOTICE`, and only the files the 2021 Tonal
  Spot path reaches.
- **Held to Google's answers exactly.** A checked-in generator fetches
  Google's source at a pinned commit, compiles it here, and writes every role
  for a set of seeds; a unit test holds JEBOL's to that table digit for digit.
- **The look is said in VID, at app and panel level** (owner: "rebol vid is
  a dialect. should this not be a variation of that dialect?", then "both").
  `look` is a keyword of the layout dialect beside `default`, `options` and
  `debug`: `view [look r3-2010 button "Go"]`. It applies to the faces after
  it in its panel and to the panels inside them; a panel that says none takes
  its parent's, and a window the app's, from `app.reb`'s `look:` field, which
  reaches the script as `system/options/app-look`. A global switch was
  rejected: a second window asking for the other look would get the first
  one's.
- **Each look has its own set of styles, and each face records its look.**
  The places in `r3-gui.reb` that select `guie/styles` by `face/style` select
  through the face's look instead; `mezz/CHANGES.md` lists each edit.
- **The app's colour and look reach the script** as
  `system/options/app-colour` and `system/options/app-look`: from the
  packaged launcher's `-Djebol.colour` and `-Djebol.look`, from `app.reb` for
  `jebol my-app/`, from `app.json` on the web and on Android.
- **Spacing is part of the look.** The theme sets each style's layout facets
  so faces sit on Material's 4-point grid, with its heights, paddings and
  gaps, and a test asserts the gaps of a laid-out panel.
- **Every control is drawn by the 2021 rules, as the colours are.** The
  mock-up first mixed eras: a 2025 slider (a 16-high track and a bar
  handle), a 2023 progress bar (a gap and a `primary-container` track),
  and the later 10% pressed layer. The spec holds the 2021 forms: a 4-high
  slider track with a round 20 handle, one progress track in
  `surface-variant`, a 12% pressed layer, a focus ring in `secondary`, and
  Google's letter spacing on each type role.
- **Letter spacing is `font/space`'s x, as R2 meant it.** R3 3.22 reads
  `font/space` into `space_x` and `space_y` in its Windows host and uses
  neither; Rebol's suite asserts nothing about it. JEBOL spaces letters by
  its x: the core adds it after each letter when it measures, so wrapping
  and the caret agree on every platform, and each renderer draws with its
  platform's own spacing (Java2D tracking, the canvas's `letterSpacing`,
  Android's letter spacing). On Android 13 and 14 we subtract the half
  space Canvas adds before the first letter. `ParityWithJava2DTest`
  checks both the width and the centre of the ink. JEBOL leaves the y
  component of `font/space`, the space between lines, unused.
- **Weight 500 is drawn bold.** JEBOL carries Noto Sans Regular only, and
  synthesises bold; Material's labels at 500 are drawn bold rather than
  carrying Noto Sans Medium, about half a megabyte more in the jar.
- **Where Material has no control, the GUI's is restyled rather than
  replaced.** `toggle` stays a button, `secondary-container` when on and
  outlined when off, not a Material switch, which means something
  different; the scroller is a rounded `outline` bar, as Material defines
  none.
- **A restyle that changes a facet the parent keeps in `faced` clears it in
  its own `faced`.** R3's `make-style` gives a style with no `faced` its
  parent's, already filled from the parent's facets, and `merge-values`
  fills only fields that are none, so 2010's red scroller fills outlived
  Material's. The scroller says `faced: [btn-fill:]`, as the toggle says
  `text-style`; no other Material style changes a facet its parent keeps
  there.
- **DRAW's `text` writes with the pen off**, in the font's colour, or black
  when it has none. The 2010 text list draws its rows after `pen false`,
  and R3 shows them; JEBOL wrote nothing until Material's labels, drawn the
  same way, went missing. R3's `agg_text` is not in the checked-in source.
- **The mouse wheel scrolls a window taller than its space**, as a finger
  drag already did, by 30 a notch and a window's height a page, when
  nothing under the pointer scrolls first. Material's survey is about 600
  high, and a browser page shorter than that left Reset out of reach.

## 87. Touch targets of 48 by 48

Settled with the owner, 2026-12-11. The rules are the touch-target
section of `spec/screen.allium`.

- **A face takes a press when its style has an `on-click` actor.** In
  `r3-gui.reb` those are `clicker` (so `button` and `arrow-button`),
  `toggle` (so `check` and `radio`), `slider`, `scroller`, `text-area` (so
  `field`, `area`, `info`, `code-area` and `doc`), `sensor` (so `image`) and
  `text-list-box`. `text`, `label`, `panel`, `group` and `backdrop` have
  none.
- **A mobile app lays out for touch** (owner: "mobile approach for
  mobile"), as Compose and Android's own views do. Under
  `system/view/touch-target` `'layout` a face that takes a press is given a
  room of at least 48 by 48 in its layout, and is drawn at its own size in
  the middle of it. A 40-high button sits in a 48-high row. A press anywhere
  in the room is the face's, at the place in what it draws.
- **The web and the desktop reach** (owner: "web approach for web and
  desktop"), as Material Web's `touch-target` does: nothing moves, and under
  `'reach` a press on no face that takes one goes to the nearest face that
  does whose box, grown to 48 by 48 about its centre, holds it. A press on a
  face that takes one is always its own. It applies to any pointer, a mouse
  included (owner).
- **Each host says which** (owner): Android's screen says `layout`, every
  other screen `reach`, and the interpreter writes it to
  `system/view/touch-target` when it starts. A script may set it before
  VIEW. iOS will say `layout`.
- **It is the GUI's, not a look's** (owner: "a jebol level feature
  irrespective of look"): both `material` and `r3-2010` get it.

## 88. Gestures, recognised once in the core

Settled with the owner, 2026-12-12.

- **Every host reports a press as R3's does.** Planning found
  three gaps: only Android counted a double press, no host sent `alt-down`
  or `aux-down`, and no pointer event said `control` or `shift`. A pointer
  event's detail is now `ScreenEventDetail.Pointer` with its flags, in place
  of `Touched` and `PressedTwice`. Android and the page report raw pointers
  to `OneSurfaceScreen`, whose `PointerPresses` counts the second press of
  the same button within the window and the slop (Android's
  `ViewConfiguration` numbers in dp; the page 500 ms, 8 dp and 100 dp) and
  ignores any pointer but the first, as `DoubleTaps` and `JebolView` did.
  The desktop takes `double` from AWT's click count on an even count, as
  Windows alternates `WM_LBUTTONDBLCLK` and `WM_LBUTTONDOWN`, so the
  system's own double-click time holds. The right button is `alt-down` and
  the middle `aux-down` everywhere, as `host-event.c` sends them, and the
  page no longer shows the browser's menu on a right click.
- **A finger held still is a long press.** `PointerPresses` times
  it on the screen's own clock, stamped as each report arrives, since
  Android's event times and the page's are on clocks of their own; the
  screen passes the time on each poll, and a report that arrives after the
  time hears the long press first, so a quiet poll never loses one. It is
  `alt-down` where the finger pressed, after the `down`, then `alt-up` at the
  lift, both saying `touch`; it is no tap. Only a finger or a pen's tip, on
  the main button, is timed: a desktop has no long press. Android gives the
  timeout from `ViewConfiguration`; the page 500 ms. `DoublePressRule`
  became `PressRule`, holding the long-press time beside the double
  press's. The GUI's `TOUCH-SELECTION` takes the `alt-down` in a face that
  edits text before the face hears it, selects the word, and adds the
  handles and the menu to the window as gobs, the menu above the selection
  or below it at a window's top, kept inside the window. The finger moving
  before it lifts grows the selection from the word, as Android's does: it
  keeps the whole word while the finger is inside it, since a held finger
  trembles and Android reports every tremble as a move. It reads the press
  through `GUI-EVENTS/FINGER`, so the `down` that began it is the one that
  chose the face. Building it found that the 2010 GUI's `SAVE-CLIP-TEXT`
  gave `ENLINE` a binary, which 3.22 refuses, so no copy or cut had reached
  the clipboard from a field, by key or otherwise; it now gives a copy of
  the text.
- **Two fingers scroll.** A second finger touching while a first
  is down begins it, and the point between them moving down or up is a
  `scroll-line` at that point carrying the dp moved, whole dps only, the rest
  kept for the next move. It is a wheel's event rather than one of its own,
  so every face that takes a wheel takes two fingers, and no script changes.
  The first finger's moves are held back meanwhile, or the GUI would scroll
  by it as well; its lift is still its `up`. In the GUI a scroll while a
  finger is down starts from the face the finger pressed, since no move told
  the GUI what a finger is over, and undoes the press, as a finger's own
  scroll does. Building it found that a text face with no scroll bar
  answered a scroll with none, so a wheel over a field never scrolled the
  window round it; it now passes the scroll on.
- **Zoom and rotate.** Two fingers whose distance changes past the
  touch slop zoom: each move is a `zoom` carrying the new distance over the
  last, so a face multiplies them, and once zooming no move is a scroll, a
  move of both together being a zoom of one at the new point, which is how
  the window pans. Turned past fifteen degrees they `rotate`, clockwise. The
  fifteen is wide because the page reports two fingers one at a time, so a
  pair scrolling down is briefly turned. The factor or angle is
  `event/data`, beside the window: R3 keeps gob and data in one slot, and
  JEBOL's event already carried a value beside it for ports, so
  `map-event` keeps it. A pinch no face takes calls `zoom-window`, JEBOL's
  own, and the screen keeps each window's factor and pan, so drawing, hits
  and the soft keyboard all go through the one transform, clipped to the
  window's frame. Ctrl and the wheel, on the desktop and the page, are a
  `zoom` saying `control`, 1.25 a notch, because R3 posts Ctrl's wheel as a
  `scroll-page` with no flag and the GUI could not tell it apart; one no face
  takes is made the page R3 would have sent. Chrome reports a trackpad's
  pinch as a wheel with Ctrl, so on the page it is the same. The Mac's
  trackpad comes through `com.apple.eawt.event` by reflection, as only a
  Mac's JDK has it: the shipped jar's manifest exports it, harmless where the
  package is not, and the packaged Mac app and the Mac's test runs pass
  `--add-exports`. Building it found that `system/catalog/event-types`
  never held `job` and `alarm`, though the datatype took them and a test
  said it did: the test looked for "none" where a script shows `_`.
- **Swipe back on the Mac.** The same listener takes the JDK's
  `SwipeListener`: fingers moving left are Back and right Forward, through
  the history the mouse's side buttons already move. That is the owner's
  choice after trying both on an Intel MacBook, and the reverse of Safari's
  default. The JDK's `GestureHandler` calls `swipedLeft` when the swipe's x
  is below nothing, and on that MacBook fingers moving right arrive as
  `swipedLeft`, so the JDK's names are the reverse of the fingers' way and
  Back is `swipedRight`. The first try crashed the app
  on Back: the R3 GUI's event port found its handler through
  `event/window/data`, and Back and Forward carry no window, so every GUI
  app raised an error on either, on every screen. A windowless event now
  goes down `handle-events`' handlers, as the core's own view does, and
  what they changed is shown then. The check the owner ran by hand is
  `examples/gesture-check`, and `TouchAndLayoutOnEveryScreenFromTheSourceTest`
  drives it as fingers and reads what is painted, so the next try by hand
  answers only what the hardware sends. Its laptop run showed the Mac's
  rotation reaching the face, so the image style turns its picture as it
  zooms it. The
  Mac sends it for a three-finger swipe, or a two-finger one where the
  system's "Swipe between pages" is set to it; the default two-finger swipe
  reaches Java as a sideways scroll, which posts nothing, as in R3, and is
  not read as a swipe, since it cannot be told from scrolling sideways.
- **One recogniser in the core.** Android and the page report raw pointers
  (each finger's id, down, move, up, place and time); the Mac's trackpad and
  Ctrl plus wheel on Windows and in the page report a ready-made zoom,
  rotation or swipe at a point. The core turns both into taps, double taps,
  long presses, scrolls, zooms and rotations, so the GUI never asks where a
  gesture came from, and every boundary has a unit test on the JVM.
- **A long press in text selects**, with a handle at each end and a menu
  of Cut, Copy, Paste and Select all; anywhere else it is `alt-down` then
  `alt-up`, R3's right click.
- **The long-press menu is drawn by the GUI in REBOL**, the same on Android
  and in the page, rather than Android's floating toolbar, which the page
  would still need a copy of.
- **Two fingers are a gesture only.** The first finger stays the pointer and
  events carry no finger number; two fingers scroll, pinch and rotate.
- **Zoom and rotate are events a face can take.** `zoom` and `rotate` come
  after the C's last event type, as `back` and the others do: the offset is
  the centre, `zoom` carries a scale factor and `rotate` an angle. The face
  under the centre takes one with `on-zoom` or `on-rotate`. A finger pinch no
  face takes zooms the whole window, from 1x to 5x, as a phone browser does;
  a desktop Ctrl plus wheel no face takes stays an ordinary wheel, since a
  desktop app zooms its content and not its window.
- **The Mac's trackpad through `com.apple.eawt.event`**, which `java.desktop`
  contains and does not export: the Mac app and its test runs get
  `--add-exports java.desktop/com.apple.eawt.event=ALL-UNNAMED`.
- **Left out.** Touchscreens on Windows and Linux desktops, which Java sees as
  a mouse: telling a finger apart needs `WM_POINTER` or XInput2 in native
  code, and Windows already makes press-and-hold a right click. Pinch and
  rotate on Linux trackpads, and rotate on Windows, which Java never receives.

## 89. iOS runs the core through TeaVM's C backend, without coroutines

Settled with the owner, 2026-12-13, after two spikes. What they measured,
and every flag and workaround, is in `docs/ios-port.md`. What is left to do
is goal 3.

- **TeaVM 0.17.1's C backend, compiled by Xcode's clang.** iOS forbids JIT
  compilation, so the core has to arrive as machine code. TeaVM's C runs the
  core natively and in the iOS simulator, where 66 of Rebol's 68 suite files
  give the same output as native Linux. It boots in 0.27 s and runs 15 to 33
  times faster than a JVM without a JIT. Its collector moves objects, frees
  cycles and has a ceiling.
- **Not J2ObjC.** It ran the core too, but 4 to 5 times slower than TeaVM,
  peaking at 4 to 9 GB on scripts TeaVM runs in 86 to 270 MB. It frees memory
  by reference counting, so every cycle a script makes leaks, and iOS kills
  an app over its memory limit without warning.
- **Not GraalVM.** It reaches iOS only through Gluon's builds of GraalVM 23,
  frozen since about 2024.
- **Not OpenJDK Mobile.** It runs an interpreter under JEBOL's own interpreter.
- **Not a web view.** It pauses JEBOL in the background, and every call to
  iOS becomes an asynchronous message.
- **Coroutines off: one interpreter runs at a time.** TeaVM's C runtime has
  one heap and lets one operating system thread run Java. Coroutines would
  have made `java.lang.Thread` into green threads on that thread, so that two
  interpreters could interleave, and this decision first chose them for that.
  Turned on, they miscompile: TeaVM's C for a loop that swaps two variables
  after an inner loop holding a call that can suspend reads the wrong one, so
  `Arrays.sort` with a comparator returns its array unsorted, and 54 of
  Rebol's vector and series assertions fail. The answers are wrong with no
  error, any of the core's loops of that shape could be hit, and TeaVM's
  master of 2026-12-09 still does it. Coroutines also cost about 37% on the
  additions and make the binary 61 MB rather than 22 MB. So the owner chose,
  2026-12-14, a single interpreter at a time over a fork of TeaVM with a fix
  in its coroutine transformation. What follows from it:
  - A firing goes to the running app's interpreter when there is one, so
    the only interpreter that ever runs without the app is a headless job's.
    One still running when the user opens the app is stopped through the
    stop flag, as an escape halts a script; Swift tells iOS the task did not
    finish, and the app's script starts at once rather than after up to
    30 s of the job (owner, 2026-12-14). The app starts a fresh interpreter:
    the stopped job's variables are discarded and its resources closed.
    External effects, including partial file writes, remain as they were
    made; the bridge promises no rollback. A script that needs atomic
    persistence must arrange it explicitly, for example by writing a
    temporary file and renaming it (owner, 2026-12-16).
  - The core's three blocking calls (`Object.wait`, `ReferenceQueue.remove`
    with a timeout, and the pause's sleep) are rewritten by the build's
    TeaVM plugin, as the spike did, and the pause drains the queue from
    Swift between the slices it sleeps.
  - Rebol's `task!` has no thread to run on, so the tasks port is refused
    on iOS, as the processes port is.
- **TeaVM's defects are worked around from outside.** TeaVM does not accept
  pull requests written by Claude. Every defect so far yielded to its plugin
  interface, to C that JEBOL links in, or to a compiler flag, and none needed
  a fork. A fork, pinned and with tested patches, is the fallback.

## 90. iOS validation is simulator-only

The owner, 2026-12-17: no iPhone will ever be available. Use only the iOS
simulator for execution and validation, and do not ask for a phone, pairing
or a signing identity again.

The simulator is the iOS test target for the app, its lifecycle, rendering,
input and ports. An unsigned device-SDK build may check compilation, but it
is not a physical-device test. Phone memory limits, jetsam behaviour and
hardware-only features must be described as unverified, never as a deferred
request for the owner to supply hardware.

## 91. iOS's TLS is Network.framework's, opened as a whole connection

The owner, 2026-12-17. Decision 65 makes TLS the host's, shaped like
`SSLEngine`: bytes from the network in, bytes to send out. Apple's current
TLS, Network.framework, takes no such shape: it does TLS only on connections
it opens itself and cannot upgrade one already open. The one Apple API with
that shape, Security.framework's SecureTransport, is deprecated and stops at
TLS 1.2. Carrying a TLS of JEBOL's own would undo decision 65.

So on iOS a secure connection is opened by Network.framework as a whole, with
TLS 1.3, the system's trust and App Transport Security, as the phone's other
apps have them. The `tls` scheme keeps what a script sees; beneath it, where
the host cannot run a `SecureSession`, the connection is the host's secure one
rather than a tcp port with a session over it. Upgrading a connection already
open, as SMTP's STARTTLS and POP3's STLS do, is refused on iOS with an error
that says so.

How it is built, 2026-12-18:

- **The core's `WholeConnectionTls`** is the `SecureTransport` of a host that
  opens TLS itself. `tls-client` registers its host, port and check; the next
  `NetworkPort.connect` to that port claims the registration and opens the
  secure connection instead of a socket. The session passes bytes through
  untouched, opens at `begin`, and at `begin` reports a mistrust or a failed
  handshake with the reasons the desktop gives. A session nobody claimed is an
  upgrade and is refused. A listening server needs its identity before it
  listens, so `prot-tls.reb` calls a fifth native, `tls-listen`, just before
  it opens its tcp port; `SecureTransport.prepareServer` does nothing on a host
  that runs TLS itself.
- **The core carries a certificate authority**, `CoreCertificateAuthority`: a
  DER and X.509 reader and a path builder, checking RSA (PKCS #1 and PSS) and
  ECDSA on P-256, P-384 and P-521 with the core's own code. It judges every
  case `JavaCertificateAuthority` judges and must agree with it: both run the
  same tests. iOS cannot list its system's roots, so when no path reaches an
  authority JEBOL was given, it asks `SecTrust` with the basic X.509 policy.
- **A server's identity reaches Apple as a PKCS #12** the core writes: the key
  shrouded with PBES2 (PBKDF2 over HMAC-SHA256, AES-256 in CBC), the
  certificates in plain bags and a SHA-256 MAC. Apple imports nothing from a
  PKCS #12 whose key bag is bare, and a process outside an app has no keychain
  to add a key to.
- **On iOS each secure connection is pumped through a socketpair**, so
  `NativeSockets` polls it as it polls a socket. Network.framework's verify
  block waits for the core's check to run on the script's thread, and its
  ready, verify and failed events reach that thread through one pipe.
  `ios/run-tls-checks.sh` runs `tls/whole-connection/checks.r3` in the
  simulator; on the JVM a relay plays Network.framework's part and runs the
  same script.

## 92. iOS apps are packaged as Android's are, over a runtime framework

The owner, 2026-12-19: "android generates right? we should follow the same
approach as there". `packageIos` makes an app of one's own from the same
`app.reb`, the way `packageAndroid` does (decision 78):

- **The runtime is a library.** JEBOL's Swift and `jebol.a` are
  `JebolRuntime`, a framework target in `ios/app/Jebol.xcodeproj`, built
  with library evolution so another project's Xcode can link it, as an app
  links Android's AAR. `ios/runtime/` holds its sources and xcconfig;
  JEBOL's own app is a thin `@main` over it, with every hosted and UI test.
  The engine's C header reaches Swift as a module, `JebolEngine`, imported
  implementation-only, so a framework's interface names nothing of it.
  `./gradlew -p ios assembleRuntime` archives it for the simulator and a
  device and makes `JebolRuntime.xcframework`. The root build takes `ios/`
  in on a Mac with Xcode, as it takes `android/` in where there is an SDK,
  and `jebol-devtools` then carries the XCFramework, and only then.
- **A packaged app runs its own `app.reb`.** `JebolScene` finds
  `jebol-app/app.json` in the bundle; with it, the scene runs the entry full
  screen with none of JEBOL's controls, and without it, it is JEBOL's own
  screen. The engine is given the folder, the colour and the look before it
  starts (`jebol_engine_carry`), lays the app's store over the carried files
  (`LayeredFiles`) and declares the colour and look, as the desktop's
  packaged app does.
- **`generateProjects` writes `ios/` once**, the developer's from then on:
  `App.xcodeproj`, `Sources/App.swift`, `Info.plist` with placeholders, and
  `carry-jebol.sh`. The project names nothing of the app: `packageIos`
  fills the `Info.plist` into `build/jebol/ios/` and passes that folder to
  `xcodebuild` as `JEBOL_WORK`, as `packageAndroid` passes `jebol.work`.
  The script copies the framework slice for the platform, the app's files
  and its icons into the bundle.
- **Each use becomes its usage string and background mode**: Apple's keys,
  the same ones macOS reads, and the `location` mode for `location always`.
  The background refresh and continued-processing identifiers are permitted
  under the app's own identity. The runtime refuses a use the app does not
  declare with `no-service`, before iOS is asked, as Android refuses an
  undeclared permission: without its string iOS ends an app that films and
  never shows a location prompt, and without its mode it ends one that keeps
  location in the background.
- **The icons are loose PNGs named in `CFBundleIcons`**, drawn opaque on
  the app's colour, rather than an asset catalogue, which would need a file
  reference in the generated project to a folder the packager writes.
- **A dev build is a simulator `.app`; a release build is a device `.ipa`**,
  archived and exported with the developer's team from
  `ios-signing.properties` or `JEBOL_IOS_TEAM`. Without a team it refuses,
  naming both, as a release Android build with no key does. No release
  build is made here (decision 90): the refusal is tested, a signed
  archive is not.
- **Extensions are not carried yet.** The runtime is compiled once, so an
  app's `requires` adds nothing on iOS, as on Android for an extension with
  no Android build: a script that imports one fails as it would anywhere the
  extension is absent.

`iosTests` runs `iosPackagingTests` over a test app, then packages the
example app in `examples/an-app-of-ones-own`, installs it in the simulator,
and runs Android's three `AnAppOfOnesOwn` tests against it. The example's
printing is read from the unified log by `ios/script-log-server.py` on the
Mac, which the UI tests ask over http, as Android's read logcat.

## 93. iOS is the most experimental of JEBOL's platforms, and done for now

The owner, 2026-12-19, after using the packaged example in the simulator:
"let's just chalk this one up as 'more experimental' than any of the other
approaches, and consider it done, for now". The core reaches iOS as Java
compiled to C by TeaVM, a route no other platform takes and that nothing
outside JEBOL is known to have taken, and it has run only in the simulator
(decision 90). So iOS is labelled experimental wherever a platform is
listed, and no further iOS work is planned until the owner asks: running on
a phone (a free Apple ID's signing, renewed by each build, is enough for an
unattended device; the owner will not pay for a developer account),
carrying extensions, and lowering the floor below iOS 17 are each its own
goal if it comes.

## 94. Bound words remember their slot position

Binding already searched the context to share the canonical spelling. Keep
the position from that search too. Adding fields only appends slots. Reads,
assignments and operator lookahead can go straight to the slot and still
see a replacement value or a change in protection. Rebinding computes a
fresh position. Implicit `self`, a name inherited from a parent and a name
declared later still use lookup by name.

R3's `Get_Var` in `c-frame.c` uses the index in the current call. JEBOL's
binder used to register names in hash order. A function taking `z a` could
declare `a` at position zero and pass `z` there. The function now registers
its declarations in the same order used to build the frame. An annotation
that takes no slot comes last. A recursive call uses the innermost active
frame and checks that the name at the position matches. On a mismatch it
looks up the name. A function with no active call still raises `not-defined`.
Closures keep their separate frames.

### Measuring an interpreter change

Build `jebol-full` with `./gradlew :desktop:fullJar`, save a copy
under `spikes/`, make one change and rebuild. Run
`python3 scripts/timing.py examples spikes/before.jar build/libs/jebol-full-3.22.5.jar`.
The optional last argument is an even number of pairs, eight by default.

Each process loads the data before starting its timers. A batch builds four
indexes of set-words in the fourteen demo sources, exports the 1,568 Material
colour rows to JSON once or builds four Soundex indexes of the vocabulary
in the first chapter of *Alice's Adventures in Wonderland*. The script
checks each batch's final output length and SHA-256 against R3 outside
the timed interval.

Each pair starts two fresh JVMs, alternating which jar runs first. The
script discards five warmup rounds and takes the median of the next five
for each job. The saving is the median of the percentage changes within
pairs, so it can differ from the percentage change between column medians.
The tests check behaviour. They impose no wall clock limit on a speedup.

On 2026-12-20, two runs of eight pairs and one of sixteen compared the
previous jar with the slot change and the accompanying simplifications.
The last run also included a Windows drive fix outside the measured path.
Times are milliseconds per batch on Linux x86-64, JDK 25. Each output
matched R3 3.22.5. The R3 column gives the range of the three reference
medians.

| Job | R3 | Before | After | Median time saved | Faster pairs |
| --- | ---: | ---: | ---: | ---: | ---: |
| Index the demo sources | 7.89–8.05 | 69.22 | 67.35 | 2.14% | 27/32 |
| Export the palettes | 14.12–14.60 | 124.90 | 121.72 | 2.44% | 30/32 |
| Index the chapter by sound | 9.63–9.67 | 76.38 | 72.74 | 4.12% | 30/32 |

An earlier build with just the slot work saved 3.18%, 2.93% and 2.95%
over eight pairs. Comparing the old jar with itself over sixteen pairs
gave median savings of −0.28%, −0.42% and −0.36%, with individual pairs
up to 5.59% apart. We kept every pair in the comparison above, including
one in which all three jobs took 12% to 23% longer. The repeated wins
support keeping the change. The size of the gain is less certain.

## 95. What the evaluator keeps for a call

R3's `Push_Func` in `c-do.c` saves the word that selected the function
before it gathers arguments. An argument can replace the call in the
running block or change a path in place. Looking up the word by position
when reporting an error would then name the replacement. Keep the word
already selected, including the segment before any refinements. Keep the
position for NEAR and read the spelling only for an error, a trace or a
stack inspection. Argument checking takes the call itself, which also
lets it mark the call as entered without allocating a callback.

In `n-control.c`, DO marks certain function results for evaluation.
`c-do.c` gives the new call its datatype as a name. For example, an
argument error in `do :copy` names `action!`. JEBOL used to name `copy`.
The evaluator now checks whether the result is a function before asking
the native whether it can do this. DO retains that behaviour under a
different name, spec or refinement, including when APPLY dispatches it.
An ordinary block returning a function still delivers it as data.

Each frame holds its innermost waiting call. Each such call links to
the one it interrupted, so completing a call restores its caller before
invocation. Empty frames need no deque or backing array. When an operator
has no left operand, the evaluator still distinguishes a chain of
assignments from a waiting function argument.

On 2026-12-20 we compared each change with the preceding build on Linux
x86-64, JDK 25. Each cell gives the median time saved and the number of
faster pairs out of twelve, using the jobs and checks in decision 94.

| Change | Demo sources | Palette JSON | Soundex |
| --- | ---: | ---: | ---: |
| Defer reading the call name | 2.20% (8) | 0.84% (9) | 3.42% (9) |
| Check DO's behaviour only for function results | 0.37% (8) | 1.14% (9) | 2.74% (10) |
| Link waiting calls | 1.80% (10) | 1.11% (9) | 2.75% (8) |

The smallest change, 0.37% on the demo sources, is within the variation
seen comparing a jar with itself. We kept the DO change for its behaviour
through wrappers and the gains on the other two jobs.

We also ran sixteen pairs comparing the build from decision 94 directly
with all three changes together. The same workloads ran at different
speeds at different times of day, so only times from the same comparison
belong together. All outputs matched R3 3.22.5.

| Job | R3 ms | Before ms | After ms | Median time saved | Faster pairs |
| --- | ---: | ---: | ---: | ---: | ---: |
| Index the demo sources | 7.83 | 63.62 | 60.36 | 4.75% | 15/16 |
| Export the palettes | 13.73 | 116.58 | 111.29 | 4.70% | 14/16 |
| Index the chapter by sound | 8.99 | 69.84 | 65.85 | 6.19% | 15/16 |

In a separate measurement, four fresh JVMs per build ran
`scripts/examples.r3` through `Repl.runCommandLine`. The median increase
in `ThreadMXBean.getCurrentThreadAllocatedBytes()` over the entire run,
including startup and warmup, was 6,877 MB before these changes, 6,799 MB
after deferring names, 6,838 MB after changing DO and 6,551 MB after
linking the calls. Linking alone reduced allocation by 4.2% against its
immediate predecessor. This counts bytes allocated on the calling thread
over time. It does not measure peak heap use.

## 96. Where the interpreter spends time after binding words to slots

We used the three jobs and paired measurements from decision 94 on
2026-12-20, Linux x86-64, JDK 25. Each trial compares two builds differing
in the named change. The figures follow the order of the jobs in the
table below. These medians describe these scripts on this JVM. Small
differences can change sign between runs.

In the last two seconds of a Java Flight Recorder run of the examples,
the top frame in 148 of 1,594 execution samples was `BlockStorage.at`.
Only five ended in `SlotTable.findPosition`. Samples can attribute inlined
work to a caller, so we measured each candidate on the examples too.

**Name lookup.** We tried a table of integer positions with linear probing
and full string equality. It saved 2.29%, 1.38% and 2.12% in eight pairs.
Repeating those eight gave 0.10%, 0.10% and −0.78%. Across all sixteen,
the table won 10, 10 and 8 pairs. Keep the existing map. The repeat gave
too little evidence to justify maintaining a second hash table.

**Operator lookahead.** A pending call can rewrite the next word or
turn it into an operator. We tried carrying the slot only when no call,
result sink, trace or interruption check could intervene. Over eight
pairs the jobs took 0.02%, 0.94% and 2.62% longer. We dropped the cache.

**Argument delivery.** The evaluator passes a value directly. A null
internal result stops delivery. REBOL's `none` and `unset!` are still
values. Checking a parameter or an operator needs no new Optional or
capturing lambda. The trial saved 3.50%, 2.07% and 5.77% over eight
pairs. The slot table experiment was present on both sides of this
comparison and the block storage comparison.

**Block storage.** A `Value[]` holds the cells and a separate length
limits access to the live part. A splice shifts the suffix once, removal
clears the last reference, and snapshots stay immutable even when the
block grows. In ten pairs this saved 2.51%, 1.39% and 2.82%. Each job
was faster in eight pairs.

**Dispatch.** After those changes and restoring the original slot map,
only 10 of 1,649 execution samples ended in `takeOneStep`. The JDK 25
pattern switch uses type tests. We tried a tag supplied by each value
and verified with `javap` that the resulting bytecode used a
`tableswitch`. Over eight pairs the jobs took 1.29%, 0.01% and 1.90% longer.
Keep the pattern switch.

**Call arguments.** In that same profile about 473 MB of the 4,423 MB
of sampled allocations came from building consuming parameter lists,
compared with 117 MB for evaluator frames. The common call now keeps
one or two arguments in the call itself. A larger call takes an array
sized for its arguments. The evaluator reads the parameters once and
uses them directly when every parameter consumes a positional argument.
Refined calls still gather in path order and supply in declaration order.
The immutable list handed to a native can outlive the call. Over ten
pairs this saved 7.75%, 5.33% and 15.34%, winning 9, 10 and 10 pairs.

**Frame reuse.** We separately tried recycling the evaluator's private
frames, clearing their references and flags before reuse. A function's
locals still had to be fresh because a closure can keep them alive.
Over ten pairs the jobs took 2.97%, 3.34% and 2.04% longer. We kept
allocating frames and letting the JVM reclaim them.

**Together.** We compared the build from decision 95 (`958ca0ea`) with
the build keeping direct delivery, array storage for blocks and smaller
calls. Every batch matched R3 3.22.5 in length and SHA-256 digest. The
times are medians in milliseconds per batch. We computed the percentage
saved within each pair, then took the median of those percentages.

| Job | R3 | Before | After | Saved | Faster pairs |
| --- | ---: | ---: | ---: | ---: | ---: |
| Index the demo sources | 7.40 | 60.02 | 53.07 | 12.39% | 16/16 |
| Export the palettes | 13.46 | 111.70 | 99.59 | 10.04% | 16/16 |
| Index the chapter by sound | 9.01 | 65.53 | 52.96 | 18.82% | 16/16 |

We repeated the allocation measurement from decision 95 in four fresh
JVMs per build. Over the whole script, including startup and warmup,
the calling thread allocated a median of 6,555 MB before and 4,989 MB
after, down 23.9%.

## 97. Avoiding repeated copies in FOREACH, string comparisons, calls and PARSE

The profile after decision 96 pointed to repeated work inside loops.
We used the same three jobs on Linux x86-64 with JDK 25 on 2026-12-20.
Each trial below compares one change with the preceding build we kept.
The figures are median percentages of time saved within pairs, in the
order of the jobs in the table. The allocation estimates for individual
methods come from the last two seconds of Java Flight Recorder samples
on the main thread. They show where memory went during that interval.
The whole-script totals below come from the thread's allocation counter.

**FOREACH.** The body can replace a cell, truncate the block or append
to it. We used to take another snapshot of the whole block after every
round. Copying a block of n cells n times made the walk quadratic even
when the body did constant work. A private view now reads the current
length and the cells it needs from the supplied position.

We also found a difference from R3's `Loop_Each`. If a row lacks its last
field, that name gets none and the read position stays at the tail. Moving
on once for the missing field skipped the first cell the body appended.
The loop now advances once per cell taken, with one step for a round of
set-words alone. Over eight pairs the live walk saved 2.25%, 0.09% and
2.46%. Palette export was faster in only four pairs. In the last two
seconds of the earlier profile, about 212 MB of sampled allocations
came from block snapshots in FOREACH. That path is gone.

**String comparisons.** Comparing two labels in a set operation built
two Java strings from their code points. We now compare the remaining
lengths and read each pair of code points directly. When they differ
we compare their upper-case forms converted back to lower case, as
in Java's case-insensitive comparison. The strings can still change
through aliases between comparisons.

In the first eight pairs source indexing saved 23.80%, while palette
export and Soundex took 3.25% and 4.33% longer. We repeated the trial.
Across all sixteen pairs source indexing saved 25.85%, while palette
export and Soundex took 2.96% and 2.04% longer. Adding one batch of
each job within a pair gave a median saving of 4.52% and 15 faster
pairs. We kept the change for the consistent gain on source indexing.

**Argument types.** The evaluator now passes the collection of enabled
refinements to the type check. It looks up each argument by index and
stops when it has checked the last one. The same test for an enabled
parameter serves gathering, checking and filling the frame. Calls made
through APPLY still check arguments supplied directly. Over eight pairs
this saved 5.20%, 1.78% and 3.66%. The sampled allocations attributed to
`checkArgumentTypes` fell from about 180 MB to zero.

**Finding the next parameter.** For a call with up to two arguments we
can look for the parameter directly, first among the positional parameters
and then under each refinement as written. A longer call still records
the order once, as does a call that needs to rearrange arguments for
delivery. The direct lookup saved 2.10%, 1.82% and 0.20% in eight pairs.
Soundex was faster in four pairs. Sampled allocations for building
parameter lists fell from about 195 MB to 26 MB.

**PARSE.** The parser used to copy every alternative into a separate
list before trying the first. It now finds the next bar and tries that
part of the existing rule list. With no bar it uses the list directly.
On failure each alternative starts at the same input position. When
the rule following THEN fails, R3 skips one further alternative. A third
can still match. We corrected the spec to say so.

Over eight pairs this saved 0.04%, 4.24% and 2.87%. Source indexing was
faster in four pairs and palette export in all eight. Splitting the
alternatives accounted for about 167 MB in the earlier sample. Taking
views in `matchSequence` accounted for about 30 MB afterwards.

**Together.** We compared all five changes with `386c1d20` using
`scripts/timing.py examples` as in decision 94. Every batch matched
R3 3.22.5 in length and SHA-256 digest. The times below are medians
in milliseconds per batch. The percentages are medians of the savings
within each pair.

| Job | R3 | Before | After | Saved | Faster pairs |
| --- | ---: | ---: | ---: | ---: | ---: |
| Index the demo sources | 8.46 | 54.63 | 36.30 | 33.31% | 16/16 |
| Export the palettes | 13.93 | 104.08 | 92.96 | 10.03% | 16/16 |
| Index the chapter by sound | 8.98 | 54.84 | 49.75 | 9.38% | 16/16 |

Using four fresh JVMs per build as in decision 95, the calling thread
allocated a median of 4,986 MB before and 3,387 MB after, down 32.1%
over the entire script including startup and warmup.

## 98. A booted interpreter is not copied

Goal 25 proposed booting one interpreter per test process and handing each
test a deep copy, provided the copy came in clearly under about 15ms. It does
not, so nothing was built.

Measured on the development machine with the shipped jar, by a walk and a
copy of the object graph from `Interpreter`:

| | Time |
| --- | ---: |
| A warm boot | 35 to 50 ms |
| A deep copy by reflection of everything a booted interpreter reaches | 36 ms median, 32 ms fastest |
| The identity map and allocations alone, for the same number of objects, copying no field | 12 ms |

A booted interpreter reaches about 228,000 objects of 551 classes and holds
about 8 MB. Any copy that keeps aliasing needs an identity map over all of
them, and that alone is most of the 15ms. Only 19 of the objects are lambdas,
so a copy is possible in principle. The copy that was timed was not correct,
though: a script on it raised `+ does not allow integer!` and then failed with
a `ClassCastException`, which suggests a shared marker object was duplicated.
Making it correct would mean checking every class for objects that must stay
shared.

A first attempt wrote fields through `jdk.internal.misc.Unsafe` and crashed
the JVM in G1's remembered-set scan with an address outside the heap. That was
the spike's own raw writes, not JEBOL.

The largest avoidable kind of object found was a `HashSet<Integer>` of line
breaks in each of the 17,889 blocks. Shrinking the boot was judged not worth
pursuing: most of a boot is evaluating the library rather than allocating,
so it would save a few milliseconds a boot. Goal 25 was deleted.

## 99. Everything only R3's Bulk product has is optional

Owner's call, 2026-12-22: "all bulk should be optional". It extends decision
74, which moved the six compressors, to everything else R3's Bulk product
builds in and its Core product leaves out: protocols, codecs, natives,
checksums, ciphers and devices.

It came from the security review. `prot-mysql.reb` was in the core jar, so
every platform carried a database client with known holes, while
`./r3-core` holds only the address to download it from.

The PDF codec is included, which replaces the earlier view of it as a core
function. The separate `jebol-pdf` jar of goal 12 is unaffected, except that
its commands join a module the core will no longer carry.

**How a part carries one of Rebol's files.** The part keeps the file at the path
the core would, `org/jebol/mezz/`, and names an `OptionalLibraryFile` in
`META-INF/services`: the file, and the core's file it loads after.
`LibraryOrder` puts it there, two after the same file going by name, so the
classpath's order does not matter. It may name another part's file instead, as
`codec-image-ext.reb` names `codec-image.reb`. A part stops the boot if this build
does not load the file it loads after, if the core already loads the file it carries, or if
that file is missing from its jar. `ORDER.txt` lists the core's files alone, and
one of those that is missing stops the boot too. It used to be skipped without a
word.

**How a part carries natives.** It names an `OptionalNatives` in
`META-INF/services`, which gives the part's name, makes its natives, and lists any
names it adds to a block of `system/catalog`: `resize` brings the filters. The
core registers them as its own, after its own, in the order R3's files declare
them, so `system/catalog/natives` lists what R3's does in R3's order, and without the part the word has
no value, as in `./r3-core`. Their specs stay in the core's `gen-natives.reb`,
which is one of Rebol's files, so a part's native reads its declaration there.

`form-oid`, `png-filter` (`filter` and `unfilter`) and `image-natives` (ten,
from `hsv-to-rgb` to `blur`) are parts of this kind. `image` is not among them:
R3 builds it with the image codecs.

**How a part carries a codec written in Java.** It names an `OptionalCodec`, its
name and what it does. The core gives it a handle in `system/codecs` beside
`text` and `markup`. QOI is the one there is.

**How a part carries checksums or a base.** `checksums` names an
`OptionalDigests`: MD4, RIPEMD-160 and the four SHA3 sizes, each with the block
its key is padded to. The core adds them to `system/catalog/checksums`, to
CHECKSUM, to the checksum port and to RSA's hashes. `bases` names an
`OptionalBase` for 36 and one for 85. The core still knows all these names, so
without the part CHECKSUM, ENBASE and DEBASE raise `feature-na` and a checksum
port raises `invalid-spec`, as `./r3-core` does. RSA asked for RIPEMD-160
returns none, where `./r3-core` pads another way (entry 259 of
`docs/rebol-findings.md`).

The digests are JEBOL's own Java, so the part works on any host. The
hosts' own SHA3 is no longer used. A host still brings MD5, SHA-1 and SHA-2.

**How a part carries ciphers or curves.** `ciphers` names an `OptionalCiphers`,
which lists its ciphers and makes RC4 keys: DES, ARIA, Camellia, ChaCha20,
ChaCha20-Poly1305, RC4, and AES in the CBC and CCM modes. `curves` names an
`OptionalCurves`, three Koblitz and three Brainpool. The core keeps AES in ECB and
GCM, the five NIST curves and the two exchange curves, as R3's Core does. Both
lists in `system/catalog` name only what is carried. Without the part a crypt port
raises `invalid-spec`, RC4 raises `feature-na` and ECDH/INIT returns none.

PKCS#12 files still open in the core: that reader uses the core's own AES. Two of
Rebol's codecs do less without `ciphers`. An encrypted PPK key does not open, since it
needs AES-256-CBC. The SAFE codec uses ChaCha20 where it is carried, so a `.safe`
file saved on a desktop does not open on a phone.

The crypt port was rewritten for this move, because the old one asked each cipher
for whole messages. It now follows R3's step by step (entry 260 of
`docs/rebol-findings.md`), and `ecdsa/sign` puts a new key in its handle as R3's
does (entry 261).

**The image codecs are one part, and Android and iOS carry it.** `image-codecs`
holds the `image` native, QOI, and Rebol's `codec-image.reb` and
`codec-image-ext.reb`. The phones have it because
`examples/an-app-of-ones-own` saves the camera's photo with `save %photo.png` and
`docs/device.html` teaches it. The classes that turn bytes into pixels are behind
`ImagePort`, and each host has its own. The GIF, BMP and PNG code that several
hosts share is in the part too, since nothing calls a host's `ImagePort` without
it. The desktop compiles against the part and runs without it. `blend2d` reads QOI through the part, as `extensions/brotli` uses
`optional/brotli`.

**A scheme's Java comes from its part.** `midi` carries `sys-ports-midi.reb` and names
an `OptionalSchemeActor`, which gives the scheme's name and makes what answers its
port's actions. `sys-ports-midi.reb` loads into `sys`, so a part's file takes the
group of the file it follows. The core keeps the port spec in `system/standard`, as
R3's Core does, and the `MidiDevices` host port. iOS carries the part and Android
does not, having no MIDI adapter: `open midi://1` raises `no-scheme` there, where it
said the service was unavailable.

**The GUI needs `delect`, so everything that opens a window carries it.** The
part holds the word alone. The Java that reads a dialect stays in the core, because
DRAW and EFFECT read their blocks with it. `r3-gui.reb`, in the `view` part, calls the
word, so a build with `view` and without `delect` raises an error for VIEW of a
layout, while VIEW of a gob or an image works.

**`view` is the window functions and the GUI, and every platform carries it.** It
holds `request-color`, the six functions of R3's `window.reb`, `zoom-window`,
`size-text`, `caret-to-offset`, `offset-to-caret`, `material-scheme` with Google's
colour code, `view-funcs.reb`, `r3-gui.reb` and `jebol-material.reb`. They are
commands, not natives, so `system/catalog/natives` does not list them: an
`OptionalNatives` makes them in `makeCommands`, which is given the host's granted
services. Without the part the words have no value and the `font` and `para`
templates of `system/standard` are none, as in `./r3-core`. The form that
REQUEST-PASSWORD and INPUT draw on a screen is in the part too. Without it they do
what they do on a host with no display: ask the platform's own dialog, and read the
console.

These stay in the core. `map-event`, `map-gob-offset`, `request-file`, `request-dir`,
`request-password` and `browse` are in R3's Core. So are GOB!, EVENT! and
`system/dialects`. The screen's host port and the Java that paints a gob stay as
well, since each platform's own code and `to image!` of a gob use them.
The tests of the GUI are in `optional/view`, and Android runs them from there.

**The refusals recorded from R3 stay in one table each.** The core runs the rows
whose word it has and a part runs those of its own natives. Each side states how
many it expects, so a row cannot fall between them.

**A part may need another.** `xml` needs `html-entities`, as its header says, and
IMPORT raises an error without it. `swf` reads an LZMA movie only with `lzma`, and
`pdf` reads a filtered stream only with `png-filter`. `ico` and `bbcode` read
pictures with `image-codecs`. The assertions of Rebol's suite that need two parts name both in
`needs-an-optional-part.txt`, and the first one's project runs them.

**What a script sees without the part.** `system/modules` has no entry for the
module and IMPORT raises `cannot-open`, as decision 61 has it for anything left
out. This differs from `./r3-core`, whose table holds the address IMPORT would
download from. The scheme answers `no-scheme`, as `./r3-core` does.

**What carries them.** `jebol-full`, the site and iOS carry every part, and
Android every part but `midi`, which nothing there answers. For two days the
phones carried only `image-codecs`, `delect` and `view`, to stay small; all of
them add 515 KB to a 7,199 KB debug APK. The Android and iOS builds read the
folders under `optional/`, so a new part reaches both. The site gains nothing from `mysql`, `daytime` and `whois`, since a page has
no TCP, but one rule for the site is simpler than a list.

**`prebol` is stored at boot.** It used to be served by address, as `httpd` is.
R3's Bulk stores it with the delayed modules, and now so does the part.

**The core is held to it by a test.** `what-only-r3-bulk-holds.tsv` lists the 174
entries by which `./r3-head` exceeds `./r3-core`, written by
`scripts/what-bulk-adds.py`, and `WhatTheCoreHoldsOfR3sBulkFromTheSourceTest` fails
if the core holds any of them. R3's Linux builds have no view, audio or MIDI, so
`TheCoreHoldsNoViewFromTheSourceTest` and
`TheSchemesRebolDeclaresFromTheSourceTest` check those two that JEBOL has.

## 100. Two jars, core and full, with the extensions beside them

**The desktop builds `jebol-core` and `jebol-full`, as R3 builds Core and Bulk.**
Core is the interpreter and the command line. Full adds every optional part
(decision 99) and the page `--screen=web` serves. Each starts with `java -jar`
and has no dependencies. There is no jar under the old name, `jebol-3.22.5.jar`.

**Neither has an extension inside.** The one jar before them carried the nine of
R3's extensions JEBOL ports (decision 58). R3 has none in either product: IMPORT
downloads them. JEBOL downloads nothing, so each is a jar put beside JEBOL's. This
replaces what the amendment to decision 58 says of the shipped jar. The site keeps
the nine, since a page has no way to add a jar.

**A jar put beside JEBOL's is found with no option.** `java -jar` ignores `-cp`, so
both manifests name JEBOL's own extensions' jars in `Class-Path`, straight beside
the jar and in a folder of the extension's name, `jebol-sqlite/jebol-sqlite.jar`.
Java passes over a name with no file. The folder form keeps an extension with the
libraries its own manifest names. Only JEBOL's own names are listed, so any
other extension still goes on the class path.

**IMPORT of one that is absent names its jar.** `cannot-open` carries "module not
found: it is an extension, in jebol-brotli.jar". The names are `jebol-extensions` in
`sys-load.reb`, and `TheTwoJarsEndToEndTest` holds them to the manifests.

**An app has the extensions it requires and no others.** `requires` in `app.reb`
is checked against the platform before anything is made: a desktop can have them
all, the web all but Postgres and Vault, Android SQLite alone and iOS none. A site's
program still has ten compiled in. Its `app.json` names those required, and the
worker reads it before it makes the interpreter and adds only those, so an import
the app forgot to declare fails on every platform alike. A site built from a plain
folder with `assembleSite` says nothing of them and has them all.

**An app says which it runs on.** `product: core` or `product: full` in `app.reb`,
full when it says nothing. A desktop package carries that jar, an Android one
leaves the parts' jars out for core, and a site takes one of two programs: core's
is 1,677 KB smaller, 449 KB compressed. The `brotli` and `blend2d` extensions call
the code of the `brotli` and `image-codecs` parts, so core's site program has that
code without the service files that would switch the parts on. On a desktop those
extensions bring the parts' jars with them, and `compress` gains `br`.

An iOS app links one of two finished runtimes, `JebolRuntime.xcframework` built
with the parts and without. Core's engine is 6,275 KB smaller out of 54,028 KB.
Building one for each app instead would add TeaVM and every jar to what a
packager needs. It would be worth that to give an iOS app an extension with Java
in it, and none of JEBOL's has an iOS build yet. The two
runtimes, for the simulator and a device, and the packaging tests take three
minutes on a Mac together.

**An extension that is REBOL alone goes in as a file.** An app keeps the module
beside its script and imports it by file name, `import %lib/greeter.reb`, on every
platform. `requires` is for JEBOL's own.

**The interpreter alone is `jebol-interpreter`.** It is what Android, iOS and the
web are built from, and was called the core jar before there was a `jebol-core` a
person runs.

**What its security review settled,** 2026-12-23:

- *A name in `requires`* is a word from JEBOL's own list. A path, a string or an
  address is refused before anything is made (`AppRebIsReadTest`). The jars come
  out of `jebol-devtools` itself, so no repository is asked and none can answer
  with another's.
- *A library that comes with an extension* is pinned by SHA-256 in
  `libraries.sha256`, and a jar that differs stops the build. None of the eight had
  a vulnerability osv.dev knows of on that date (`scripts/known-vulnerabilities.py`).
- *A name JEBOL supplies cannot be taken.* An extension named like a carried
  module or an earlier extension is `already-used`. `jpackage` puts every jar in an
  app's folder on the class path, ahead of `jebol-sqlite.jar`, but the main jar's
  manifest comes first, so JEBOL's own is the one installed
  (`ExtensionsFromTheSourceTest`, `TheTwoJarsEndToEndTest`).
- *An extension that is absent* when the app runs names its jar and nothing is
  fetched (`TheTwoJarsEndToEndTest`).
- *A script the app carries cannot be replaced* through its store. A file name from
  outside could otherwise have put a `main.reb` there to run at the next start, and
  an old copy would have outlived the app's update (`AStoreOverCarriedFilesTest`).
  Other files still can be. An app cannot update its own scripts this way.
- *An Android app asks for* the network, starting again after a restart and what
  `uses` names; SQLite adds nothing (`TheAndroidPackageTest`).
- *A signing key kept in the app's folder* was put into every package, a website
  included, and the guide's own command makes one there. Keys and `.env` files are
  now left out (`TheWebPackageTest`).
- *What stays with the person who runs it:* either jar loads an extension's jar that
  is beside it, and that jar is Java with the user's own rights. Keep JEBOL in a
  folder that others cannot write to, not a downloads folder.

## 101. An app is reloaded by running it from its url again

**A dev session serves the app's folder over http to this machine and runs it from
there.** The files an app asks for are then known, so those are what is watched,
and nothing about the folder has to be declared. The session needs what a script
from a url needs anyway: its own files found beside it (`AUrlScriptFindsItsOwnFilesAtItsUrl`
in `spec/repl.allium`). It is `jebol-dev.jar`, a jar of its own that starts with
`jebol-full.jar` beside it, so neither shipped jar carries the server, the watcher
or the session. What runs an app again in one process, and url files and closing,
which every host can use, are 31 KB in `jebol-full`.

**A reload starts the script afresh.** Nothing it held is kept. The old
interpreter is closed, which closes its ports, tasks and connections, and a new one
runs in the same process with the same terminal and the same windows. Keeping
values across a reload was left out: which of them still fit the changed code is
the app's to know, and an app that is slow to get back to where it was can save
and read its own state.

**Every changed script is read before anything is stopped.** A script with a
missing bracket is the usual state of a file being written, so its error is shown
and the app that runs is left alone.

**A change is known by its contents.** An editor may write a file twice, or replace
it with the same bytes. A checksum of what the app last read says whether it
changed, not the file's date. A file the app writes is not watched, or an app that
saves its settings would start itself again for ever.

**A run is stopped where the evaluator already checks whether to stop.** That is the
check a host's cancel and time limit use, and where a breakpoint will pause. A wait
for a person, in `input`, a file chooser or a web page's reply, is given up, and
its answer never reaches the script (`AnAnswerGivenUpNeverReachesTheScript` in
`spec/embed.allium`). A run inside `call/wait` ends when that program does.

**SECURE judges a file by where it is.** One read from the script's url is not this
machine's, so the `net` rule judges it when it is fetched and the `file` rule is
not asked. Before this, the default policy refused an https script its own files
whenever the command was given outside the home folder. This machine's own files,
and every write, stay under the `file` rule. A script this machine serves over http
has the folder the command was given in, as a script file does. One from another
machine has no folder.

**Other users of the machine can read what is served.** It listens on `127.0.0.1`
alone and refuses a request whose `Host` is not this machine's, which keeps out other
machines and web pages, but another person logged in here can ask for a file by name.
Hidden files and signing keys are not served.

**An app that runs in the browser is reloaded by loading its page again.** With
`--site` the server gives the page and the program from a site `packageWeb` made,
and the app's files from its folder as they are. The page fetches every file its
`app.json` lists before the app starts, so that list is made when the page asks for
it, and a file that joins it is a change. The page is told by a server-sent event,
which a script put into the page as it is served listens for; no site carries that
script. Each page knows which start it was given, so one still loading when a file
changed is told as soon as it listens, and a page left open while the command is
started again on the same port shows the app as it is then. What `app.reb` declares
went into the site when it was made, so a change to it only says so.

**On a phone the app runs from files of its own, fetched at each start.** With
`--android` the server gives the list of what a package would carry, each with its
checksum, and the app fetches those it has not got into the folder Android keeps for
an app's caches. So it behaves as the packaged app does, and runs on when the phone is
unplugged. A script that an alarm or a scheduled job starts later is the fetched one
too. The app opened from its icon forgets what it fetched and is the one its package
carries. The whole package is not installed again for a change, because installing ends
the app and takes seconds, and a save shows in under one.

**The phone is reached through `adb`,** which carries one port of the phone's own
loopback address to the server. It works over USB, over wireless debugging and in an
emulator, and the server still listens to this machine alone. The app is also told
through `adb`: the command that opens an app starts it again, and a problem is
broadcast to it, which only a sender holding Android's `DUMP` permission may do, as
`adb` does. So the app keeps no connection open that would have to be mended. What it
prints is read from the phone's log, which the log keeps while the phone is away.

**A lost connection is mended before the app is started, not only when it is noticed.**
`adb` forgets the port when the connection goes, and a phone can be back before the
command has seen it leave. A start in between finds no server and runs the package's
files, so the port is carried again before every start, and an app that says it found no
server is started once more.

**A release build has none of this.** The app looks at whether it was built to be
debugged, not at whether it was given a port, so nobody can point a released app at
files of their own.

**In the iOS simulator the app is told by the server, as a page is.** The simulator
shares the Mac's network, so nothing has to be carried, and `--ios` gives the app the
server's port as it opens it. The app fetches its files as Android's does and starts
again in place: ending it and opening it again takes two seconds to its window, and
this takes well under one. `simctl` opens the app and stays with it, so what the app
prints is in the terminal, and stopping the command ends the app. This is compiled for
the simulator alone. The build for a device has none of it.

**What a package leaves out is one rule, in the core** (`PackagedApp`): the build
tools and the dev tools share no other jar, and each had a list of its own.

**`runApp` in the build tools is the same command** with the product's jar, the
extensions' jars and the icon laid beside it. It runs in `build/jebol/run/files`, so
what the app writes is kept apart from its own files and read before them, as a
packaged app's is.

## 102. Vault is an extension, and a script asks for its login to be kept good

**The module is a jar beside JEBOL's, written in REBOL.** R3 has no such module, and
the core is what R3's is, so it is not carried inside as `github.reb` is, which R3 has.
As one of JEBOL's own extensions it can be named in `requires`, and `import` says which
jar is missing. It is on the desktop alone: in a browser or on a phone, whoever holds the
device could read what it fetched.

**Nothing renews a lease by itself.** A script does one thing at a time, so a timer would
fire only while the script waited, and would fail where nobody could catch the error. A
session looks at its own token before each request, and `refresh-login` looks at a login's
lease when the script calls it. It asks the server nothing until two thirds of the time
have gone. It returns true when the user and password are new, because only the script
knows which connections were opened with the old ones.

**A login ends with the token it was issued under**, as the server has it, so `ends` is
the earlier of the two, and a session that has signed in again replaces the logins of its
old token.

**A redirect is reported and not followed.** Vault's own client follows one, with the
token. The server it leads to is one the script never named.

**The user and password go to Postgres apart from the url**, in `postgres/open/with`.
Percent-escaping every byte of a password was easy to get wrong, and a url is what
errors, logs and SECURE show.

## 103. The debugger sits in the script's own process and speaks DAP alone

The owner, 2026-12-24: a script can be debugged, traced and stepped through at its
breakpoints.

**There is one interpreter, the script's own.** The core has a watcher: the evaluator
asks it before each value and tells it of each call, result and error. A run that is not
debugged pays for one check a value, the one TRACE makes already. The debugger and the
adapter are carried by the dev tools, so an app that is packaged for release has neither,
but for a website, below.

**The script's thread does everything that touches its values.** It waits when the
debugger stops it, and reads, sets and evaluates what the adapter asks for while it
waits. Nothing needs a lock.

**The Debug Adapter Protocol is the only protocol.** Editors speak it, and bridges from
MCP to it exist already, so an LLM needs nothing of JEBOL's own.

Tried on 2026-12-24 in the real editors, set up as the guides say: VS Code 1.151.1
(`scripts/check-vscode-extension.sh`), and IntelliJ 2026.3 with LSP4IJ 0.31.1, by hand
and through JetBrains' MCP server. In IntelliJ a script stopped at its breakpoint, was
stepped into, out and over, had a word changed and ran to its end. JetBrains' tools that
list a frame's words or set one by its path find none, though the adapter sends them
and the editor shows them under Local and Script; evaluating reads and sets them.

**What a script can count on:**

- It is paused between two values and goes on from there. A native that is running, such
  as WAIT or a long sort, returns first.
- Time spent stopped does not count towards its time limit.
- What the debugger evaluates has the script's own grants and SECURE policy, and a
  protected word stays protected from it.
- A value already handed to a call stays as it was handed over.
- `breakpoint`, written in the code, stops it when a debugger is attached and does
  nothing when none is. It serves code made while running, which has no line to click
  on. R3 has no such word, so only the dev tools have it.
- Code is changed by saving the file, which starts the app again, stopped or not. The
  breakpoints are placed again from the lines asked for and the file as it is then, and
  the editor is told of those that moved. Changing a function's body while stopped is
  possible, since it is a value, and nothing is promised about it.

**The port is off unless asked for, and is for this machine alone,** because whoever
connects can run code as the person who started JEBOL. What does not begin with the
protocol's own header is refused, so a page in a browser cannot use the port.

**On an Android phone the debugger is in the app, in a debug build alone.** The debugger
and the adapter need the core and nothing else, so they are a project of their own that
`jebol-dev.jar` and the app's debug library both carry. The computer names the app's
folder when it starts the app, and the app listens only then.

It listens on a named local socket and not on a port. A port on the phone's own address
can be connected to by any app on the phone, and whoever connects can run code as the
app. The system tells the owner of the other end of a local socket, so the app takes a
connection from `adb` and closes any other. `adb forward` leads a port of the computer to
it, as `adb reverse` leads the dev server the other way.

An app's own files have no path of the computer's, so the phone puts the app's folder in
front of their names for the editor and takes it off again. What a breakpoint is placed
in is the text the phone fetched, which is what it runs.

**In the browser it is done the way a browser debugs JavaScript** (the owner,
2026-12-24). A page's worker has one thread, so the script's own thread answers the
editor. While the run is held it waits for the next message, as it waits when it asks the
page something. While it runs it gives the browser a turn every fifty milliseconds, which
is when a message can arrive. Without that, Pause would do nothing in a loop. Only a page
opened to be debugged does this.

What the editor set up is kept outside the page, in `jebol-dev.jar`, because a save ends
the page's worker and the debugger in it. `RunElsewhere` answers the editor itself about
breakpoints, from the files here, and gives them to each page that opens. It passes on
only what is asked of the run. The page connects to the dev server it was loaded from:
events come down, and answers go up by POST. Each page is given a name nobody can guess,
and only that name is heard, once. The page opened last is the one debugged.

**The iOS simulator is debugged as the browser is.** Its engine has one Java thread, so
the script's own thread answers the editor there too, and `RunElsewhere` keeps what the
editor set up. Each run of the app is a page to the dev server, under a name of its own.
An app that is closed or crashes says no goodbye, so `jebol-dev.jar` closes its page when
it sees the app end. The engine carries the debugger, about 450 KB of its machine code
(under 1 per cent), and only the simulator's build of the app has the Swift that turns it
on.

**An editor may know the app's folder by another name,** through a link, or `/var/tmp`
where macOS has `/private/var/tmp`. Only this machine can tell that two names are one
folder, so it is settled here: `EditorsNames` gives the app the name it knows and the
editor its own. For a phone that needs the messages to pass through `jebol-dev.jar`, so
the editor's port is one of its own (`DebugRelay`) and not adb's.

**A published site carries the debugger and nothing turns it on.** It adds 592 KB to the
program, 175 KB of what a visitor downloads, which is 2.6 per cent. Leaving it out would
take a second program in every copy of the build tools. It opens nothing: it hears only
the page around it, and a visitor can run any code in their own browser as it is.

**A program CALL starts writes to a named pipe when the editor started the script**, on
Linux and a Mac. Standard output is the protocol's, so the program cannot have it. A
pipe of Java's is closed when the program ends, and a program its shell had left running
was killed by that. JEBOL keeps the named pipe open, and writes a mark into it when the
program ends, so CALL/WAIT returns once everything before the mark has been shown.
Windows has no such file, so there CALL/WAIT waits for a program left running too.
