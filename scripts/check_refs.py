#!/usr/bin/env python3
"""Fail-fast check: every R.<type>.<name> used in Java/Kotlin and every @type/name used in
res XML must be defined in the app's own resources (all source sets under app/src/*).
Catches 'cannot find symbol R.id.x' / AAPT 'resource not found' before the slow Gradle build.

Usage: python3 scripts/check_refs.py [--root DIR] [--baseline FILE] [--write-baseline FILE]
  --baseline        ignore kind/name entries listed in FILE (resources provided by libraries)
  --write-baseline  write the current kind/name set to FILE and exit 0
Only app-owned resource types are checked (style/theme names may come from libraries).
"""
import glob
import os
import re
import sys

ARGS = sys.argv[1:]


def opt(name, default=None):
    return ARGS[ARGS.index(name) + 1] if name in ARGS else default


ROOT = os.path.abspath(opt('--root', os.path.join(os.path.dirname(__file__), '..')))
BASELINE = opt('--baseline')
WRITE_BASELINE = opt('--write-baseline')

EXCLUDED_SETS = ('androidTest', 'test')


def source_sets(sub):
    out = []
    for d in sorted(glob.glob(os.path.join(ROOT, 'app/src/*/' + sub))):
        if os.path.basename(os.path.dirname(d)) not in EXCLUDED_SETS:
            out.append(d)
    return out


RES_DIRS = source_sets('res')
SRC_DIRS = source_sets('java') + source_sets('kotlin')

CHECK = {'id', 'layout', 'string', 'drawable', 'mipmap', 'anim', 'color', 'dimen', 'menu', 'xml',
         'raw', 'plurals', 'array', 'bool', 'integer', 'attr', 'font', 'animator'}
FILE_DIR_TYPES = {'layout', 'drawable', 'mipmap', 'anim', 'menu', 'xml', 'raw', 'font', 'animator', 'color'}
defined = {t: set() for t in CHECK | {'style'}}


def norm(n):
    return n.replace('.', '_')


def read(path):
    return open(path, encoding='utf-8', errors='ignore').read()


def collect_definitions():
    for res in RES_DIRS:
        for d in sorted(os.listdir(res)):
            p = os.path.join(res, d)
            if not os.path.isdir(p):
                continue
            t = d.split('-')[0]
            for f in os.listdir(p):
                if t in FILE_DIR_TYPES:
                    defined[t].add(norm(f.rsplit('.', 1)[0]))
                if not f.endswith('.xml'):
                    continue
                txt = read(os.path.join(p, f))
                for m in re.finditer(r'@\+id/([\w.]+)', txt):
                    defined['id'].add(norm(m.group(1)))
                if t != 'values':
                    continue
                tag = (r'<(string|plurals|string-array|integer-array|array|attr|style|color|dimen|'
                       r'bool|integer|item|fraction|public)\b[^>]*?\bname="([\w.]+)"[^>]*>')
                for m in re.finditer(tag, txt):
                    kind, name = m.group(1), norm(m.group(2))
                    if kind in ('string-array', 'integer-array', 'array'):
                        defined['array'].add(name)
                    elif kind == 'item':
                        mt = re.search(r'type="(\w+)"', m.group(0))
                        if mt and mt.group(1) in defined:
                            defined[mt.group(1)].add(name)
                    elif kind in defined:
                        defined[kind].add(name)
                for m in re.finditer(r'<attr\s+name="([\w.]+)"', txt):
                    defined['attr'].add(norm(m.group(1)))


problems = []


def add(kind, name, where):
    if kind in CHECK and norm(name) not in defined[kind]:
        problems.append((kind, name, where))


def scan_sources():
    for src in SRC_DIRS:
        for dp, _, fs in os.walk(src):
            for f in fs:
                if not f.endswith(('.java', '.kt')):
                    continue
                path = os.path.join(dp, f)
                for i, line in enumerate(read(path).split('\n'), 1):
                    s = line.split('//')[0]
                    for m in re.finditer(r'(?<![\w.])(?:com\.fadcam\.)?R\.(\w+)\.(\w+)', s):
                        add(m.group(1), m.group(2), '%s:%d' % (os.path.relpath(path, ROOT), i))


def scan_xml():
    for res in RES_DIRS:
        for dp, _, fs in os.walk(res):
            for f in fs:
                if not f.endswith('.xml'):
                    continue
                path = os.path.join(dp, f)
                txt = read(path)
                for m in re.finditer(r'(?<![\w+:])@(?!android:)(\w+)/([\w.]+)', txt):
                    if m.group(0).startswith('@+'):
                        continue
                    line = txt.count('\n', 0, m.start()) + 1
                    add(m.group(1), m.group(2), '%s:%d' % (os.path.relpath(path, ROOT), line))
                for m in re.finditer(r'\?(?!android:)attr/([\w.]+)', txt):
                    line = txt.count('\n', 0, m.start()) + 1
                    add('attr', m.group(1), '%s:%d' % (os.path.relpath(path, ROOT), line))


collect_definitions()
scan_sources()
scan_xml()

keys = sorted(set('%s/%s' % (k, n) for k, n, _ in problems))
if WRITE_BASELINE:
    open(WRITE_BASELINE, 'w').write('\n'.join(keys) + '\n')
    print('baseline written: %d entries' % len(keys))
    sys.exit(0)

known = set()
if BASELINE and os.path.exists(BASELINE):
    known = set(l.strip() for l in open(BASELINE) if l.strip())
seen = set()
bad = []
for k, n, w in problems:
    if '%s/%s' % (k, n) in known or (k, n, w) in seen:
        continue
    seen.add((k, n, w))
    bad.append('MISSING %s/%s  ->  %s' % (k, n, w))
print('\n'.join(sorted(bad)))
print('\n%d missing reference(s) (%d known library entries ignored)' % (len(bad), len(problems) - len(bad)))
sys.exit(1 if bad else 0)
