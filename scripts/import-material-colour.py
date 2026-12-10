#!/usr/bin/env python3
"""Carries the part of Google's material-color-utilities that makes a light
Tonal Spot scheme by the 2021 rules into the core, at a pinned commit
(decision 84). Every file keeps Google's licence header and says it was
changed; the changes are the same for each, and the few particular ones are
in PARTICULAR_EDITS. Run again to bring in another commit.

    scripts/import-material-colour.py
"""
import pathlib
import re
import subprocess
import sys
import tempfile

COMMIT = "e7dd2e6b54aa20d9a820aa11598a020e04ff9aa1"
REPOSITORY = "https://github.com/material-foundation/material-color-utilities.git"
PACKAGE = "org.jebol.domain.material.google"
TARGET = pathlib.Path(__file__).resolve().parent.parent / "src/main/java" / PACKAGE.replace(".", "/")

FILES = [
    "hct/Hct.java", "hct/Cam16.java", "hct/ViewingConditions.java", "hct/HctSolver.java",
    "utils/ColorUtils.java", "utils/MathUtils.java",
    "contrast/Contrast.java",
    "palettes/TonalPalette.java",
    "dislike/DislikeAnalyzer.java",
    "temperature/TemperatureCache.java",
    "dynamiccolor/DynamicColor.java", "dynamiccolor/DynamicScheme.java",
    "dynamiccolor/MaterialDynamicColors.java", "dynamiccolor/ColorSpec.java",
    "dynamiccolor/ColorSpecs.java", "dynamiccolor/ColorSpec2021.java",
    "dynamiccolor/ToneDeltaPair.java", "dynamiccolor/TonePolarity.java",
    "dynamiccolor/ContrastCurve.java", "dynamiccolor/Variant.java",
    "scheme/SchemeTonalSpot.java",
]
GOOGLES_PACKAGES = {"hct", "utils", "contrast", "palettes", "dislike", "temperature", "dynamiccolor", "scheme",
                    "quantize", "score", "blend"}
DROPPED_ANNOTATIONS = ["NonNull", "Nullable", "CanIgnoreReturnValue", "CheckReturnValue", "Var"]

PARTICULAR_EDITS = {
    "MaterialDynamicColors.java": [
        ("new ColorSpec2026()", "new ColorSpec2021()"),
    ],
    "TonePolarity.java": [
        ("  @Deprecated\n", ""),
    ],
    "ColorSpecs.java": [
        ("  private static final ColorSpec SPEC_2025 = new ColorSpec2025();\n"
         "  private static final ColorSpec SPEC_2026 = new ColorSpec2026();\n", ""),
        ("    return switch (specVersion) {\n"
         "      case SPEC_2025 -> SPEC_2025;\n"
         "      case SPEC_2026 -> SPEC_2026;\n"
         "      default -> SPEC_2021;\n"
         "    };\n", "    return SPEC_2021;\n"),
    ],
}

CHANGED = ("// Changed by JEBOL from material-color-utilities " + COMMIT[:12]
           + ": see scripts/import-material-colour.py.\n")


def split_header(text):
    match = re.match(r"\s*/\*.*?\*/\s*", text, re.S)
    if not match or "Licensed under the Apache License" not in match.group(0):
        sys.exit("no Apache licence header found")
    return match.group(0).strip() + "\n", text[match.end():]


def without_comments(code):
    out = []
    at = 0
    length = len(code)
    while at < length:
        two = code[at:at + 2]
        here = code[at]
        if code.startswith('"""', at):
            end = code.index('"""', at + 3) + 3
            out.append(code[at:end])
            at = end
        elif here == '"' or here == "'":
            end = at + 1
            while code[end] != here:
                end += 2 if code[end] == "\\" else 1
            out.append(code[at:end + 1])
            at = end + 1
        elif two == "//":
            at = code.index("\n", at)
        elif two == "/*":
            at = code.index("*/", at) + 2
        else:
            out.append(here)
            at += 1
    lines = [line.rstrip() for line in "".join(out).split("\n")]
    tidy = []
    for line in lines:
        if line == "" and (not tidy or tidy[-1] == ""):
            continue
        tidy.append(line)
    return "\n".join(tidy).strip() + "\n"


def carried(name, text):
    header, code = split_header(text)
    code = re.sub(r"^package \w+;", "package " + PACKAGE + ";", code, flags=re.M)
    code = re.sub(r"^import static (" + "|".join(GOOGLES_PACKAGES) + r")\.([\w.]+);\n",
                  lambda m: "import static " + PACKAGE + "." + m.group(2) + ";\n", code, flags=re.M)
    code = re.sub(r"^import (" + "|".join(GOOGLES_PACKAGES) + r")\.(\w+\.[\w.]+);\n",
                  lambda m: "import " + PACKAGE + "." + m.group(2) + ";\n", code, flags=re.M)
    code = re.sub(r"^import (" + "|".join(GOOGLES_PACKAGES) + r")\.\w+;\n", "", code, flags=re.M)
    code = re.sub(r"^import (androidx|com\.google\.errorprone)\.[\w.]+;\n", "", code, flags=re.M)
    for annotation in DROPPED_ANNOTATIONS:
        code = re.sub(r"@" + annotation + r"\b\s*", "", code)
    code = re.sub(r"\b(" + "|".join(GOOGLES_PACKAGES) + r")\.(?=[A-Z])", "", code)
    for old, new in PARTICULAR_EDITS.get(name, []):
        if old not in code:
            sys.exit(name + ": a particular edit no longer applies")
        code = code.replace(old, new)
    return header + CHANGED + "\n" + without_comments(code)


def main():
    with tempfile.TemporaryDirectory() as work:
        checkout = pathlib.Path(work) / "mcu"
        subprocess.run(["git", "init", "-q", str(checkout)], check=True)
        subprocess.run(["git", "-C", str(checkout), "fetch", "-q", "--depth", "1", REPOSITORY, COMMIT], check=True)
        subprocess.run(["git", "-C", str(checkout), "checkout", "-q", "FETCH_HEAD"], check=True)
        TARGET.mkdir(parents=True, exist_ok=True)
        for old in TARGET.glob("*.java"):
            old.unlink()
        for path in FILES:
            source = (checkout / "java" / path).read_text(encoding="utf-8")
            name = pathlib.Path(path).name
            (TARGET / name).write_text(carried(name, source), encoding="utf-8")
        print("carried", len(FILES), "files into", TARGET)


main()
