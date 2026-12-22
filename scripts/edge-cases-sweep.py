import argparse
import os
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CASES = os.path.join(REPO, "scripts", "edge-cases.txt")
SCRATCH = os.path.join(REPO, "build", "edge-cases-sweep")
ANSWER = re.compile(rb"#ANSWER# (.*?) #END#", re.DOTALL)
STRUCT_NUMBER = re.compile(r"#\(struct! \d+")

PROBE = """Rebol []
case: {source}
set/any 'r try [do case]
prin ["#ANSWER#" either error? :r [
    ajoin [r/type "/" r/id " " mold/flat r/arg1 " " mold/flat r/arg2]
] [either unset? :r ["unset"] [mold/flat :r]] "#END#"]
"""


def answer_for(numbered):
    number, source = numbered
    folder = os.path.join(SCRATCH, str(number))
    os.makedirs(folder, exist_ok=True)
    path = os.path.join(folder, "case.r3")
    with open(path, "w") as handle:
        handle.write(PROBE.replace("{source}", "{" + source + "}"))
    run = subprocess.run([os.path.join(REPO, "r3-head"), "--quiet", path],
                         capture_output=True, cwd=folder, timeout=60, stdin=subprocess.DEVNULL)
    found = ANSWER.search(run.stdout)
    if not found:
        return None
    return STRUCT_NUMBER.sub("#(struct! ID", found.group(1).decode("utf-8", errors="replace"))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", help="write the TSV here instead of printing it")
    arguments = parser.parse_args()
    with open(CASES) as handle:
        cases = [line.rstrip("\n").split("\t") for line in handle if line.strip()]
    with ThreadPoolExecutor(4) as pool:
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
