#!/usr/bin/env python3
import re
import subprocess
import sys
from pathlib import Path

from timing import CLASSES, OPTIONAL_PARTS, java

REPO = Path(__file__).resolve().parent.parent
REBOL_SOURCE = REPO / "rebol3-source" / "src" / "boot"
C_DECLARATIONS_KINDS = ("ACTION ", "NATIVE ")
C_SURFACE = REPO / "src" / "testFixtures" / "resources" / "r3" / "c-surface.txt"
JEBOL_SURFACE = REPO / "build" / "jebol-surface.txt"
JEBOL_LIBRARY = REPO / "build" / "jebol-library.txt"

SPEC_NOISE = re.compile(r'^(return|throw|catch|local)$')


def write_jebol_surface():
    asked = subprocess.run([java(), "-cp", CLASSES + ":" + OPTIONAL_PARTS, "dev.jebol.suite.SurfaceReport"],
                           cwd=REPO, text=True, capture_output=True)
    if asked.returncode or not asked.stdout.strip():
        sys.exit(asked.stderr + "compile JEBOL first: ./gradlew :desktop:installDist :desktop:testFixturesClasses")
    JEBOL_SURFACE.write_text(asked.stdout)


write_jebol_surface()


def c_implemented():
    found = {}
    for file, kind in (("natives.reb", "native"), ("actions.reb", "action")):
        text = (REBOL_SOURCE / file).read_text()
        for name in re.findall(
                r'^([A-Za-z0-9?!*+\-=<>/&|~%]+):\s*' + kind + r'\b', text, re.M):
            found[name] = kind
    for source in sorted((REBOL_SOURCE.parent / "core").glob("*.c")):
        text = source.read_text(errors="replace")
        for name in re.findall(
                r'^//\t([A-Za-z0-9?!*+\-=<>/&|~%]+):\s*native\s*\[', text, re.M):
            found.setdefault(name, "native")
    return found


def typesets():
    expansions = {}
    if not C_SURFACE.exists():
        return expansions
    for line in C_SURFACE.read_text().splitlines():
        if not line.startswith("TYPESET ") or " |" not in line:
            continue
        name, members = line[len("TYPESET "):].split(" |", 1)
        expansions[name.strip()] = set(members.split())
    for _ in range(3):
        for name, members in expansions.items():
            widened = set()
            for member in members:
                widened |= expansions.get(member, {member})
            expansions[name] = widened
    return expansions


TYPESETS = typesets()


def datatype_table(path, marker):
    if not path.exists():
        return set()
    return {line.split()[1].rstrip("|").strip()
            for line in path.read_text().splitlines()
            if line.startswith(marker + " ")}


R3_DATATYPES = datatype_table(C_SURFACE, "DATATYPE")
JEBOL_DATATYPES = datatype_table(JEBOL_SURFACE, "DATATYPE")

NEVER_PASSED_BY_A_SCRIPT = {"end!"}


def says_anything(declared, table):
    passable = table - NEVER_PASSED_BY_A_SCRIPT
    return bool(passable) and declared >= passable


def datatypes(names):
    expanded = set()
    for name in names:
        expanded |= TYPESETS.get(name, {name})
    return expanded


def c_declared_surfaces():
    lines = [line[line.index(" ") + 1:]
             for line in C_SURFACE.read_text().splitlines()
             if line.startswith(C_DECLARATIONS_KINDS)]
    return parse_shapes(lines)


def parse_surface(path):
    return parse_shapes(path.read_text().splitlines())


def parse_shapes(lines):
    surfaces = {}
    for line in lines:
        if " |" not in line:
            continue
        name, shape = line.split(" |", 1)
        name = name.strip()
        arguments = []
        refinements = set()
        types = {}
        in_locals = False
        for slash, argument, inside in re.findall(
                r"(/?)([A-Za-z0-9?!*+\-']+)(?:<([^>]*)>)?", shape):
            if slash:
                in_locals = argument == "local"
                if not in_locals:
                    refinements.add(argument)
                continue
            if in_locals or SPEC_NOISE.match(argument):
                continue
            arguments.append(argument)
            if inside:
                types[argument] = datatypes(inside.split())
        surfaces[name] = (arguments, refinements, types)
    return surfaces


