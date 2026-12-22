"""Differential testing of JEBOL against ./r3-head by mutating Rebol's own suite.

Each `--assert` of the suite under rebol3-source/src/tests/units/ that R3 answers
on its own is a seed. `mutate.r3`, run by ./r3-head, changes one value of a seed
at a time and writes the mutants. Both interpreters then run every mutant through
`mutation-harness.r3`, one line each, and this script compares the lines.

Five rungs are reported, in this order: one side answers a value where the
other raises; both answer, with different values; both raise, with different
error ids; the same id with different arguments; the same error with a different
`near` or `where`. Cases the allowlist names are counted, not reported, and an
allowlist line nothing matched is reported too. JEBOL runs with its optional
parts on its class path, as ./r3-head is a Bulk build.

    ./gradlew testFixturesClasses :desktop:testFixturesClasses :test-targets:classes \
        :optional:brotli:classes :optional:crush:classes :optional:lz4:classes \
        :optional:lzav:classes :optional:lzma:classes :optional:lzw:classes \
        :optional:mysql:classes
    python3 scripts/mutation-sweep.py [--files lexer,series] [--per-seed 20] [--jobs 3]

The round is written to build/mutation-sweep/<time>/, with `differences.tsv`.
"""
import argparse
import base64
import os
import queue
import re
import resource
import shutil
import subprocess
import sys
import threading
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from sweep import java, probe_script

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UNITS = os.path.join(REPO, "rebol3-source", "src", "tests", "units")
SCRIPTS = os.path.join(REPO, "scripts")
SUITE_FILES = os.path.join(REPO, "src", "testFixtures", "resources", "rebol-suite")
ALLOWLIST = os.path.join(REPO, "src", "testFixtures", "resources", "org", "jebol", "mutation-allowlist.txt")
CLASSES = ":".join(os.path.join(REPO, part) for part in [
    "build/classes/java/main",
    "build/classes/java/testFixtures",
    "build/resources/main",
    "build/resources/testFixtures",
    "desktop/build/classes/java/main",
    "desktop/build/classes/java/testFixtures",
    "desktop/build/resources/main",
    "desktop/build/resources/testFixtures",
    "test-targets/build/classes/java/main",
] + [os.path.join(REPO, "optional", name, "build", part)
     for name in ["brotli", "crush", "lz4", "lzav", "lzma", "lzw", "mysql"]
     for part in ["classes/java/main", "resources/main"]])
CARRIED = ["mutation-harness.r3", "mutate.r3", "mutation-run.r3", "mutation-excluded-words.txt"]
DIFFERS_EVERY_RUN = [
    (re.compile(r"#\(struct! \d+"), "#(struct! ID"),
    (re.compile(r"near: .*?where: \[[^\]]*\]"), "near: _ where: _"),
    (re.compile(r"near: (?!_ where: _).*$"), "near: _ where: _"),
    (re.compile(r"mutants-(r3|jebol)-\d+"), "FOLDER"),
]
MARKER = re.compile(r"#MUT# (\d+|done)(?: (.*))?")
SILENCE_BEFORE_KILLING_R3 = 8
SILENCE_BEFORE_KILLING_JEBOL = 60
RUNGS = ["value-against-error", "different-value", "different-error", "different-arguments", "different-near"]
R3_ADDRESS_SPACE = 2 * 1024 ** 3


def seed_lines(names):
    lines = []
    for path in sorted(os.listdir(UNITS)):
        if not path.endswith("-test.r3"):
            continue
        if names and path[:-len("-test.r3")] not in names:
            continue
        _, sources = probe_script(os.path.join(UNITS, path))
        for number, source in sources.items():
            encoded = base64.b64encode(source.encode("utf-8")).decode("ascii")
            lines.append("%s:%d\t%s" % (path[:-len("-test.r3")], number, encoded))
    return lines


def lay_out(folder):
    os.makedirs(folder, exist_ok=True)
    for name in CARRIED:
        shutil.copy(os.path.join(SCRIPTS, name), folder)


def limit_r3():
    resource.setrlimit(resource.RLIMIT_AS, (R3_ADDRESS_SPACE, R3_ADDRESS_SPACE))


