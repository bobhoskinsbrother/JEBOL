#!/usr/bin/env python3
"""Ask osv.dev whether a library that comes with an extension has a known vulnerability.

Run by hand, and before a release: it reaches the internet, so no suite runs it.
The libraries are what Gradle resolves for each extension's jvmLibraries, so none
can be forgotten here. An old Postgres driver with a known hole is asked about
too: if that comes back clean, the answer about the others means nothing.
"""

import json
import re
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASK = "https://api.osv.dev/v1/querybatch"
KNOWN_BAD = ("org.postgresql:postgresql", "42.7.1")
LIBRARY = re.compile(r"--- ([\w.-]+:[\w.-]+):([\w.-]+)(?: -> ([\w.-]+))?")


def libraries_of(extension):
    listed = subprocess.run(
        [str(ROOT / "gradlew"), "-q", f":extensions:{extension}:dependencies", "--configuration", "jvmLibraries"],
        cwd=ROOT, capture_output=True, text=True, check=True).stdout
    return {(name, chosen or asked) for name, asked, chosen in LIBRARY.findall(listed)}


def vulnerabilities_in(libraries):
    queries = [{"package": {"ecosystem": "Maven", "name": name}, "version": version} for name, version in libraries]
    request = urllib.request.Request(ASK, json.dumps({"queries": queries}).encode(),
                                     {"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=60) as reply:
        results = json.load(reply)["results"]
    return {library: [each["id"] for each in result.get("vulns", [])]
            for library, result in zip(libraries, results)}


def main():
    with_libraries = sorted(build.parent.name for build in ROOT.glob("extensions/*/build.gradle.kts")
                            if "jvmLibraries(" in build.read_text())
    libraries = sorted(set().union(*(libraries_of(extension) for extension in with_libraries)))
    if not libraries:
        sys.exit("found no libraries to ask about, so nothing was checked")
    found = vulnerabilities_in([KNOWN_BAD, *libraries])
    if not found[KNOWN_BAD]:
        sys.exit(f"{KNOWN_BAD[0]} {KNOWN_BAD[1]} came back clean, so this proves nothing")
    for name, version in libraries:
        print(f"{name} {version}: {', '.join(found[(name, version)]) or 'none known'}")
    sys.exit(1 if any(found[library] for library in libraries) else 0)


if __name__ == "__main__":
    main()
