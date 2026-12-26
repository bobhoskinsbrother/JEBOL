"""Measure where a JEBOL boot goes, and how fast the interpreter runs.

    python3 scripts/timing.py boot [runs]
    python3 scripts/timing.py speed [workload...]
    python3 scripts/timing.py examples before.jar after.jar [pairs]
    python3 scripts/timing.py native [processes]

`native` compares two programs gcc or clang made from C at -O2: R3 from
`scripts/build-r3.sh`, and the C TeaVM makes of JEBOL from
`./gradlew -p ios compileNative`. The shipped jar is a third column. It runs
`scripts/workloads.r3` and `scripts/examples.r3`, checks every result against
R3's, and prints the median time per batch, then the time to start, the most
memory held and the size of the program. Run it on an idle machine.

`examples` compares two shipped jars built with ./gradlew jar. It checks the
result of every job against R3, discards five warmup rounds and takes the
median of the next five in each fresh process. Times are per batch in ms.
Positive savings mean the second jar took less time.

`boot` builds interpreters on the JVM and prints the first call, then the
median, p95, min and max of `runs` (default 20) warm `AnInterpreter.create()`,
for the core alone and then with every optional part.

`speed` runs every workload in `src/testFixtures/resources/timing` through a real
Rebol 3.22.5 (`./r3-head`) and through JEBOL on the JVM, and prints one table:
the milliseconds each took as each interpreter measures itself (`stats/timer`
around the timed expression), the values each walked (`stats/evals`), and the
ratio.

Boot and speed need the test fixtures and the optional parts compiled first:
`./gradlew :desktop:installDist :desktop:testFixturesClasses`.

What the workload files isolate, one each:

  * `count-global`   a set-word on a global, a native call and arithmetic
  * `count-local`    the same loop with the counter in a function's own slot
  * `calls`          one function call per iteration
  * `fib`            self-recursive calls and control flow
  * `series`         growing a block with `append`
  * `strings`        growing a string a character at a time
  * `lookup`         a path into a context object

Reading the numbers:

  * The JVM side is a fresh process per workload, so JVM startup is inside
    `time` but outside the figure the table uses, which is the workload's own
    `stats/timer` around the timed expression only.
  * A fresh JVM runs the first, un-JITted part of a workload necessarily
    slower. With the sizes here that prefix is a small share; treat small
    ratios between nearby workloads as noise and large ones as findings.
  * `stats/evals` counts values walked. Each interpreter counts its own way,
    and both count on every step.
  * Sizes are chosen for JEBOL to take about a second each. Only the ratios
    mean anything across machines.
"""
import glob
import os
import re
import shutil
import statistics
import subprocess
import sys
import time

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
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
])
OPTIONAL_PARTS = ":".join(sorted(
    glob.glob(os.path.join(REPO, "optional", "*", "build", "classes", "java", "main"))
    + glob.glob(os.path.join(REPO, "optional", "*", "build", "resources", "main"))))
WORKLOADS = os.path.join(REPO, "src", "testFixtures", "resources", "timing")
JOB_LINE = re.compile(r"(\S+) (\d+) (\d+) ([0-9A-F]{64})")
ANSWER = re.compile(r"workload (\S+) evals (\d+) ms (\d+)")


def java():
    from_environment = os.environ.get("JAVA_HOME")
    if from_environment and os.path.exists(os.path.join(from_environment, "bin", "java")):
        return os.path.join(from_environment, "bin", "java")
    downloaded = sorted(glob.glob(os.path.expanduser(
        "~/.gradle/jdks/eclipse_adoptium-25*/jdk-*/Contents/Home/bin/java")))
    if downloaded:
        return downloaded[-1]
    return shutil.which("java") or "java"


