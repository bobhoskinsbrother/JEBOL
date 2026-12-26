#!/usr/bin/env python3

import argparse
import os
import shutil
import subprocess
import sys

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FIXTURES = os.path.join(REPO, "src", "testFixtures", "resources", "dev", "jebol")
PROBE = os.path.join(FIXTURES, "what-a-build-holds.r3")
SCRATCH = os.path.join(REPO, "build", "what-bulk-adds")


def held_by(product, build):
    program = os.path.join(REPO, build)
    if not os.access(program, os.X_OK):
        sys.exit(f"no ./{build}: run scripts/build-r3.sh {product} {build} first")
    folder = os.path.join(SCRATCH, product)
    shutil.rmtree(folder, ignore_errors=True)
    os.makedirs(folder)
    shutil.copy(PROBE, os.path.join(folder, "probe.r3"))
    run = subprocess.run([program, "--quiet", "--secure", "allow", "probe.r3"], cwd=folder,
                         capture_output=True, text=True, timeout=60, stdin=subprocess.DEVNULL)
    held = {line for line in run.stdout.splitlines() if line.count("\t") == 1}
    if run.returncode != 0 or "base\t64" not in held:
        sys.exit(f"./{build} did not finish the probe:\n{run.stdout[-2000:]}{run.stderr[-2000:]}")
    return held


def main():
    asked = argparse.ArgumentParser()
    asked.add_argument("--out", default=os.path.join(FIXTURES, "what-only-r3-bulk-holds.tsv"))
    out = asked.parse_args().out
    core = held_by("core", "r3-core")
    bulk = held_by("bulk", "r3-head")
    only_core = sorted(core - bulk)
    if only_core:
        sys.exit("Core holds what Bulk does not, so the two are not builds of one source:\n"
                 + "\n".join(only_core))
    only_bulk = sorted(bulk - core)
    with open(out, "w") as writing:
        writing.write("\n".join(only_bulk) + "\n")
    print(f"{len(core)} in Core, {len(bulk)} in Bulk, {len(only_bulk)} only in Bulk: {out}")


if __name__ == "__main__":
    main()
