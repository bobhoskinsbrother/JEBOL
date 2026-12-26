#!/usr/bin/env python3
import re
import sys
from collections import Counter
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
CATALOGUE = PROJECT / "rebol3-source" / "src" / "boot" / "errors.reb"
JAVA = PROJECT / "src" / "main" / "java"
OPTIONAL_PARTS = sorted((PROJECT / "optional").glob("*/src/main"))
JAVA_FILES = sorted(source for folder in [JAVA, *OPTIONAL_PARTS] for source in folder.rglob("*.java"))

CATEGORY_HEADING = re.compile(r"^([A-Z][A-Za-z]*):\s*\[")
ERROR_ENTRY = re.compile(r"^([a-z][a-z0-9-]*):\s+[\{\"\[]")
NOT_AN_ERROR = {"code", "type"}

SYNTAX_FAILURE = JAVA / "dev" / "jebol" / "domain" / "read" / "SyntaxFailure.java"
VENDORED = PROJECT / "src" / "main" / "resources" / "dev" / "jebol"
REBOL_FILES = sorted(source for folder in [VENDORED, *OPTIONAL_PARTS] for source in folder.rglob("*.reb"))

DECLARED_WITH_ID_FIRST = re.compile(
    r'^\s*[A-Z][A-Z0-9_]*\(\s*"([a-z][a-z0-9-]*)"', re.M)
BESIDE_A_CATEGORY = re.compile(
    r'ErrorCategory\.[A-Z_]+\s*,\s*"([a-z][a-z0-9-]*)"')
CATEGORY_AND_ID = re.compile(
    r'ErrorCategory\.([A-Z_]+)\s*,\s*"([a-z][a-z0-9-]*)"')

CAUSED_IN_REBOL = re.compile(
    r"cause-error\s+'[A-Za-z]+\s+'([a-z][a-z0-9-]*)")
BUILT_IN_REBOL = re.compile(r"\bid:\s*'([a-z][a-z0-9-]*)")
RETURNED_IN_REBOL = re.compile(r"\breturn\s+'([a-z][a-z0-9-]*)")


def ids_rebol_names():
    named = {}
    category = None
    for line in CATALOGUE.read_text().splitlines():
        heading = CATEGORY_HEADING.match(line)
        if heading:
            category = heading.group(1)
            continue
        entry = ERROR_ENTRY.match(line.strip())
        if entry and category and entry.group(1) not in NOT_AN_ERROR:
            named[entry.group(1)] = category
    return named


def ids_jebol_raises(catalogued):
    return ids_the_java_declares() | ids_the_vendored_library_raises(catalogued)


def ids_the_java_declares():
    declared = set(DECLARED_WITH_ID_FIRST.findall(SYNTAX_FAILURE.read_text()))
    for source in JAVA_FILES:
        text = source.read_text(errors="replace")
        if "ErrorCategory." in text:
            declared |= set(BESIDE_A_CATEGORY.findall(text))
    return declared


def categories_jebol_files_ids_under():
    filed = {one: {"Syntax"} for one
             in DECLARED_WITH_ID_FIRST.findall(SYNTAX_FAILURE.read_text())}
    for source in JAVA_FILES:
        text = source.read_text(errors="replace")
        if "ErrorCategory." not in text:
            continue
        for category, one in CATEGORY_AND_ID.findall(text):
            filed.setdefault(one, set()).add(category.capitalize())
    return filed


def ids_the_vendored_library_raises(catalogued):
    raised = set()
    for source in REBOL_FILES:
        for line in source.read_text(errors="replace").splitlines():
            if line.lstrip().startswith(";"):
                continue
            raised |= set(CAUSED_IN_REBOL.findall(line))
            raised |= set(BUILT_IN_REBOL.findall(line))
            raised |= set(RETURNED_IN_REBOL.findall(line)) & catalogued
    return raised


def main():
    quiet = "--quiet" in sys.argv
    if not CATALOGUE.exists():
        print(f"no catalogue at {CATALOGUE} -- is rebol3-source checked in?")
        return 1

    named = ids_rebol_names()
    raised = ids_jebol_raises(set(named))
    missing = sorted((named[one], one) for one in named if one not in raised)

    print(f"Rebol names {len(named)} error ids. "
          f"JEBOL can raise {len(named) - len(missing)}, "
          f"and cannot raise {len(missing)}.")
    for category, count in sorted(Counter(c for c, _ in missing).items(),
                                  key=lambda pair: -pair[1]):
        print(f"  {count:4}  {category}")

    invented = sorted(one for one in ids_the_java_declares()
                      if one not in named)
    print(f"Ids JEBOL raises that Rebol does not name: {len(invented)}.")

    misfiled = sorted(
        (one, sorted(under - {named[one]}), named[one])
        for one, under in categories_jebol_files_ids_under().items()
        if one in named and under - {named[one]})
    print(f"Of the ids JEBOL files under a category, {len(misfiled)} "
          f"disagree with the catalogue.")

    if not quiet and invented:
        print()
        for one in invented:
            print(f"   invented   {one}")

    if not quiet and missing:
        print()
        for category, one in missing:
            print(f"   {category:10} {one}")
    if not quiet and misfiled:
        print()
        for one, under, wanted in misfiled:
            print(f"   {one:20} JEBOL {'/'.join(under):10} "
                  f"catalogue {wanted}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
