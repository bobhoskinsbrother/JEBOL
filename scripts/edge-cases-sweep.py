import argparse
import os
import re
import shutil
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CASES = os.path.join(REPO, "scripts", "edge-cases.txt")
SCRATCH = os.path.join(REPO, "build", "edge-cases-sweep")
ANSWER = re.compile(rb"#ANSWER# (.*?) #END#", re.DOTALL)
CALLS_R3_MAKES_FOR_DO = [
    ("near [catch/quit either mark [[do/next body mark]] [body]]", "near [do edge-case]"),
    ("transcode case load either -apply- do", "do"),
    ("catch either -apply- do", "do"),
    ("near [transcode/line body any [line 1]] in [do]", "near [do edge-case] in [do]"),
]
STRUCT_NUMBER = re.compile(r"#\(struct! \d+")
COVERAGE_BUILD = os.path.join(REPO, "build", "r3", "r3-coverage")
MOST_PRINTED = str(4 << 20)
MOST_PRINTED_AND_MARKED = str(20 << 20)
MOST_MEMORY = str(2 << 30)

PROBE = """Rebol []
molded: func [error field /local text] [
    either error? try [text: mold/flat get in error field] ["<unmoldable>"] [text]
]
edge-case: {source}
set/any 'r try [do edge-case]
prin ["#ANSWER#" either error? :r [
    ajoin [
        r/type "/" r/id " " molded r 'arg1 " " molded r 'arg2 " " molded r 'arg3
        " near " molded r 'near
        " in " mold/flat either find r/where 'try [copy/part r/where find r/where 'try] [r/where]
    ]
] [either unset? :r ["unset"] [mold/flat :r]] "#END#"]
"""


def answer_for(numbered, reached=None):
    number, source = numbered
    r3 = COVERAGE_BUILD if reached else os.path.join(REPO, "r3-head")
    environment = dict(os.environ, R3_COVERAGE=os.path.abspath(reached)) if reached else None
    folder = os.path.join(SCRATCH, str(number))
    os.makedirs(folder, exist_ok=True)
    try:
        return answer_in(folder, source, r3, environment, MOST_PRINTED_AND_MARKED if reached else MOST_PRINTED)
    finally:
        shutil.rmtree(folder, ignore_errors=True)


def answer_in(folder, source, r3, environment, most_printed):
    path = os.path.join(folder, "case.r3")
    with open(path, "w") as handle:
        handle.write(PROBE.replace("{source}", "{" + source.replace("^", "^^") + "}"))
    printed = os.path.join(folder, "printed.txt")
    try:
        with open(printed, "wb") as writing:
            subprocess.run(["prlimit", "--fsize=" + most_printed,
                            "--as=" + MOST_MEMORY,
                            r3, "--quiet", path], env=environment,
                           stdout=writing, stderr=subprocess.DEVNULL, cwd=folder, timeout=20,
                           stdin=subprocess.DEVNULL)
    except subprocess.TimeoutExpired:
        return None
    with open(printed, "rb") as reading:
        found = ANSWER.search(reading.read())
    if not found:
        return None
    answer = found.group(1).decode("utf-8", errors="replace")
    for as_r3_calls, as_asked in CALLS_R3_MAKES_FOR_DO:
        answer = answer.replace(as_r3_calls, as_asked)
    return STRUCT_NUMBER.sub("#(struct! ID", answer)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", help="write the TSV here instead of printing it")
    parser.add_argument("--cases", default=CASES, help="read these cases instead, in the same form")
    parser.add_argument("--reached", help="record no answers, and mark in this file the code of R3's they enter; "
                                          "needs scripts/build-r3.sh --coverage")
    arguments = parser.parse_args()
    with open(arguments.cases) as handle:
        cases = [line.rstrip("\n").split("\t") for line in handle if line.strip()]
    if arguments.reached:
        with ThreadPoolExecutor(8) as pool:
            list(pool.map(lambda numbered: answer_for(numbered, arguments.reached),
                          enumerate(source for _, source in cases)))
        return
    with ThreadPoolExecutor(8) as pool:
        answers = list(pool.map(answer_for, enumerate(source for _, source in cases)))
    rows = []
    for (title, source), answer in zip(cases, answers):
        if answer is None or "\n" in answer or "\t" in answer or "\ufffd" in answer:
            print("no clean answer: " + source, file=sys.stderr)
            continue
        rows.append("\t".join([title, source, answer]))
    text = "\n".join(rows) + "\n"
    if arguments.out:
        with open(os.path.join(REPO, arguments.out), "w") as handle:
            handle.write(text)
    else:
        sys.stdout.write(text)


if __name__ == "__main__":
    main()
