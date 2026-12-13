#!/usr/bin/env python3
import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
REBOL = REPO / "rebol3-source" / "src"
OUT = REPO / "src" / "testFixtures" / "resources" / "r3" / "c-surface.txt"

NOT_AN_ARGUMENT = {"return:", "local"}

TYPESET_SPELLING = {
    "string": "any-string!",
    "block": "any-block!",
    "word": "any-word!",
    "object": "any-object!",
    "function": "any-function!",
    "path": "any-path!",
    "series": "series!",
    "number": "number!",
    "scalar": "scalar!",
}


def read(path):
    return path.read_bytes().decode("utf-8", errors="replace")


def datatypes():
    rows = {}
    text = read(REBOL / "boot" / "types.reb")
    body = text[text.index(";   Datatype"):]
    for line in body.splitlines():
        line = line.split(";")[0].strip() if not line.strip().startswith(";") else ""
        if not line:
            continue
        block = re.search(r'\[([^\]]*)\]\s*$', line)
        if block:
            typesets = block.group(1).split()
            columns = line[:block.start()].split()
        else:
            columns = line.split()
            typesets = [] if columns[-1] == "-" else [columns[-1]]
            columns = columns[:-1]
        if len(columns) < 6:
            continue
        name, evaluator, typeclass, mold, form, path = columns[:6]
        make = columns[6] if len(columns) > 6 else "-"
        rows[name] = {
            "typeclass": typeclass,
            "path": path,
            "make": make,
            "typesets": typesets,
        }
    return rows


def specs(file, kind):
    text = read(REBOL / "boot" / file)
    found = {}
    for match in re.finditer(
            r'^([A-Za-z0-9?!*+\-=<>/&|~%]+):\s*' + kind + r'\s*\[', text, re.M):
        name = match.group(1)
        depth = 1
        at = match.end()
        while at < len(text) and depth:
            if text[at] == "[":
                depth += 1
            elif text[at] == "]":
                depth -= 1
            at += 1
        found[name] = parse_spec(text[match.end():at - 1])
    return found


def natives_the_c_declares_itself():
    found = {}
    for file in sorted((REBOL / "core").glob("*.c")):
        text = read(file)
        for match in re.finditer(
                r"^//\t([A-Za-z0-9?!*+\-=<>/&|~%]+):\s*native\s*\[", text, re.M):
            name = match.group(1)
            depth = 1
            at = match.end()
            while at < len(text) and depth:
                if text[at] == "[":
                    depth += 1
                elif text[at] == "]":
                    depth -= 1
                at += 1
            body = re.sub(r"^//\t?", "", text[match.end():at - 1], flags=re.M)
            found[name] = parse_spec(body)
    return found


def parse_spec(body):
    body = re.sub(r'\{[^{}]*\}', " ", body)
    body = re.sub(r'"[^"]*"', " ", body)
    body = re.sub(r";[^\n]*", " ", body)
    arguments = []
    refinements = []
    belongs_to_the_answer = False
    for token in re.findall(r"/[A-Za-z0-9?!\-]+|\[[^\]]*\]|[A-Za-z0-9?!\-\']+:?", body):
        if token.startswith("/"):
            refinements.append((token[1:], []))
            belongs_to_the_answer = False
            continue
        into = refinements[-1][1] if refinements else arguments
        if token.startswith("["):
            if into and not belongs_to_the_answer:
                into[-1] = (into[-1][0], token[1:-1].split())
            belongs_to_the_answer = False
            continue
        belongs_to_the_answer = token in NOT_AN_ARGUMENT
        if belongs_to_the_answer:
            continue
        into.append((token, []))
    return arguments, refinements


SHARED_SERIES = "SharedSeries"


def armed_cases(body):
    runs = []
    for run in re.finditer(
            r'((?:case\s+A_\w+\s*:\s*)+)(.*?)(?=\bcase\s+A_|\bdefault\s*:|\Z)',
            body, re.S):
        labels = re.findall(r'case\s+(A_\w+)\s*:', run.group(1))
        statements = run.group(2).strip()
        refuses = bool(re.fullmatch(r'Trap_Action\([^;]*\);?', statements))
        falls_through = not re.search(
            r'\b(break|goto|return|DS_RET|Trap0|Trap1|Trap2|Trap3|Trap_Arg)\b',
            statements.replace("return -1", ""))
        runs.append([labels, refuses, falls_through])
    for at in range(len(runs) - 2, -1, -1):
        if runs[at][2] and runs[at + 1][1]:
            runs[at][1] = True
    return [label for labels, refuses, _ in runs if not refuses for label in labels]


