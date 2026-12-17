#!/usr/bin/env python3
"""Lists every text the Kotlin code looks up with tr("...") that has no resource yet."""
import re, os, sys
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))
src = os.path.join(ROOT, 'app/src/main/java')
ids = open(os.path.join(src, 'org/biskup/amble/data/StringIds.kt')).read()
known = set(re.findall(r'^\s*"((?:[^"\\]|\\.)*)" to R\.', ids, re.M))
missing = {}
for d, _, fs in os.walk(src):
    for f in fs:
        if not f.endswith('.kt') or f == 'StringIds.kt': continue
        text = open(os.path.join(d, f)).read()
        for m in re.finditer(r'\b(?:tr|trPlural)\(\s*"((?:[^"\\]|\\.)*)"', text):
            key = m.group(1).replace('\\"', '"').replace('\\n', '\n')
            if key not in known: missing.setdefault(key, f)
        # texts passed through a `when` into tr(): list entries "..." directly after `->` are not checked
for k, f in sorted(missing.items()): print(f'{f}: {k!r}')
print(len(missing), 'missing', file=sys.stderr)
