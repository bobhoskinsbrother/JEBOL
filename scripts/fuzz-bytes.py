#!/usr/bin/env python3
"""Feeds damaged files to everything of JEBOL's that reads bytes, and prints what escapes.

    scripts/fuzz-bytes.py                      300 cases of every target
    scripts/fuzz-bytes.py --cases 5000 png gif  5,000 cases of two of them
    scripts/fuzz-bytes.py --from 5000           cases nobody has run yet

A case number always makes the same bytes. Each target runs in a JVM of its own,
and a file that brings out a fault is kept in build/fuzz/found.
"""
import argparse
import concurrent.futures
import glob
import os
import subprocess
import sys

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TARGETS = os.path.join(REPO, "scripts", "fuzz-bytes.txt")
OUT = os.path.join(REPO, "build", "fuzz")
JARS = ["build/libs/jebol-full-*.jar", "build/libs/jebol-*-test-fixtures.jar",
        "desktop/build/libs/desktop-*-test-fixtures.jar", "test-targets/build/libs/test-targets-*.jar",
        "extensions/*/build/libs/jebol-*.jar"]
WITH_LIBRARIES_OF_THEIR_OWN = ("sqlite", "postgres")
BUILDS = [":desktop:fullJar", ":testFixturesJar", ":desktop:testFixturesJar", ":test-targets:jar"]


def target_names():
    with open(TARGETS) as listed:
        return [line.split("\t")[0] for line in listed if line.strip() and not line.startswith("#")]


def classpath():
    jars = [jar for pattern in JARS for jar in sorted(glob.glob(os.path.join(REPO, pattern)))]
    return os.pathsep.join(jar for jar in jars
                           if not any("jebol-" + name in os.path.basename(jar) for name in WITH_LIBRARIES_OF_THEIR_OWN)
                           and not ("extensions" in jar and "test" in os.path.basename(jar)))


def fuzz(name, first, cases, minutes):
    log = os.path.join(OUT, name + ".log")
    command = ["java", "-Xmx512m", "-Djava.awt.headless=true", "-cp", classpath(), "org.jebol.suite.ByteFuzzer",
               TARGETS, name, str(first), str(cases), os.path.join(OUT, "found")]
    with open(log, "w") as writing:
        try:
            code = subprocess.run(command, stdout=writing, stderr=subprocess.STDOUT, timeout=minutes * 60).returncode
        except subprocess.TimeoutExpired:
            code = "stopped after %d minutes" % minutes
    with open(log, errors="replace") as reading:
        lines = reading.read().splitlines()
    faults = [line for line in lines if line.startswith("fault\t")]
    done = [line for line in lines if line.startswith("done\t")]
    if not done:
        faults.append("fault\tnever finished (%s), after: %s" % (code, " / ".join(lines[-3:])[:400]))
    return name, faults, done[0].split("\t")[2] if done else "?"


def main():
    asked = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    asked.add_argument("targets", nargs="*")
    asked.add_argument("--cases", type=int, default=300)
    asked.add_argument("--from", dest="first", type=int, default=0)
    asked.add_argument("--processes", type=int, default=4)
    asked.add_argument("--minutes", type=int, default=10, help="the longest one target may take")
    given = asked.parse_args()
    extensions = [":extensions:%s:jar" % name for name in sorted(os.listdir(os.path.join(REPO, "extensions")))
                  if name not in WITH_LIBRARIES_OF_THEIR_OWN and os.path.isdir(os.path.join(REPO, "extensions", name))]
    subprocess.run([os.path.join(REPO, "gradlew"), "-q"] + BUILDS + extensions, cwd=REPO, check=True)
    os.makedirs(os.path.join(OUT, "found"), exist_ok=True)
    found = 0
    with concurrent.futures.ThreadPoolExecutor(given.processes) as pool:
        running = [pool.submit(fuzz, name, given.first, given.cases, given.minutes)
                   for name in given.targets or target_names()]
        for one in concurrent.futures.as_completed(running):
            name, faults, out_of_memory = one.result()
            found += len(faults)
            print("%-16s %d faults, %s refused for want of memory" % (name, len(faults), out_of_memory), flush=True)
            for fault in faults[:5]:
                print("    " + fault.replace("fault\t", "", 1).replace("\t", " ")[:400], flush=True)
    print("%d faults" % found)
    sys.exit(1 if found else 0)


if __name__ == "__main__":
    main()
