#!/usr/bin/env python3
"""Judge every finished release-benchmark group with engine/tools/bench-evaluate.mjs and print tables.

Usage: python3 tables.py [--judge] [--only PREFIX]
A group is complete when every shard of it has a .done marker. --judge runs the evaluator for complete
groups that have no judged summary yet (eval/<group>.json); without it, only existing summaries are read.
"""
import glob, json, os, subprocess, sys
R = '/home/user/work/release'
REPO = '/home/user/CrossStudio'
REF = R + '/engines/e1-4bd22d72a17a.js'
NODE = '/home/user/tools/node-v24.22.3-linux-x64/bin/node'

# group name -> (set, shard count)
def groups():
    g = {}
    for seed in (1, 2):
        for e in ('e0', 'e1'):
            g[f'A-{e}-catalog-s{seed}'] = ('catalog', 8)
            g[f'A-{e}-heldout-s{seed}'] = ('heldout', 2)
        g[f'B-e1-catalog-curated-s{seed}'] = ('catalog', 8)
        g[f'B-e1-heldout-curated-s{seed}'] = ('heldout', 2)
    for e in ('e0', 'e1'):
        g[f'C-{e}-catalog-clean-s1'] = ('catalog', 8)
        g[f'E-{e}-daily-advanced-nopolicy-s1'] = ('catalog', 2)
        g[f'F-{e}-constrained-familiar-s1'] = ('constrained', 2)
        g[f'G-{e}-heldout21-deep-familiar-s1'] = ('heldout', 4)
    g['D-e1-catalog-balanced-curated-s1'] = ('catalog', 8)
    g['E-e1-daily-standard-nopolicy-s1'] = ('catalog', 2)
    g['F-e1-constrained-curated-s1'] = ('constrained', 2)
    g['G-e1-heldout21-deep-curated-s1'] = ('heldout', 4)
    return g


def complete(name, n):
    return all(os.path.exists(f'{R}/out/{name}-{k}.done') for k in range(n))


def judge(name, setname, n):
    out = f'{R}/eval/{name}.json'
    if os.path.exists(out): return True
    files = [f'{R}/out/{name}-{k}.json' for k in range(n)]
    with open(f'{R}/eval/{name}.txt', 'w') as log:
        rc = subprocess.run([NODE, 'engine/tools/bench-evaluate.mjs', '--reference', REF, '--set', f'fixtures/bench-1.1/{setname}.json',
                             '--out', out + '.tmp', *files], cwd=REPO, stdout=log, stderr=subprocess.STDOUT).returncode
    if rc not in (0,):
        print('EVALUATOR exit', rc, name, file=sys.stderr)
    if os.path.exists(out + '.tmp'): os.replace(out + '.tmp', out)
    return rc == 0


def pct(a, b): return f'{a} ({100*a/b:.1f}%)' if b else '0'


def rows(only=None):
    out = []
    for name, (setname, n) in groups().items():
        if only and not name.startswith(only): continue
        path = f'{R}/eval/{name}.json'
        if not os.path.exists(path): continue
        for s in json.load(open(path))['summaries']:
            out.append((name, s))
    return out


def fmt(name, s):
    imp = s['engineSaidImpossible']
    impt = f"{imp} ({len(s['impossibleConfirmed'])} confirmed, {len(s['impossibleRefuted'])} refuted, {len(s['impossibleNotConfirmedHere'])} unconfirmed)" if imp else '0'
    ff = s.get('firstFillMs') or {}
    return (f"| {name} | {s['size']} | {s['runs']} | {pct(s['filled'], s['runs'])} | {pct(s['pangram'], s['runs'])} | {pct(s['noStrictRepeat'], s['runs'])} | "
            f"{pct(s['joint'], s['runs'])} | {s['invalidFills']} | {impt} | {ff.get('median','-')} / {ff.get('p95','-')} | "
            f"{s.get('averageQuality','-')} | {s.get('weakPerFill','-')} | {s.get('outsideCuratedPerFill','-')} | {s.get('peakRssMb','-')} | {s.get('maxStepMs','-')} |")


HEAD = ('| Group | Size | Runs | Filled | Pangram | No strict repeat | Both | Invalid fills | Said impossible | First fill median / p95 (CPU ms) | '
        'Mean quality | Weak per fill | Outside Curated per fill | Peak MB | Largest step (ms) |\n|' + '---|' * 15)

if __name__ == '__main__':
    os.makedirs(R + '/eval', exist_ok=True)
    only = sys.argv[sys.argv.index('--only') + 1] if '--only' in sys.argv else None
    if '--judge' in sys.argv:
        for name, (setname, n) in groups().items():
            if only and not name.startswith(only): continue
            if complete(name, n): judge(name, setname, n)
    print(HEAD)
    for name, s in rows(only): print(fmt(name, s))
