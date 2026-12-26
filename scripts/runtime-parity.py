#!/usr/bin/env python3

import os
import subprocess
import sys
import collections

from timing import CLASSES, OPTIONAL_PARTS, java

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCRATCH = os.path.join(REPO, "build", "runtime-parity")
REBOLS_FUNCTIONS = os.path.join(REPO, "tools", "devtools", "src", "main", "resources",
                                "dev", "jebol", "devtools", "llm", "rebols-functions.txt")

ASKING = r"""
ask: func [w [word!] /local v t s p] [
    either not value? w [
        print [mold w tab "ABSENT" tab "ABSENT" tab "ABSENT"]
    ][
        v: get w
        t: either error? t: try [mold type? :v] ["?"] [t]
        s: either error? s: try [mold words-of :v] ["?"] [s]
        p: either error? p: try [mold spec-of :v] ["?"] [p]
        p: either none? p ["?"] [trim/lines copy p]
        print [mold w tab t tab s tab p]
    ]
]
"""


def run(command, out_path):
    with open(out_path, "w") as writing:
        subprocess.run(command, stdout=writing, stderr=subprocess.STDOUT, cwd=REPO)
    return open(out_path, errors="replace").read()


def rebol_function_names():
    script = os.path.join(SCRATCH, "names.r3")
    open(script, "w").write(
        "Rebol []\n"
        "foreach w sort words-of lib [\n"
        "    if all [value? w any-function? get w] [print mold w]\n"
        "]\n")
    text = run([os.path.join(REPO, "r3-head"), script],
               os.path.join(SCRATCH, "names.out"))
    return [line.strip() for line in text.splitlines()
            if line.strip() and not line.startswith("**")]


def answers_from(text):
    found = collections.OrderedDict()
    for line in text.splitlines():
        parts = [piece.strip() for piece in line.split("\t")]
        if len(parts) == 4 and parts[0]:
            found[parts[0]] = tuple(parts[1:])
    return found


def main():
    os.makedirs(SCRATCH, exist_ok=True)
    names = rebol_function_names()
    if not names:
        print("no function names came back from r3-head")
        return

    body = ASKING + "".join("ask '%s\n" % name for name in names)
    probe = os.path.join(SCRATCH, "probe.r3")
    open(probe, "w").write("Rebol []\n" + body)

    rebol = answers_from(run([os.path.join(REPO, "r3-head"), probe],
                             os.path.join(SCRATCH, "r3.out")))
    jebol = answers_from(run(
        [java(), "-cp", CLASSES + ":" + OPTIONAL_PARTS, "dev.jebol.suite.SweepRunner", probe],
        os.path.join(SCRATCH, "jebol.out")))
    if not jebol:
        sys.exit("JEBOL printed nothing to compare; see build/runtime-parity/jebol.out, and compile it first:\n"
                 "./gradlew :desktop:installDist :desktop:testFixturesClasses")

    absent, kinds, words, specs = [], [], [], []
    for name in names:
        left, right = rebol.get(name), jebol.get(name)
        if right is None or right[0] == "ABSENT":
            absent.append(name)
            continue
        if left is None:
            continue
        if left[0] != right[0]:
            kinds.append((name, left[0], right[0]))
        if left[1] != right[1]:
            words.append((name, left[1], right[1]))
        if left[2] != right[2]:
            specs.append((name, left[2], right[2]))

    print("%d functions asked, from r3-head's own lib" % len(names))
    print("  %4d absent from JEBOL" % len(absent))
    print("  %4d report a different datatype" % len(kinds))
    print("  %4d answer words-of differently" % len(words))
    print("  %4d answer a different spec" % len(specs))

    show = len(names) if "--all" in sys.argv else 8
    for title, rows in (("datatype", kinds), ("words-of", words),
                        ("spec-of", specs)):
        if not rows:
            continue
        print("\n--- %s (%d)" % (title, len(rows)))
        for name, left, right in rows[:show]:
            print("  %-22s r3: %-28s jebol: %s"
                  % (name, left[:28], right[:40]))
        if len(rows) > show:
            print("  ... and %d more (--all to see them)" % (len(rows) - show))
    if absent:
        print("\n--- absent (%d)" % len(absent))
        print("  " + ", ".join(absent[:show]))

    if "--write" in sys.argv:
        differing = {name for name, _, _ in kinds + words + specs} | set(absent)
        with open(REBOLS_FUNCTIONS, "w") as writing:
            writing.writelines(name + (" differs" if name in differing else "") + "\n" for name in names)
        print("\nwritten: " + os.path.relpath(REBOLS_FUNCTIONS, REPO))


main()
