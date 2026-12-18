import json
import re
import subprocess
import sys
from xml.sax.saxutils import quoteattr, escape


def read_tests(bundle):
    printed = subprocess.run(
        ["xcrun", "xcresulttool", "get", "test-results", "tests", "--path", bundle],
        check=True, capture_output=True, text=True).stdout
    return json.loads(printed)


def seconds(node):
    if "durationInSeconds" in node:
        return float(node["durationInSeconds"])
    found = re.match(r"([0-9.]+)", node.get("duration", "0"))
    return float(found.group(1)) if found else 0.0


def cases_in(node, suite=None):
    kind = node.get("nodeType")
    if kind == "Test Case":
        yield suite or "unnamed", node
        return
    if kind == "Test Suite":
        suite = node.get("name")
    for child in node.get("children", []):
        yield from cases_in(child, suite)


def failure_text(case):
    return "\n".join(child.get("name", "") for child in case.get("children", [])
                     if child.get("nodeType") == "Failure Message")


def write_suites(tests, folder):
    suites = {}
    for suite, case in (pair for root in tests.get("testNodes", []) for pair in cases_in(root)):
        suites.setdefault(suite, []).append(case)
    counts = {"tests": 0, "failures": 0, "skipped": 0}
    for suite, cases in suites.items():
        failed = [case for case in cases if case.get("result") == "Failed"]
        skipped = [case for case in cases if case.get("result") == "Skipped"]
        counts["tests"] += len(cases)
        counts["failures"] += len(failed)
        counts["skipped"] += len(skipped)
        lines = [f'<testsuite name={quoteattr(suite)} tests="{len(cases)}" failures="{len(failed)}" '
                 f'errors="0" skipped="{len(skipped)}" time="{sum(map(seconds, cases)):.3f}">']
        for case in cases:
            lines.append(f'  <testcase classname={quoteattr(suite)} name={quoteattr(case.get("name", ""))} '
                         f'time="{seconds(case):.3f}">')
            if case.get("result") == "Failed":
                lines.append(f'    <failure message="failed">{escape(failure_text(case))}</failure>')
            elif case.get("result") == "Skipped":
                lines.append("    <skipped/>")
            lines.append("  </testcase>")
        lines.append("</testsuite>")
        with open(f"{folder}/TEST-{suite}.xml", "w", encoding="utf-8") as written:
            written.write('<?xml version="1.0" encoding="UTF-8"?>\n' + "\n".join(lines) + "\n")
    return counts


def main():
    bundle, folder = sys.argv[1], sys.argv[2]
    counts = write_suites(read_tests(bundle), folder)
    print(f'{counts["tests"]} tests, {counts["failures"]} failed, {counts["skipped"]} skipped')


if __name__ == "__main__":
    main()
