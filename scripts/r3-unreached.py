"""Which code of R3's a mutation sweep never entered.

`scripts/build-r3.sh --coverage` builds an R3 that marks every block of code it
enters in a file, and `scripts/mutation-sweep.py --rounds 4` leaves that file in
its round's folder as `reached`. This names the blocks of rebol3-source/src/core/
nothing entered, by file, function and line. The libraries R3 carries in folders
of their own (Brotli, mbedTLS, libdeflate and the like) are left out.

    python3 scripts/r3-unreached.py build/mutation-sweep/<time>/reached [--out FILE]

It prints one line a file: blocks, blocks entered, and functions no case
entered. With --out it writes every block left, one a line.
"""
import argparse
import collections
import os
import re
import subprocess

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
COVERAGE_BUILD = os.path.join(REPO, "build", "r3", "r3-coverage")
CORE = "/rebol3-source/src/core/"


def program_start():
    names = subprocess.run(["nm", COVERAGE_BUILD], capture_output=True, text=True, check=True).stdout
    return int(re.search(r"^([0-9a-f]+) \w __executable_start$", names, re.MULTILINE).group(1), 16)


def blocks():
    code = subprocess.run(["objdump", "-d", "--no-show-raw-insn", COVERAGE_BUILD],
                          capture_output=True, text=True, check=True).stdout
    return [int(found, 16) for found in
            re.findall(r"call.*<__sanitizer_cov_trace_pc>\n\s*([0-9a-f]+):", code)]


def places(addresses):
    named = subprocess.run(["addr2line", "-f", "-e", COVERAGE_BUILD],
                           input="\n".join("%x" % (address - 1) for address in addresses),
                           capture_output=True, text=True, check=True).stdout.split("\n")
    return [(named[at], named[at + 1].split(" ")[0]) for at in range(0, 2 * len(addresses), 2)]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("reached", nargs="+")
    parser.add_argument("--out")
    arguments = parser.parse_args()
    marks = []
    for path in arguments.reached:
        with open(path, "rb") as handle:
            marks.append(handle.read())
    reached = [max(marked) for marked in zip(*marks)]
    start, addresses = program_start(), blocks()
    files = collections.defaultdict(lambda: [0, 0])
    functions = collections.defaultdict(lambda: [0, 0])
    left = []
    for address, (function, place) in zip(addresses, places(addresses)):
        if CORE not in place:
            continue
        path, line = place.rsplit(":", 1)
        name, entered = path.split(CORE, 1)[1], reached[address - start]
        if "/" in name:
            continue
        for counted in (files[name], functions[(name, function)]):
            counted[0] += 1
            counted[1] += entered
        if not entered:
            left.append((name, int(line) if line.isdigit() else 0, function))
    untouched = collections.defaultdict(list)
    for (name, function), (_, entered) in sorted(functions.items()):
        if not entered:
            untouched[name].append(function)
    for name, (total, entered) in sorted(files.items(), key=lambda each: each[1][1] - each[1][0]):
        print("%-28s %5d of %5d  %s" % (name, entered, total, " ".join(untouched[name])[:160]))
    print("%-28s %5d of %5d" % ("all of core", sum(f[1] for f in files.values()), sum(f[0] for f in files.values())))
    if arguments.out:
        with open(arguments.out, "w") as handle:
            handle.writelines("%s\t%d\t%s\n" % each for each in sorted(set(left)))


if __name__ == "__main__":
    main()