def boot(asked_for):
    failed = 0
    for carried, path in (("the core alone", CLASSES),
                          ("with every optional part", CLASSES + ":" + OPTIONAL_PARTS)):
        finished = subprocess.run([java(), "-cp", path, "dev.jebol.timing.BootTime"] + asked_for[:1],
                                  cwd=REPO, text=True,
                                  stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        sys.stdout.write(carried + "\n" + finished.stdout)
        failed = failed or finished.returncode
    return failed


def workload_files(asked_for):
    if asked_for:
        return [os.path.join(WORKLOADS, name if name.endswith(".r3") else name + ".r3")
                for name in asked_for]
    return sorted(glob.glob(os.path.join(WORKLOADS, "*.r3")))


def ran(file, interpreter):
    if interpreter == "r3":
        command = [os.path.join(REPO, "r3-head"), file]
    else:
        command = [java(), "-cp", CLASSES, "dev.jebol.timing.SpeedRunner", file]
    try:
        finished = subprocess.run(command, cwd=REPO, text=True, timeout=600,
                                  stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    except subprocess.TimeoutExpired:
        return None, "gave up after ten minutes"
    found = ANSWER.search(finished.stdout)
    if not found:
        return None, finished.stdout.strip()[-300:]
    return (int(found.group(2)), int(found.group(3))), None


def speed(asked_for):
    rows = []
    for file in workload_files(asked_for):
        name = os.path.basename(file)[:-3]
        one = {}
        for interpreter in ("r3", "jebol"):
            measured, problem = ran(file, interpreter)
            if problem is not None:
                print("=== %s: %s said: %s" % (name, interpreter, problem))
                return 1
            one[interpreter] = measured
        rows.append((name, one["jebol"], one["r3"]))
    print("%-14s %10s %12s %10s %12s %8s" %
          ("workload", "jebol ms", "jebol evals", "r3 ms", "r3 evals", "ratio"))
    for name, jebol, r3 in rows:
        ratio = jebol[1] / r3[1] if r3[1] else float("inf")
        print("%-14s %10d %12d %10d %12d %7.1fx" %
              (name, jebol[1], jebol[0], r3[1], r3[0], ratio))
    return 0


JOBS = ("source-index", "palette-json", "phonetic-index")


def measure_examples(command, expected):
    run = subprocess.run([*command, "scripts/examples.r3"], cwd=REPO, text=True,
                         stdout=subprocess.PIPE, timeout=180, check=True)
    samples = {job: [] for job in JOBS}
    for line in run.stdout.splitlines():
        job, micros, size, digest = line.split()
        if int(size) <= 0 or int(micros) <= 0 or not re.fullmatch("[0-9A-F]{64}", digest):
            raise ValueError(f"Invalid measurement: {line}")
        if expected.setdefault(job, (size, digest)) != (size, digest):
            raise ValueError(f"{command} disagrees with R3: {line}")
        samples[job].append(int(micros) / 1000)
    if any(len(values) != 10 for values in samples.values()):
        raise ValueError(f"Expected ten rounds from {command}: {run.stdout}")
    return {job: statistics.median(values[5:]) for job, values in samples.items()}


def examples(before, after, pairs="8"):
    pairs = int(pairs)
    if pairs < 2 or pairs % 2:
        raise ValueError("Use an even number of pairs to balance the order")
    expected = {}
    reference = measure_examples(["./r3-head", "-qs"], expected)
    results = [[], []]
    for pair in range(pairs):
        for side in (0, 1) if pair % 2 == 0 else (1, 0):
            jar = os.path.abspath((before, after)[side])
            times = measure_examples([java(), "-Xmx1g", "-jar", jar], expected)
            results[side].append(times)
            print(pair + 1, jar, times, flush=True)
    print("job             R3 ms   before    after    saved    pair range       faster")
    for job in JOBS:
        base, changed = [[run[job] for run in runs] for runs in results]
        savings = [100 * (1 - b / a) for a, b in zip(base, changed)]
        print(f"{job:14} {reference[job]:6.2f} {statistics.median(base):8.2f} "
              f"{statistics.median(changed):8.2f} {statistics.median(savings):7.2f}% "
              f"{min(savings):6.2f}..{max(savings):6.2f}%   "
              f"{sum(x > 0 for x in savings)}/{pairs}")
    return 0


NATIVE_R3 = os.path.join(REPO, "r3-head")
NATIVE_JEBOL = os.path.join(REPO, "ios", "build", "native", "jebol")
MODULES = os.path.join(REPO, "build", "native-modules")
JAR = os.path.join(REPO, "build", "libs", "jebol-full-3.22.5.jar")
SIDES = {
    "R3": {"program": NATIVE_R3, "rounds": 10, "warmup": 0,
           "command": lambda expression: [NATIVE_R3, "-qs", "--do", expression]},
    "JEBOL C": {"program": NATIVE_JEBOL, "rounds": 2, "warmup": 0,
                "command": lambda expression: [NATIVE_JEBOL, f"system/options/modules: %/build/native-modules/ {expression}", REPO]},
    "JEBOL JVM": {"program": JAR, "rounds": 10, "warmup": 5,
                  "command": lambda expression: [java(), "-Xmx1g", "-jar", JAR, "-qs", "--do", expression]},
}


def run_measured(command):
    began = time.perf_counter()
    process = subprocess.Popen(command, cwd=REPO, text=True, stdout=subprocess.PIPE)
    output = process.stdout.read()
    _, status, used = os.wait4(process.pid, 0)
    process.returncode = os.waitstatus_to_exitcode(status)
    if process.returncode != 0:
        raise ValueError(f"{command} ended with {process.returncode}: {output[-300:]}")
    held = used.ru_maxrss / (1024 * 1024 if sys.platform == "darwin" else 1024)
    return output, (time.perf_counter() - began) * 1000, held


def take_samples(side, script, expected, samples):
    output, _, held = run_measured(
        side["command"](f"rounds: {side['rounds']} do %scripts/{script}.r3"))
    rounds = {}
    for line in output.splitlines():
        found = JOB_LINE.fullmatch(line.strip())
        if found:
            job, micros, size, digest = found.groups()
            if expected.setdefault(job, (size, digest)) != (size, digest):
                raise ValueError(f"{side['program']} disagrees with R3: {line}")
            rounds.setdefault(job, []).append(int(micros) / 1000)
    if not rounds or any(len(times) != side["rounds"] for times in rounds.values()):
        raise ValueError(f"Expected {side['rounds']} rounds from {side['program']}: {output[-300:]}")
    for job, times in rounds.items():
        samples.setdefault(job, []).extend(times[side["warmup"]:])
    return held


def native(processes="2"):
    os.makedirs(MODULES, exist_ok=True)
    expected = {}
    samples = {name: {} for name in SIDES}
    started = {name: [] for name in SIDES}
    held = {name: {} for name in SIDES}
    for turn in range(int(processes)):
        for name, side in SIDES.items():
            for script in ("workloads", "examples"):
                most = take_samples(side, script, expected, samples[name])
                held[name][script] = max(most, held[name].get(script, 0))
            started[name] += [run_measured(side["command"]("1"))[1] for _ in range(5)]
    print("%-18s %10s %10s %10s %8s %8s" % ("ms per batch", *SIDES, "C / R3", "JVM / R3"))
    for job in samples["R3"]:
        print_row(job, [statistics.median(samples[name][job]) for name in SIDES])
    print_row("to start", [statistics.median(started[name]) for name in SIDES])
    for script in ("workloads", "examples"):
        print_row(f"MB, {script}", [held[name][script] for name in SIDES])
    print_row("MB on disk", [os.path.getsize(side["program"]) / 1024 / 1024 for side in SIDES.values()])
    return 0


def print_row(what, measures):
    print("%-18s %10.2f %10.2f %10.2f %7.1fx %7.1fx" %
          (what, *measures, measures[1] / measures[0], measures[2] / measures[0]))


def main():
    if len(sys.argv) in (4, 5) and sys.argv[1] == "examples":
        return examples(*sys.argv[2:])
    if len(sys.argv) in (2, 3) and sys.argv[1] == "native":
        return native(*sys.argv[2:])
    if len(sys.argv) < 2 or sys.argv[1] not in ("boot", "speed"):
        print(__doc__)
        return 2
    return boot(sys.argv[2:]) if sys.argv[1] == "boot" else speed(sys.argv[2:])


if __name__ == "__main__":
    sys.exit(main())
