#!/usr/bin/env python3
"""Per-layout comparison of judged groups: which layouts each engine filled / met both requirements on.

Usage: python3 compare.py GROUP_A GROUP_B [GROUP_A2 GROUP_B2 ...]
Groups are names of eval/<group>.json written by tables.py --judge. Pairs of arguments are merged by
position (for example seed 1 and seed 2 of each side): a layout counts as filled for a side when any of
its runs filled it. Prints counts per size and the layout ids that differ.
"""
import json, sys
R = '/home/user/work/release'


def load(group):
    out = {}
    for s in json.load(open(f'{R}/eval/{group}.json'))['summaries']:
        size = s['size']
        unfilled = set(x.split('@')[0] for x in s['unfilled'])  # "<id>@<seed>" when the seed is not 1
        notq = set(x['id'] if isinstance(x, dict) else x for x in s['filledNotQualifying'])
        out[size] = (unfilled, notq, s['runs'])
    return out


def ids_of_set(size, setname='catalog'):
    cases = json.load(open(f'/home/user/CrossStudio/fixtures/bench-1.1/{setname}.json'))['cases']
    return [c['id'] for c in cases if (c.get('width') or c.get('size')) == size]


args = sys.argv[1:]
setname = 'heldout' if 'heldout' in args[0] else 'catalog'
half = len(args) // 2
left, right = args[:half], args[half:]
for size in (15, 21):
    ids = ids_of_set(size, setname)
    def status(groups):
        filled, both = set(), set()
        for g in groups:
            d = load(g)
            if size not in d: continue
            unfilled, notq, _ = d[size]
            for i in ids:
                if i not in unfilled: filled.add(i)
                if i not in unfilled and i not in notq: both.add(i)
        return filled, both
    lf, lb = status(left); rf, rb = status(right)
    print(f'{size} x {size}: {len(ids)} layouts')
    print(f'  filled by any run: left {len(lf)}, right {len(rf)}; both sides {len(lf & rf)}, only left {len(lf - rf)}, only right {len(rf - lf)}, neither {len(set(ids) - lf - rf)}')
    print(f'  met both requirements in any run: left {len(lb)}, right {len(rb)}; only left {len(lb - rb)}, only right {len(rb - lb)}')
    print('  only left filled:', sorted(lf - rf))
    print('  neither filled:', sorted(set(ids) - lf - rf))