def arms():
    by_constant = {}
    for name in specs("actions.reb", "action"):
        by_constant["A_" + name.upper().replace("-", "_").replace("?", "Q")] = name
    shared = read(REBOL / "core" / "f-series.c")
    shared = shared[shared.index("Do_Series_Action"):]
    shared = shared[:shared.index("\n/*****", 200)]
    found = {SHARED_SERIES: {by_constant[c] for c in armed_cases(shared)
                             if c in by_constant}}
    for file in sorted((REBOL / "core").glob("t-*.c")):
        text = read(file)
        for match in re.finditer(r'REBTYPE\((\w+)\)', text):
            body = text[match.end():]
            end = body.find("\n/*****")
            if end > 0:
                body = body[:end]
            got = {by_constant[c] for c in armed_cases(body) if c in by_constant}
            if not re.search(r'case\s+A_\w+', body):
                for other in re.findall(r'return\s+T_(\w+)\(', body):
                    got.add("=" + other)
            if "Do_Series_Action(" in body:
                got.add("=" + SHARED_SERIES)
            if got:
                found.setdefault(match.group(1), set()).update(got)
    for _ in range(4):
        for name, got in found.items():
            for reference in [a for a in got if a.startswith("=")]:
                got.discard(reference)
                got.update(a for a in found.get(reference[1:], set())
                           if not a.startswith("="))
    return found


def written(arguments, refinements):
    pieces = []
    for name, kinds in arguments:
        pieces.append(name + ("<" + " ".join(kinds) + ">" if kinds else ""))
    for name, own in refinements:
        pieces.append("/" + name)
        for argument, kinds in own:
            pieces.append(argument + ("<" + " ".join(kinds) + ">" if kinds else ""))
    return " ".join(pieces)


MAKES_A_FUNCTION = re.compile(
    r"^([A-Za-z0-9?!*+=<>~|-]+):\s*"
    r"(?:func|funct|funco|function|closure|clos|does|has)\b")


def files_bound_into_a_context():
    listed = read(REBOL / "mezz" / "boot-files.reb")
    protocols = listed.find(";-- protocols:")
    if protocols >= 0:
        listed = listed[:protocols]
    return {name for name in re.findall(r"^\s*%([a-z0-9-]+\.reb)", listed, re.M)}


def library():
    booted = files_bound_into_a_context()
    found = {}
    for file in sorted((REBOL / "mezz").glob("*.reb")):
        text = read(file)
        is_module = re.search(r"^\s*Type:\s*module\b", text, re.M | re.I)
        if is_module or file.name not in booted:
            exported = re.search(r"^\s*exports:\s*\[([^]]*)]", text, re.M)
            if exported:
                for name in exported.group(1).split():
                    if defines_a_function(text, name):
                        found.setdefault(name, file.name)
            continue
        depth = 0
        for line in text.splitlines():
            if depth == 0:
                named = MAKES_A_FUNCTION.match(line)
                if named:
                    found.setdefault(named.group(1), file.name)
            depth += brackets_opened_by(line)
    return found


def defines_a_function(text, name):
    defined = re.search(
        r"^" + re.escape(name) + r":\s*([A-Za-z0-9?!*+\-=<>/&|~%]+)", text, re.M)
    return bool(defined) and MAKES_A_FUNCTION.match(f"{name}: {defined.group(1)} ")


def brackets_opened_by(line):
    without_strings = re.sub(r'"(?:[^"\\]|\\.)*"', "", line)
    without_strings = re.sub(r"#\"(?:[^\"\\]|\\.)*\"", "", without_strings)
    code = without_strings.split(";", 1)[0]
    return code.count("[") - code.count("]")


def main():
    table = datatypes()
    actions = specs("actions.reb", "action")
    natives = specs("natives.reb", "native")
    natives.update(natives_the_c_declares_itself())
    typeclasses = arms()
    rebol_side = library()

    typesets = {}
    for name, row in table.items():
        for typeset in row["typesets"]:
            spelling = TYPESET_SPELLING.get(typeset, typeset + "!")
            typesets.setdefault(spelling, set()).add(name + "!")

    typesets["any-type!"] = {name + "!" for name in table}

    lines = ["# Rebol's C surface, read from its own source. Written by",
             "# scripts/c-surface.py. No running binary is involved.",
             "",
             "# TYPESET name | the datatypes that belong to it"]
    for name in sorted(typesets):
        lines.append(f"TYPESET {name} | " + " ".join(sorted(typesets[name])))
    lines += ["", "# DATATYPE name | typeclass path make"]
    for name in sorted(table):
        row = table[name]
        lines.append(f"DATATYPE {name}! | {row['typeclass']} "
                     f"{row['path']} {row['make']}")
    lines += ["", "# ARMS typeclass | the actions its REBTYPE block implements"]
    for name in sorted(typeclasses):
        if name == SHARED_SERIES:
            continue
        got = sorted(a for a in typeclasses[name] if not a.startswith("="))
        lines.append(f"ARMS {name} | " + " ".join(got))
    lines += ["", "# ACTION name | declared spec"]
    for name in sorted(actions):
        lines.append(f"ACTION {name} | " + written(*actions[name]))
    lines += ["", "# NATIVE name | declared spec"]
    for name in sorted(natives):
        lines.append(f"NATIVE {name} | " + written(*natives[name]))
    lines += ["", "# LIBRARY name | the REBOL file that defines it"]
    for name in sorted(rebol_side):
        lines.append(f"LIBRARY {name} | {rebol_side[name]}")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n")
    print(f"wrote {OUT.relative_to(REPO)}: {len(typesets)} typesets, "
          f"{len(table)} datatypes, {len(typeclasses)} typeclasses, "
          f"{len(actions)} actions, {len(natives)} natives, "
          f"{len(rebol_side)} REBOL functions")
    if "--print" in sys.argv:
        print("\n".join(lines))


if __name__ == "__main__":
    main()
