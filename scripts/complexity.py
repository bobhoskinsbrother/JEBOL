#!/usr/bin/env python3
import glob
import os
import re
import sys

BRANCH = re.compile(r'\b(if|while|for|case|catch)\b|&&|\|\||\?(?!\.)|\bwhen\b')

SIGNATURE = re.compile(
    r'^\s{4}(?:@\w+\s+)*'
    r'(?:(?:public|private|protected|static|final|abstract|default'
    r'|synchronized|native)\s+)*'
    r'[\w<>,\[\]\.\? ]+\s+(\w+)\s*\(')

CEILINGS = 'scripts/complexity-ceilings.txt'


def blanked(match):
    return '\n' * match.group(0).count('\n')


def scrubbed(text):
    text = re.sub(r'"""(.|\n)*?"""', blanked, text)
    text = re.sub(r"'(\\.|[^'\\])'", "''", text)
    text = re.sub(r'"(\\.|[^"\\\n])*"', '""', text)
    text = re.sub(r'/\*(.|\n)*?\*/', blanked, text)
    return re.sub(r'//[^\n]*', '', text)


def methodsIn(path):
    raw = open(path).read()
    lines = scrubbed(raw).split('\n')
    if len(lines) != len(raw.split('\n')):
        raise AssertionError(f'{path}: scrubbing moved the line numbers')
    at = 0
    while at < len(lines):
        found = SIGNATURE.match(lines[at])
        if not found or lines[at].rstrip().endswith(';'):
            at += 1
            continue
        depth, opened, end = 0, False, at
        while end < len(lines):
            depth += lines[end].count('{') - lines[end].count('}')
            opened = opened or '{' in lines[end]
            if opened and depth <= 0:
                break
            end += 1
        if end >= len(lines):
            at += 1
            continue
        body = '\n'.join(lines[at:end + 1])
        yield (1 + len(BRANCH.findall(body)),
               os.path.basename(path), found.group(1), at + 1, end - at + 1)
        at = end + 1


def everyMethod():
    measured = []
    for project in ('', 'desktop/', 'web/'):
        for path in sorted(glob.glob(project + 'src/main/java/**/*.java', recursive=True)):
            measured.extend(methodsIn(path))
    return measured


def report(measured, howMany):
    print(f'{len(measured)} methods measured')
    for score, where, name, line, span in sorted(measured, reverse=True)[:howMany]:
        print(f'  cc={score:4}  {span:5} lines  {where}:{line}  {name}')
    for limit in (10, 15, 25, 40):
        print(f'over {limit}: {len([m for m in measured if m[0] > limit])}')


def checkCeilings(measured):
    if not os.path.exists(CEILINGS):
        print(f'no {CEILINGS} yet -- writing what is there now')
        writeCeilings(measured)
        return 0
    recorded = {}
    for row in open(CEILINGS):
        if row.strip() and not row.startswith('#'):
            score, name = row.split(None, 1)
            recorded[name.strip()] = int(score)
    risen = []
    for score, where, name, line, _ in measured:
        was = recorded.get(f'{where}:{name}')
        if was is not None and score > was:
            risen.append((f'{where}:{name}', was, score, line))
    for name, was, now, line in sorted(risen, key=lambda r: r[1] - r[2]):
        print(f'  {name}  was {was}, now {now}  (line {line})')
    if risen:
        print(f'\n{len(risen)} method(s) do more deciding than they used to.')
        return 1
    print('nothing has got worse')
    return 0


def writeCeilings(measured):
    worst = {}
    for score, where, name, _, _ in measured:
        key = f'{where}:{name}'
        worst[key] = max(worst.get(key, 0), score)
    with open(CEILINGS, 'w') as written:
        for key in sorted(worst, key=lambda k: (-worst[k], k)):
            if worst[key] > 5:
                written.write(f'{worst[key]}\t{key}\n')
    print(f'wrote {CEILINGS}')


if __name__ == '__main__':
    everything = everyMethod()
    if '--ceilings' in sys.argv:
        sys.exit(checkCeilings(everything))
    if '--write-ceilings' in sys.argv:
        writeCeilings(everything)
        sys.exit(0)
    asked = [a for a in sys.argv[1:] if a.isdigit()]
    report(everything, int(asked[0]) if asked else 20)