def verdicts(name, theirs, ours):
    their_args, their_refinements, their_types = theirs
    our_args, our_refinements, our_types = ours
    lines = []

    missing_refinements = sorted(their_refinements - our_refinements)
    extra_refinements = sorted(our_refinements - their_refinements)
    if missing_refinements or extra_refinements:
        piece = []
        if missing_refinements:
            piece.append("missing /" + " /".join(missing_refinements))
        if extra_refinements:
            piece.append("extra /" + " /".join(extra_refinements))
        lines.append(f"REFINEMENTS  {name}: " + "; ".join(piece))

    if len(their_args) != len(our_args):
        lines.append(
            f"ARGUMENTS    {name}: R3 takes {len(their_args)} "
            f"({' '.join(their_args)}), JEBOL takes {len(our_args)} "
            f"({' '.join(our_args)})")

    for argument in their_args:
        if argument not in our_types or argument not in their_types:
            continue
        if says_anything(their_types[argument], R3_DATATYPES) \
                and says_anything(our_types[argument], JEBOL_DATATYPES):
            continue
        narrower = their_types[argument] - our_types[argument]
        wider = our_types[argument] - their_types[argument]
        if narrower:
            lines.append(
                f"TYPES        {name}/{argument}: JEBOL refuses "
                + " ".join(sorted(narrower)))
        if wider:
            lines.append(
                f"TYPES        {name}/{argument}: JEBOL accepts "
                + " ".join(sorted(wider)) + " and R3 does not")
    return lines


def main():
    summary_only = "--summary" in sys.argv

    in_c = c_implemented()
    theirs = c_declared_surfaces()
    ours = parse_surface(JEBOL_SURFACE)
    reachable = set(JEBOL_LIBRARY.read_text().split()) if JEBOL_LIBRARY.exists() else set()

    missing = []
    wrong_layer = []
    differences = []
    matching = []
    for name in sorted(in_c):
        if name not in ours:
            (wrong_layer if name in reachable else missing).append(name)
            continue
        found = verdicts(name, theirs[name], ours[name])
        (differences if found else matching).append(name)
        if found and not summary_only:
            differences_lines.extend(found)

    print(f"C FUNCTIONS: {len(in_c)} "
          f"({sum(1 for k in in_c.values() if k == 'native')} natives, "
          f"{sum(1 for k in in_c.values() if k == 'action')} actions)")
    print(f"  in Java and matching R3's surface: {len(matching)}")
    print(f"  in Java with a surface difference: {len(differences)}")
    print(f"  in REBOL here, not Java:           {len(wrong_layer)}")
    print(f"  not there at all:                  {len(missing)}")

    absent_here = R3_DATATYPES - JEBOL_DATATYPES
    only_here = JEBOL_DATATYPES - R3_DATATYPES
    if absent_here or only_here:
        print(f"\nDATATYPES: R3 has {len(R3_DATATYPES)}, JEBOL has "
              f"{len(JEBOL_DATATYPES)}")
        if absent_here:
            print("  not in JEBOL: " + " ".join(sorted(absent_here)))
        if only_here:
            print("  only in JEBOL: " + " ".join(sorted(only_here)))

    if missing:
        print("\nMISSING -- Rebol writes these in C and JEBOL has not got them:")
        for at in range(0, len(missing), 6):
            print("    " + "  ".join(missing[at:at + 6]))

    if wrong_layer:
        print("\nWRONG LAYER -- Rebol writes these in C and JEBOL writes them in REBOL:")
        for at in range(0, len(wrong_layer), 6):
            print("    " + "  ".join(wrong_layer[at:at + 6]))

    if not summary_only and differences_lines:
        print("\nSURFACE DIFFERENCES, most serious first:")
        for kind in ("REFINEMENTS", "ARGUMENTS", "TYPES"):
            for line in differences_lines:
                if line.startswith(kind):
                    print("  " + line)


differences_lines = []

if __name__ == "__main__":
    main()
