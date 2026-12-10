#!/usr/bin/env python3
"""Numbers for tests/evidence/1.1/release/RESULTS.md, from the judged groups (eval/<group>.json),
the raw result files (out/) and the gallery audit records.

Usage: python3 results.py > results-draft.md
Every number printed here comes from the evaluator's judgement of a run; an engine's own claim
is used only for the time at which it reported a qualifying fill, and only on runs the evaluator
judged qualifying.
"""
import glob, json, os, statistics, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from tables import groups, rows, fmt, HEAD, R, REPO

AUDIT = REPO + '/tests/evidence/1.1/gallery-audit'


def summaries(group):
    p = f'{R}/eval/{group}.json'
    if not os.path.exists(p): return None
    return {s['size']: s for s in json.load(open(p))['summaries']}


def ids(x): return {(e['id'] if isinstance(e, dict) else e) for e in x}


def raw(group):
    out = []
    for f in sorted(glob.glob(f'{R}/out/{group}-[0-9]*.json')):
        out += json.load(open(f))['results']
    return out


def case_ids(setname, size):
    cases = json.load(open(f'{REPO}/fixtures/bench-1.1/{setname}.json'))['cases']
    return {c['id'] for c in cases if (c.get('width') or c.get('size')) == size}


def proven_no_fill(profile, setname, size):
    """Layouts proven to have no complete fill in a profile: confirmed by the evaluator in any
    judged group of that profile on that set, or proven in the gallery audit."""
    out = set()
    for g in groups():
        s = summaries(g)
        if not s or size not in s: continue
        if s[size]['profile'] != profile or s[size]['set'] != setname or s[size]['kind'] != 'cold': continue
        out |= ids(s[size]['impossibleConfirmed'])
    wanted = case_ids(setname, size)
    for f in sorted(glob.glob(AUDIT + '/audit-*.json')):
        for L in json.load(open(f))['layouts']:
            st = L['profiles'].get(profile, {}).get('state')
            if st == 'impossible' and L['id'] in wanted: out.add(L['id'])
    return out


def per_run(group, size):
    """(run id, seed) -> 'joint' | 'filled' | 'unfilled' | 'invalid', from the evaluator's lists."""
    s = summaries(group)[size]
    # bench-evaluate.mjs lists an unfilled run as its id, with "@<seed>" added when the seed is not 1.
    unf = {(e.split('@')[0], int(e.split('@')[1]) if '@' in e else 1) for e in s['unfilled']}
    notq = {(e['id'], e.get('seed')) for e in s['filledNotQualifying']}
    inv = {(e['id'], e['seed']) for e in s['invalid']}
    out = {}
    for r in raw(group):
        if r['size'] != size: continue
        k = (r['id'], r['seed'])
        if k in inv: out[k] = 'invalid'
        elif k in unf: out[k] = 'unfilled'
        elif k in notq: out[k] = 'filled'
        else: out[k] = 'joint'
    n = lambda *v: sum(1 for x in out.values() if x in v)
    assert (len(out), n('filled', 'joint'), n('joint'), n('invalid')) == (s['runs'], s['filled'], s['joint'], s['invalidFills']), (group, size)
    return out


def combine(groupnames, size, exclude=()):
    runs = filled = joint = 0
    for g in groupnames:
        st = per_run(g, size)
        for (i, seed), v in st.items():
            if i in exclude: continue
            runs += 1
            filled += v in ('filled', 'joint')
            joint += v == 'joint'
    return runs, filled, joint


def qualified_ms(groupnames, size):
    t = []
    for g in groupnames:
        st = per_run(g, size)
        for r in raw(g):
            if r['size'] == size and st.get((r['id'], r['seed'])) == 'joint' and r.get('engineQualifiedMs') is not None:
                t.append(r['engineQualifiedMs'])
    if not t: return '-'
    t.sort()
    return f"{round(statistics.median(t))} / {t[min(len(t) - 1, int(0.95 * len(t)))]} ({len(t)} runs)"


def pct(a, b): return f'{a} of {b} ({100 * a / b:.1f}%)' if b else '-'


TARGETS = {15: (95, 85), 21: (90, 80)}


def target_table(label, profile, gs):
    print(f'\n**{label}** (catalog, seeds 1 and 2 together)\n')
    print('| Size | Complete fill | Target | Joint (all 26 letters, no strict repeat) | Target | Layouts proven to have no fill | Fill, those layouts left out | Joint, those layouts left out |')
    print('|---|---|---|---|---|---|---|---|')
    for size in (15, 21):
        if any(summaries(g) is None for g in gs): print(f'| {size} | not judged yet |'); continue
        runs, f, j = combine(gs, size)
        nf = proven_no_fill(profile, 'catalog', size)
        r2, f2, j2 = combine(gs, size, nf)
        tf, tj = TARGETS[size]
        print(f'| {size} x {size} | {pct(f, runs)} | {tf}%: {"met" if 100 * f >= tf * runs else "not met"} | {pct(j, runs)} | {tj}%: {"met" if 100 * j >= tj * runs else "not met"} | '
              f'{len(nf)} | {pct(f2, r2)} | {pct(j2, r2)} |')


