"""Differential testing of JEBOL against ./r3-head by mutating real Rebol code.

There are three sets of seeds, and a seed is kept only if R3 answers it on its
own: each `--assert` of the suite under rebol3-source/src/tests/units/, each
`code` of corpus/*.corpus, and each function of the library under
rebol3-source/src/mezz/ put in front of a few calls the other two make to it, so
that the function's own body is mutated. `mutate.r3`, run by ./r3-head, changes
one value of a seed at a time and writes the mutants. Both interpreters then run
every seed and every mutant through `mutation-harness.r3`, one line each, and
this script compares the lines.

Six rungs are reported, in this order: R3 answers and JEBOL runs out of time or
dies; one side answers a value where the other raises; both answer, with
different values; both raise, with different error ids; the same id with
different arguments; the same error with a different `near` or `where`. Cases the
allowlist names are counted, not reported, and an allowlist line nothing matched
is reported too. JEBOL runs with its optional parts on its class path, as
./r3-head is a Bulk build.

A difference is then shrunk: `mutation-shrink.r3` leaves out runs of its values,
and the smallest version the two still disagree about on the same rung, with the
same errors, takes its place, until none is smaller. Differences that shrink to
one source are one row.

    ./gradlew testFixturesClasses :desktop:testFixturesClasses :test-targets:classes \
        $(ls optional | sed 's/.*/:optional:&:classes/')
    python3 scripts/mutation-sweep.py [--seeds suite,corpus,library] [--files lexer,series]
        [--per-seed 20] [--jobs 3] [--shrink 200]

The round is written to build/mutation-sweep/<time>/, with every difference in
`differences.tsv` and the shrunken ones in `shrunk.tsv`.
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
LIBRARY = os.path.join(REPO, "rebol3-source", "src", "mezz")
CORPUS = os.path.join(REPO, "corpus")
CALLS_TO_EACH_LIBRARY_FUNCTION = 4
COVERAGE_BUILD = os.path.join(REPO, "build", "r3", "r3-coverage")
SCRIPTS = os.path.join(REPO, "scripts")
SUITE_FILES = os.path.join(REPO, "src", "testFixtures", "resources", "rebol-suite")
ALLOWLIST = os.path.join(REPO, "src", "testFixtures", "resources", "dev", "jebol", "mutation-allowlist.txt")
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
     for name in sorted(os.listdir(os.path.join(REPO, "optional")))
     for part in ["classes/java/main", "resources/main"]])
CARRIED = ["mutation-harness.r3", "mutate.r3", "mutation-run.r3", "mutation-excluded-words.txt",
           "mutation-library-seeds.r3", "mutation-shrink.r3"]
DIFFERS_EVERY_RUN = [
    (re.compile(r"#\(struct! \d+"), "#(struct! ID"),
    (re.compile(r"near: .*?where: \[[^\]]*\]"), "near: _ where: _"),
    (re.compile(r"near: (?!_ where: _).*$"), "near: _ where: _"),
    (re.compile(r"[a-z]+(-\d+)?-(r3|jebol)-\d+"), "FOLDER"),
]
MARKER = re.compile(r"#MUT# (\d+|done)(?: (.*))?")
SILENCE_BEFORE_KILLING_R3 = 8
SILENCE_BEFORE_KILLING_JEBOL = 60
JEBOL_STOPPED = "jebol-stopped"
RUNGS = [JEBOL_STOPPED, "value-against-error", "different-value", "different-error", "different-arguments",
         "different-near"]
SHRINKS_AT_MOST = 40
R3_ADDRESS_SPACE = 2 * 1024 ** 3


def encoded(source):
    return base64.b64encode(source.encode("utf-8")).decode("ascii")


def decoded(line):
    return base64.b64decode(line.rsplit("\t", 1)[1]).decode("utf-8", errors="replace")


def suite_seeds(names):
    lines = []
    for path in sorted(os.listdir(UNITS)):
        if not path.endswith("-test.r3"):
            continue
        if names and path[:-len("-test.r3")] not in names:
            continue
        _, sources = probe_script(os.path.join(UNITS, path))
        for number, source in sources.items():
            lines.append("%s:%d\t%s" % (path[:-len("-test.r3")], number, encoded(source)))
    return lines


def corpus_seeds(names):
    lines = []
    for path in sorted(os.listdir(CORPUS)):
        if not path.endswith(".corpus") or names and path[:-len(".corpus")] not in names:
            continue
        with open(os.path.join(CORPUS, path)) as handle:
            entries = re.split(r"^--- id ", handle.read(), flags=re.MULTILINE)[1:]
        for entry in entries:
            source = re.search(r"^--- code[^\n]*\n(.*?)(?=^--- |\Z)", entry, re.MULTILINE | re.DOTALL)
            if source and source.group(1).strip():
                lines.append("%s\t%s" % (entry.split("\n", 1)[0].strip(), encoded(source.group(1))))
    return lines


def library_seeds(folder, calls):
    with open(os.path.join(folder, "calls.tsv"), "w") as handle:
        handle.write("\n".join(calls) + "\n")
    run_script(folder, r"#LIBRARY# \d+ \d+", "mutation-library-seeds.r3", LIBRARY, "calls.tsv",
               CALLS_TO_EACH_LIBRARY_FUNCTION, "library-seeds.tsv")
    return read_lines(folder, "library-seeds.tsv")


def seed_lines(folder, sets, names):
    suite, corpus = suite_seeds(names), corpus_seeds(names)
    lines = []
    if "suite" in sets:
        lines += suite
    if "corpus" in sets:
        lines += corpus
    if "library" in sets:
        lines += library_seeds(folder, suite + corpus)
    return lines


def read_lines(folder, name):
    with open(os.path.join(folder, name)) as handle:
        return [line.rstrip("\n") for line in handle if line.strip()]


def run_script(folder, finished, script, *arguments):
    result = subprocess.run(
        [os.path.join(REPO, "r3-head"), script] + [str(argument) for argument in arguments],
        cwd=folder, capture_output=True, text=True, errors="replace",
        stdin=subprocess.DEVNULL, preexec_fn=limit_r3, timeout=1800)
    if not re.search(finished, result.stdout):
        sys.exit(script + " did not finish:\n" + result.stdout[-3000:] + result.stderr[-3000:])


def lay_out(folder):
    os.makedirs(folder, exist_ok=True)
    for name in CARRIED:
        shutil.copy(os.path.join(SCRIPTS, name), folder)


def limit_r3():
    resource.setrlimit(resource.RLIMIT_AS, (R3_ADDRESS_SPACE, R3_ADDRESS_SPACE))


def generate(folder, seeds, per_seed, written_to):
    with open(os.path.join(folder, "seeds.tsv"), "w") as handle:
        handle.write("\n".join(seeds) + "\n")
    run_script(folder, r"#SEEDS# \d+ \d+ \d+", "mutate.r3",
               "seeds.tsv", "mutation-excluded-words.txt", per_seed, written_to)
    return read_lines(folder, written_to)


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
            shutil.rmtree(os.path.join(round_folder, "%s-%s-%d" % (stage, side, index)), ignore_errors=True)
    return merged


def read_markers(process, into):
    for line in process.stdout:
        found = MARKER.search(line)
        if found:
            into.put((found.group(1), found.group(2) or ""))
    into.put(None)


def run_batch(command_for, folder, total, silence, limit=None, environment=None):
    answers = {}
    start = 1
    while start <= total:
        process = subprocess.Popen(command_for(start), cwd=folder, stdout=subprocess.PIPE,
                                   stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                   text=True, errors="replace", preexec_fn=limit,
                                   env={**os.environ, **(environment or {})})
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


def counting_new_blocks(reached):
    def run(folder, total):
        stand_among_suite_files(folder)
        report = os.path.join(folder, "new-blocks.txt")
        run_batch(lambda start: [COVERAGE_BUILD, "mutation-run.r3", "mutants.tsv", str(start)],
                  folder, total, SILENCE_BEFORE_KILLING_R3, limit_r3,
                  {"R3_COVERAGE": reached, "R3_COVERAGE_REPORT": report})
        return {int(number): int(blocks) for number, blocks in map(str.split, read_lines(folder, report))}
    return run


def run_jebol(folder, total):
    unpacked = os.path.join(folder, "unpacked")
    os.makedirs(unpacked, exist_ok=True)
    try:
        return run_batch(lambda start: [java(), "-Xmx1500m", "-Djebol.target=DESKTOP_LINUX",
                                        "-Djava.io.tmpdir=" + unpacked, "-cp", CLASSES,
                                        "dev.jebol.suite.MutantRunner", "mutation-harness.r3",
                                        "mutants.tsv", str(start)],
                         folder, total, SILENCE_BEFORE_KILLING_JEBOL)
    finally:
        shutil.rmtree(unpacked, ignore_errors=True)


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


def settled(answer):
    return kind(answer) in ("value", "error")


def rung_of(left, right):
    if not settled(right):
        return JEBOL_STOPPED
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
        seed, mutation, _ = line.split("\t")
        left, right = both_answers(number, r3, jebol)
        if not settled(left):
            unsettled += 1
            continue
        if left == right:
            continue
        rung = rung_of(left, right)
        source = decoded(line)
        if allowed(entries, source, left, right):
            allowed_count += 1
            continue
        counted[rung] += 1
        rows.append((rung, seed, mutation, source, left, right))
    rows.sort(key=lambda row: RUNGS.index(row[0]))
    write_rows(out, "rung\tseed\tmutation\tsource\tr3\tjebol", rows)
    print("cases %d, %s, allowed %d, R3 timed out, crashed or escaped %d"
          % (len(mutants), ", ".join("%s %d" % (rung, counted[rung]) for rung in RUNGS),
             allowed_count, unsettled))
    return rows, [entry for entry in entries if not entry["matched"]]


def both_answers(number, r3, jebol):
    return tuple(without_what_no_two_runs_share(answers.get(number, "")) for answers in (r3, jebol))


def write_rows(path, header, rows):
    with open(path, "w") as handle:
        handle.write(header + "\n")
        for row in rows:
            handle.write("\t".join(str(column).replace("\n", "\\n") for column in row) + "\n")


def failure_of(rung, left, right):
    return rung, left.split(" #| ")[0] if kind(left) == "error" else "value", \
        right.split(" #| ")[0] if kind(right) == "error" else "value"


def shrink(folder, rows, jobs):
    entries = read_allowlist()
    smallest = {str(index): row for index, row in enumerate(rows) if row[0] != JEBOL_STOPPED}
    still = set(smallest)
    for round_number in range(SHRINKS_AT_MOST):
        if not still:
            break
        with open(os.path.join(folder, "to-shrink.tsv"), "w") as handle:
            handle.writelines("%s\t%s\n" % (index, encoded(smallest[index][3])) for index in sorted(still))
        run_script(folder, r"#SMALLER# \d+", "mutation-shrink.r3", "to-shrink.tsv", "smaller.tsv")
        smaller = read_lines(folder, "smaller.tsv")
        answers = run_everywhere(folder, "shrink-%d" % round_number, smaller, jobs,
                                 [("r3", run_r3), ("jebol", run_jebol)])
        still = set()
        for number, line in enumerate(smaller, 1):
            index, source = line.split("\t")[0], decoded(line)
            left, right = both_answers(number, answers["r3"], answers["jebol"])
            rung, seed, mutation, shortest, was_left, was_right = smallest[index]
            if (settled(left) and left != right and len(source) < len(shortest)
                    and failure_of(rung_of(left, right), left, right) == failure_of(rung, was_left, was_right)
                    and not allowed(entries, source, left, right)):
                smallest[index] = (rung, seed, mutation, source, left, right)
                still.add(index)
    return [smallest.get(str(index), row) for index, row in enumerate(rows)]


def one_row_a_source(rows):
    together = {}
    for rung, seed, _, source, left, right in rows:
        together.setdefault((rung, source, left, right), []).append(seed)
    return [(rung, len(seeds), seeds[0], source, left, right)
            for (rung, source, left, right), seeds in together.items()]


def of_each_failure(rows, how_many):
    seen, kept = {}, []
    for row in rows:
        failure = failure_of(row[0], row[4], row[5]) + (row[1].split(":")[0],)
        seen[failure] = seen.get(failure, 0) + 1
        kept.append((seen[failure], len(kept), row))
    return [row for _, _, row in sorted(kept, key=lambda each: each[:2])[:how_many]]


def run_rounds(folder, seeds, arguments):
    sides = [("r3", run_r3), ("jebol", run_jebol)]
    if arguments.rounds > 1:
        sides.append(("reach", counting_new_blocks(os.path.join(folder, "reached"))))
    every, r3, jebol, seen = [], {}, {}, set()
    for round_number in range(1, arguments.rounds + 1):
        started = time.time()
        mutants = generate(folder, seeds, arguments.per_seed, "mutants.tsv")
        if round_number == 1:
            mutants = ["%s\t[]\t%s" % tuple(line.split("\t")) for line in seeds] + mutants
        mutants = [line for line in mutants if decoded(line) not in seen]
        seen.update(map(decoded, mutants))
        answers = run_everywhere(folder, "round-%d" % round_number, mutants, arguments.jobs, sides)
        r3.update({len(every) + number: answer for number, answer in answers["r3"].items()})
        jebol.update({len(every) + number: answer for number, answer in answers["jebol"].items()})
        every += mutants
        blocks = answers.get("reach", {})
        print("round %d: %d cases, %d blocks of R3's reached for the first time, by %d of them, in %.0fs"
              % (round_number, len(mutants), sum(blocks.values()), sum(1 for new in blocks.values() if new),
                 time.time() - started), flush=True)
        seeds = ["%s+\t%s" % (line.split("\t")[0].rstrip("+"), line.rsplit("\t", 1)[1])
                 for number, line in enumerate(mutants, 1)
                 if blocks.get(number) and settled(answers["r3"].get(number, ""))]
        if not seeds:
            break
    return every, r3, jebol


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--seeds", default="suite,corpus,library")
    parser.add_argument("--files", default="", help="only these suite files and corpus files")
    parser.add_argument("--per-seed", type=int, default=20)
    parser.add_argument("--jobs", type=int, default=3)
    parser.add_argument("--shrink", type=int, default=200, help="how many differences to shrink")
    parser.add_argument("--rounds", type=int, default=1, help="rounds to run; past the first, the seeds are the "
                        "mutants that reached code of R3's nothing before them had")
    arguments = parser.parse_args()
    if arguments.rounds > 1 and not os.path.exists(COVERAGE_BUILD):
        sys.exit("--rounds needs " + COVERAGE_BUILD + ": run scripts/build-r3.sh --coverage")
    names = [name for name in arguments.files.split(",") if name]
    round_folder = os.path.join(REPO, "build", "mutation-sweep", time.strftime("%Y%m%d-%H%M%S"))
    lay_out(round_folder)
    candidates = seed_lines(round_folder, arguments.seeds.split(","), names)
    seeds = seeds_r3_answers(round_folder, candidates, arguments.jobs)
    with open(os.path.join(round_folder, "kept-seeds.tsv"), "w") as handle:
        handle.write("\n".join(seeds) + "\n")
    mutants, r3, jebol = run_rounds(round_folder, seeds, arguments)
    with open(os.path.join(round_folder, "answers.tsv"), "w") as handle:
        handle.write("case\tseed\tr3\tjebol\n")
        for number, line in enumerate(mutants, 1):
            handle.write("%d\t%s\t%s\t%s\n" % (number, line.split("\t")[0], r3.get(number, ""),
                                               jebol.get(number, "")))
    crashes = [n for n, answer in r3.items() if answer == "crash"]
    if crashes:
        print("R3 died on %d cases: %s" % (len(crashes), crashes[:20]))
    rows, unmatched = compare(mutants, r3, jebol, os.path.join(round_folder, "differences.tsv"))
    if not names and arguments.seeds == parser.get_default("seeds"):
        for entry in unmatched:
            print("allowlist line nothing matched: %s %s" % (entry["what"], entry["pattern"]))
    started = time.time()
    shrunk = one_row_a_source(shrink(round_folder, of_each_failure(rows, arguments.shrink), arguments.jobs))
    write_rows(os.path.join(round_folder, "shrunk.tsv"), "rung\tcases\tseed\tsource\tr3\tjebol", shrunk)
    print("shrunk to %d in %.0fs" % (len(shrunk), time.time() - started))
    for rung, cases, seed, source, left, right in shrunk[:15]:
        print("\n%s: %d like it, first %s\n  %s\n  r3    %s\n  jebol %s"
              % (rung, cases, seed, source[:200], left[:200], right[:200]))
    print("\n" + os.path.join(round_folder, "shrunk.tsv"))


if __name__ == "__main__":
    main()