def generate(folder, seeds, per_seed, written_to):
    with open(os.path.join(folder, "seeds.tsv"), "w") as handle:
        handle.write("\n".join(seeds) + "\n")
    result = subprocess.run(
        [os.path.join(REPO, "r3-head"), "mutate.r3",
         "seeds.tsv", "mutation-excluded-words.txt", str(per_seed), written_to],
        cwd=folder, capture_output=True, text=True, errors="replace",
        stdin=subprocess.DEVNULL, preexec_fn=limit_r3, timeout=1800)
    counts = re.search(r"#SEEDS# (\d+) (\d+) (\d+)", result.stdout)
    if not counts:
        sys.exit("mutate.r3 wrote no counts:\n" + result.stdout[-3000:] + result.stderr[-3000:])
    with open(os.path.join(folder, written_to)) as handle:
        return [line.rstrip("\n") for line in handle if line.strip()]


def seeds_r3_answers(folder, seeds, jobs):
    safe = generate(folder, seeds, 0, "safe-seeds.tsv")
    answers = run_everywhere(folder, "seeds", safe, jobs, [("r3", run_r3)])["r3"]
    kept = [line for number, line in enumerate(safe, 1) if kind(answers.get(number, "")) == "value"]
    died = [safe[number - 1].split("\t")[0] for number, answer in answers.items() if answer == "crash"]
    print("seeds %d, without an excluded word %d, R3 answers alone %d" % (len(seeds), len(safe), len(kept)))
    if died:
        print("R3 died on seeds: %s" % died)
    return kept


