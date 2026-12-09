#!/usr/bin/env python3
"""Generate the 1.1 held-out benchmark layouts: grids that are in no gallery and were never
used to tune the 1.1 solver or the Curated vocabulary.

Structure only, like scripts/data/build_catalog_1_0.py: every layout is symmetric, connected and
has no answer shorter than three squares, and none equals a gallery layout under rotation or
reflection. Whether a layout can be filled is exactly what the benchmark then measures; this
script never claims it.

Held-out means three things here, all fixed before any engine ran on these layouts:
  - a seed range no other script uses (2027 prefix),
  - theme-rail arrangements that appear in no gallery family, and
  - a second symmetry (left-right mirror) that the gallery does not contain at all.
The inputs are stored with every layout, so `python3 scripts/data/build_heldout_1_1.py`
reproduces fixtures/bench-1.1/heldout.json exactly.
"""
import json
import random
from pathlib import Path

from generate_templates import slots, connected
from build_catalog_1_0 import place, runs_ok, block_runs, cost, canonical

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'fixtures' / 'bench-1.1' / 'heldout.json'

# (family, size, symmetry, count, word range, length cap, rail choices). A rail is (row, length,
# offset) as in the gallery generator; its symmetric partner is added automatically. None of these
# rail arrangements is used by a gallery family.
FAMILIES = [
    ('heldout-themed', 15, 'rotate', 16, (72, 78), 10, [
        [(3, 12, 3), (7, 13, 1)], [(2, 10, 0), (5, 10, 5), (7, 15, 0)], [(4, 13, 2)], [(3, 9, 0), (7, 11, 2)],
        [(2, 15, 0), (5, 11, 4)], [(3, 10, 0), (7, 9, 3)], [(4, 14, 0), (7, 7, 4)], [(2, 11, 0), (4, 11, 4), (7, 15, 0)]]),
    ('heldout-open', 15, 'rotate', 8, (72, 78), 9, [[]]),
    ('heldout-themeless', 15, 'rotate', 6, (66, 72), 15, [[], [(5, 15, 0)], [(4, 15, 0)]]),
    ('heldout-mirror', 15, 'mirror', 6, (72, 78), 11, [[]]),
    ('heldout-sunday', 21, 'rotate', 12, (132, 144), 15, [
        [(3, 16, 5), (7, 21, 0)], [(2, 14, 0), (6, 16, 5), (10, 15, 3)], [(4, 19, 0), (8, 11, 5)],
        [(3, 12, 0), (5, 12, 9), (10, 21, 0)], [(3, 18, 3), (8, 14, 0)], [(2, 15, 3), (7, 13, 0), (10, 19, 1)]]),
    ('heldout-sunday-mirror', 21, 'mirror', 4, (134, 144), 13, [[]]),
]


def partner(i, n, symmetry):
    row, col = divmod(i, n)
    if symmetry == 'mirror':
        return row * n + (n - 1 - col)
    return n * n - 1 - i


def generate(n, seed, symmetry, rails, words, cap):
    rng = random.Random(seed)
    if rails:
        cells, protected = place(n, rails)
    else:
        cells, protected = [' '] * (n * n), set()
    if not runs_ok(slots(cells, n)) or not connected(cells, n):
        return None
    target = rng.randint(*words)
    for _ in range(n * n):
        runs = slots(cells, n)
        long_left = any(len(s) > cap and not set(s) <= protected for s in runs)
        if len(runs) >= target and not long_left:
            break
        free = [i for i in range(n * n) if cells[i] != '.' and i not in protected and partner(i, n, symmetry) not in protected]
        rng.shuffle(free)
        best = None
        for i in free[:60]:
            trial = cells.copy()
            trial[i] = trial[partner(i, n, symmetry)] = '.'
            r = slots(trial, n)
            if not runs_ok(r) or len(r) > words[1] or not connected(trial, n):
                continue
            c = cost(r, protected, cap, trial, n, rng) - 1.5 * (len(r) - len(runs))
            if best is None or c < best[0]:
                best = (c, trial)
        if best is None:
            return None
        cells = best[1]
    runs = slots(cells, n)
    if not (words[0] <= len(runs) <= words[1]) or any(len(s) > cap and not set(s) <= protected for s in runs):
        return None
    if sum(len(s) == 3 for s in runs) > (24 if n == 15 else 50) or max(block_runs(cells, n)) > 3:
        return None
    if cells.count('.') > (42 if n == 15 else 84):
        return None
    return cells


def main():
    catalog = json.loads((ROOT / 'fixtures' / 'layout-catalog.json').read_text())['templates']
    seen = set()
    for t in catalog:
        cells = ['.' if c == '#' else ' ' for row in t['rows'] for c in row]
        seen.add((t['size'], canonical(cells, t['size'])))
    cases = []
    for family, n, symmetry, count, words, cap, rail_sets in FAMILIES:
        made, attempt = 0, 0
        while made < count and attempt < count * 400:
            attempt += 1
            rails = rail_sets[attempt % len(rail_sets)]
            seed = 2027010000 + n * 100000 + len(cases) * 1000 + attempt
            cells = generate(n, seed, symmetry, rails, words, cap)
            if cells is None:
                continue
            key = (n, canonical(cells, n))
            if key in seen:
                continue
            seen.add(key)
            made += 1
            cases.append({'id': f'{family}-{n}-{made:02d}', 'size': n, 'width': n, 'height': n,
                          'rows': [''.join('#' if c == '.' else '.' for c in cells[y * n:(y + 1) * n]) for y in range(n)],
                          'kind': 'cold', 'family': family, 'symmetry': symmetry, 'seed': seed, 'rails': rails,
                          'wordRange': list(words), 'lengthCap': cap, 'words': len(slots(cells, n))})
        print(family, n, made, 'layouts from', attempt, 'attempts', flush=True)
        if made < count:
            raise SystemExit('Could not make %d %s layouts' % (count, family))
    OUT.write_text(json.dumps({
        'name': 'heldout',
        'description': 'Held-out cold empty grids for the 1.1 benchmark: generated by scripts/data/build_heldout_1_1.py '
                       'from seeds, rail arrangements and a mirror symmetry that no gallery layout uses. Structure only; '
                       'never used to tune the solver or the vocabulary.',
        'cases': cases}, indent=1) + '\n')
    print(len(cases), 'cases written to', OUT.relative_to(ROOT))


if __name__ == '__main__':
    main()