def side(gs, size, setname):
    allids = case_ids(setname, size)
    filled, both = set(), set()
    for g in gs:
        for (i, seed), v in per_run(g, size).items():
            if v in ('filled', 'joint'): filled.add(i)
            if v == 'joint': both.add(i)
    return allids, filled, both


def compare(label, left, right, setname):
    if any(summaries(g) is None for g in left + right): print(f'\n{label}: not judged yet'); return
    print(f'\n**{label}**\n')
    for size in (15, 21):
        allids, lf, lb = side(left, size, setname)
        _, rf, rb = side(right, size, setname)
        if not allids: continue
        print(f'- {size} x {size} ({len(allids)} layouts): filled in some run by 1.0.0 {len(lf)}, by 1.1.0 {len(rf)}; by 1.1.0 only {len(rf - lf)}, by 1.0.0 only {len(lf - rf)}'
              f' ({", ".join(sorted(lf - rf)) or "none"}), by neither {len(allids - lf - rf)}. Met both requirements in some run: 1.0.0 {len(lb)}, 1.1.0 {len(rb)};'
              f' 1.0.0 only {len(lb - rb)} ({", ".join(sorted(lb - rb)) or "none"}).')


def constrained_table():
    print('\n## Constrained starts (run F)\n')
    print('| Engine and words | Size | Kind | Cases | Filled | Both | Said impossible (confirmed) | Unsupported |')
    print('|---|---|---|---|---|---|---|---|')
    for g, label in [('F-e0-constrained-familiar-s1', '1.0.0, Familiar'), ('F-e1-constrained-familiar-s1', '1.1.0, Familiar'), ('F-e1-constrained-curated-s1', '1.1.0, Curated')]:
        p = f'{R}/eval/{g}.json'
        if not os.path.exists(p): print(f'| {label} | not judged yet |'); continue
        for s in json.load(open(p))['summaries']:
            print(f"| {label} | {s['size']} | {s['kind']} | {s['runs']} | {s['filled']} | {s['joint']} | {s['engineSaidImpossible']} ({len(s['impossibleConfirmed'])}) | {s.get('unsupported', 0)} |")


if __name__ == '__main__':
    print('## Targets\n')
    target_table('Run B, Curated words (the 1.1.0 fresh-install vocabulary)', 'curated', ['B-e1-catalog-curated-s1', 'B-e1-catalog-curated-s2'])
    target_table('Run A, Familiar words (the 1.0.0 default), 1.1.0 engine', 'familiar', ['A-e1-catalog-s1', 'A-e1-catalog-s2'])
    target_table('Run A, Familiar words, 1.0.0 engine (for comparison)', 'familiar', ['A-e0-catalog-s1', 'A-e0-catalog-s2'])
    print('\n## Time to a fill meeting both requirements\n\nCPU ms, median / 95th percentile, over runs whose final fill the evaluator judged qualifying and for which the engine itself reported the moment it found a qualifying fill (1.0.0 judged some fills by its own, older rules, so it reports no moment for a few of them).\n')
    for g in [('A-e0-catalog-s1', 'A-e0-catalog-s2'), ('A-e1-catalog-s1', 'A-e1-catalog-s2'), ('B-e1-catalog-curated-s1', 'B-e1-catalog-curated-s2'),
              ('C-e0-catalog-clean-s1',), ('C-e1-catalog-clean-s1',), ('D-e1-catalog-balanced-curated-s1',)]:
        if any(summaries(x) is None for x in g): continue
        print(f'- {" + ".join(g)}: 15 x 15 {qualified_ms(g, 15)}; 21 x 21 {qualified_ms(g, 21)}')
    print('\n## Layout by layout\n')
    compare('Run A, catalog, Familiar (both seeds)', ['A-e0-catalog-s1', 'A-e0-catalog-s2'], ['A-e1-catalog-s1', 'A-e1-catalog-s2'], 'catalog')
    compare('Run A, held-out, Familiar (both seeds)', ['A-e0-heldout-s1', 'A-e0-heldout-s2'], ['A-e1-heldout-s1', 'A-e1-heldout-s2'], 'heldout')
    compare('Run C, catalog, Clean', ['C-e0-catalog-clean-s1'], ['C-e1-catalog-clean-s1'], 'catalog')
    constrained_table()
    print('\n## Every judged group\n')
    print(HEAD)
    for name, s in rows(): print(fmt(name, s))