def run_everywhere(round_folder, stage, cases, jobs, sides):
    size = max(1, (len(cases) + jobs - 1) // jobs)
    chunks = [cases[i:i + size] for i in range(0, len(cases), size)]
    results = {}
    threads = []
    for index, chunk in enumerate(chunks):
        for side, runner in sides:
            folder = os.path.join(round_folder, "%s-%s-%d" % (stage, side, index))
            write_chunk(folder, chunk)

            def work(runner=runner, folder=folder, total=len(chunk), key=(side, index)):
                results[key] = runner(folder, total)
            threads.append(threading.Thread(target=work))
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    merged = {side: {} for side, _ in sides}
    for index in range(len(chunks)):
        for side, _ in sides:
            for number, answer in results[(side, index)].items():
                merged[side][index * size + number] = answer
    return merged


def read_markers(process, into):
    for line in process.stdout:
        found = MARKER.search(line)
        if found:
            into.put((found.group(1), found.group(2) or ""))
    into.put(None)


def run_batch(command_for, folder, total, silence, limit=None):
    answers = {}
    start = 1
    while start <= total:
        process = subprocess.Popen(command_for(start), cwd=folder, stdout=subprocess.PIPE,
                                   stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                   text=True, errors="replace", preexec_fn=limit)
        lines = queue.Queue()
        threading.Thread(target=read_markers, args=(process, lines), daemon=True).start()
        last = start - 1
        finished = False
        while True:
            try:
                item = lines.get(timeout=silence)
            except queue.Empty:
                process.kill()
                answers[last + 1] = "timeout"
                break
            if item is None:
                break
            if item[0] == "done":
                finished = True
                break
            last = int(item[0])
            answers[last] = item[1]
        process.kill()
        process.wait()
        if finished:
            break
        if last + 1 not in answers:
            answers[last + 1] = "crash"
        start = last + 2
    return answers


def write_chunk(folder, mutants):
    lay_out(folder)
    with open(os.path.join(folder, "mutants.tsv"), "w") as handle:
        handle.write("\n".join(mutants) + "\n")


def stand_among_suite_files(folder):
    shutil.copytree(SUITE_FILES, folder, symlinks=True, dirs_exist_ok=True)


def run_r3(folder, total):
    stand_among_suite_files(folder)
    return run_batch(lambda start: [os.path.join(REPO, "r3-head"), "mutation-run.r3",
                                    "mutants.tsv", str(start)],
                     folder, total, SILENCE_BEFORE_KILLING_R3, limit_r3)


def run_jebol(folder, total):
    return run_batch(lambda start: [java(), "-Xmx1500m", "-Djebol.target=DESKTOP_LINUX", "-cp", CLASSES,
                                    "org.jebol.suite.MutantRunner", "mutation-harness.r3",
                                    "mutants.tsv", str(start)],
                     folder, total, SILENCE_BEFORE_KILLING_JEBOL)


def kind(answer):
    return answer.split(" ", 1)[0] if answer else "missing"


def read_allowlist():
    entries = []
    with open(ALLOWLIST) as handle:
        for line in handle:
            if line.startswith("#") or not line.strip():
                continue
            what, pattern, reason = line.rstrip("\n").split("\t")
            entries.append({"what": what, "pattern": pattern, "reason": reason, "matched": 0})
    return entries


def rung_of(left, right):
    if kind(left) != kind(right):
        return "value-against-error"
    if kind(left) == "value":
        return "different-value"
    ours, theirs = left.split(" #| "), right.split(" #| ")
    if ours[0] != theirs[0]:
        return "different-error"
    return "different-arguments" if ours[1:4] != theirs[1:4] else "different-near"


def allowed(entries, source, r3, jebol):
    for entry in entries:
        if entry["what"] == "source" and re.search(entry["pattern"], source):
            entry["matched"] += 1
            return True
        if entry["what"] == "error" and any(a.split(" #| ")[0].endswith("/" + entry["pattern"]) for a in (r3, jebol)):
            entry["matched"] += 1
            return True
    return False


def without_what_no_two_runs_share(answer):
    for pattern, stands_for in DIFFERS_EVERY_RUN:
        answer = pattern.sub(stands_for, answer)
    return answer


def compare(mutants, r3, jebol, out):
    entries = read_allowlist()
    rows = []
    unsettled = 0
    allowed_count = 0
    counted = dict.fromkeys(RUNGS, 0)
    for number, line in enumerate(mutants, 1):
        seed, mutation, encoded = line.split("\t")
        left, right = (without_what_no_two_runs_share(answers.get(number, "")) for answers in (r3, jebol))
        sides = {kind(left), kind(right)}
        if sides - {"value", "error"}:
            unsettled += 1
            continue
        if left == right:
            continue
        rung = rung_of(left, right)
        source = base64.b64decode(encoded).decode("utf-8", errors="replace")
        if allowed(entries, source, left, right):
            allowed_count += 1
            continue
        counted[rung] += 1
        rows.append((rung, seed, mutation, source.replace("\n", "\\n"), left, right))
    with open(out, "w") as handle:
        rows.sort(key=lambda row: RUNGS.index(row[0]))
        handle.write("rung\tseed\tmutation\tsource\tr3\tjebol\n")
        for row in rows:
            handle.write("\t".join(row) + "\n")
    print("cases %d, %s, allowed %d, a side timed out, crashed or escaped %d"
          % (len(mutants), ", ".join("%s %d" % (rung, counted[rung]) for rung in RUNGS),
             allowed_count, unsettled))
    for entry in entries:
        if not entry["matched"]:
            print("allowlist line nothing matched: %s %s" % (entry["what"], entry["pattern"]))
    return rows


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--files", default="")
    parser.add_argument("--per-seed", type=int, default=20)
    parser.add_argument("--jobs", type=int, default=3)
    arguments = parser.parse_args()
    names = [name for name in arguments.files.split(",") if name]
    round_folder = os.path.join(REPO, "build", "mutation-sweep", time.strftime("%Y%m%d-%H%M%S"))
    lay_out(round_folder)
    seeds = seeds_r3_answers(round_folder, seed_lines(names), arguments.jobs)
    with open(os.path.join(round_folder, "kept-seeds.tsv"), "w") as handle:
        handle.write("\n".join(seeds) + "\n")
    mutants = generate(round_folder, seeds, arguments.per_seed, "mutants.tsv")
    print("mutants %d" % len(mutants))
    started = time.time()
    answers = run_everywhere(round_folder, "mutants", mutants, arguments.jobs,
                             [("r3", run_r3), ("jebol", run_jebol)])
    print("ran in %.0fs" % (time.time() - started))
    r3, jebol = answers["r3"], answers["jebol"]
    with open(os.path.join(round_folder, "answers.tsv"), "w") as handle:
        handle.write("case\tseed\tr3\tjebol\n")
        for number, line in enumerate(mutants, 1):
            handle.write("%d\t%s\t%s\t%s\n" % (number, line.split("\t")[0], r3.get(number, ""),
                                               jebol.get(number, "")))
    crashes = [n for n, answer in r3.items() if answer == "crash"]
    if crashes:
        print("R3 died on %d cases: %s" % (len(crashes), crashes[:20]))
    rows = compare(mutants, r3, jebol, os.path.join(round_folder, "differences.tsv"))
    for row in rows[:15]:
        print("\n%s: %s %s\n  %s\n  r3    %s\n  jebol %s"
              % (row[0], row[1], row[2], row[3][:200], row[4][:200], row[5][:200]))
    print("\n" + os.path.join(round_folder, "differences.tsv"))


if __name__ == "__main__":
    main()
