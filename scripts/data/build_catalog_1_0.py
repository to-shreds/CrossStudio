#!/usr/bin/env python3
"""Generate the CrossStudio 1.0 layout families: original, rotationally symmetric American grids.

Structure only. Every candidate is checked for 180 degree symmetry, connectivity and a
minimum of three squares per answer, then deduplicated against every earlier pattern under
rotation and reflection. Fill evidence is added separately by engine/tools/catalog-fill.mjs;
this script never claims a layout can be filled.

The inputs (family, seed, theme rails, word target and length cap) are stored with every
pattern, so `python3 scripts/data/build_catalog_1_0.py` reproduces the same file.
No publisher grid or published collection is copied.
"""
import json
import random
from pathlib import Path

from generate_templates import slots, connected

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'fixtures' / 'catalog-1.0' / 'generated.json'

# (family, size, count, word range, length cap, rail choices). A rail is (row, length, offset);
# its rotational partner is added automatically. Squares beside a rail too short for an answer are blocked.
FAMILIES = [
    ('themed-daily', 15, 70, (72, 78), 10, [
        [(3, 15, 0), (7, 15, 0)], [(3, 13, 0), (7, 15, 0)], [(2, 15, 0)], [(3, 11, 4), (7, 15, 0)],
        [(3, 12, 0), (7, 9, 3)], [(3, 10, 5), (7, 15, 0)], [(2, 14, 1)], [(3, 13, 2), (7, 11, 2)],
        [(4, 15, 0)], [(3, 9, 6), (7, 13, 1)], [(2, 12, 3), (7, 15, 0)], [(3, 11, 0), (6, 11, 4)],
        [(3, 15, 0), (5, 10, 0)], [(3, 8, 7), (7, 15, 0)], [(2, 13, 0), (5, 9, 6)]]),
    ('open-daily', 15, 40, (74, 78), 9, [[]]),
    ('themeless', 15, 30, (66, 72), 15, [[], [(7, 15, 0)], [(6, 15, 0)], [(3, 15, 0)]]),
    ('sunday', 21, 70, (132, 140), 15, [
        [(3, 17, 4), (8, 15, 0), (10, 21, 0)], [(3, 15, 0), (7, 17, 0), (10, 13, 4)],
        [(2, 21, 0), (7, 15, 6), (10, 9, 6)], [(3, 19, 2), (8, 13, 8)], [(3, 15, 6), (6, 18, 3), (10, 21, 0)],
        [(4, 16, 0), (8, 16, 5), (10, 13, 4)], [(3, 13, 0), (6, 13, 8), (10, 17, 2)],
        [(2, 18, 0), (6, 14, 7), (10, 11, 5)], [(3, 21, 0), (7, 19, 0)], [(4, 15, 3), (8, 17, 4)]]),
    ('sunday-144', 21, 30, (141, 144), 13, [
        [(3, 15, 0), (8, 13, 4), (10, 21, 0)], [(3, 13, 4), (7, 15, 6)], [(2, 17, 4), (6, 11, 0), (10, 15, 3)],
        [(4, 13, 8), (8, 19, 0)], []]),
]


def place(n, rails):
    cells, protected = [' '] * (n * n), set()
    for row, length, offset in rails:
        for r, o in ((row, offset), (n - 1 - row, n - offset - length)):
            for col in range(o, o + length):
                protected.add(r * n + col)
            for col in (o - 1, o + length):
                if 0 <= col < n:
                    cells[r * n + col] = '.'
    for i in protected:
        if cells[i] == '.':
            raise ValueError('Overlapping rails')
    # Squares left beside a rail that cannot form a 3-letter answer become blocks (and their partners).
    for row, _, _ in rails:
        for r in (row, n - 1 - row):
            run = []
            for col in range(n + 1):
                i = r * n + col
                if col < n and cells[i] != '.':
                    run.append(i)
                    continue
                if run and len(run) < 3 and not set(run) & protected:
                    for j in run:
                        cells[j] = cells[n * n - 1 - j] = '.'
                run = []
    return cells, protected


def runs_ok(runs):
    return all(len(s) >= 3 for s in runs)


def block_runs(cells, n):
    """Lengths of horizontal and vertical runs of black squares."""
    out = []
    for down in (False, True):
        for a in range(n):
            run = 0
            for b in range(n + 1):
                i = b * n + a if down else a * n + b
                if b < n and cells[i] == '.':
                    run += 1
                elif run:
                    out.append(run)
                    run = 0
    return out


def three_limit(n, words):
    return 24 if n == 15 and words[1] > 72 else 20 if n == 15 else 50


def cost(runs, protected, cap, cells, n, rng):
    total = 0.0
    for s in runs:
        if set(s) <= protected:
            continue
        total += max(0, len(s) - cap) ** 2 * 4 + (len(s) == 3) * 1.6
    total += sum(8 * (b - 3) for b in block_runs(cells, n) if b > 3)
    clumps = 0
    for y in range(n - 1):
        for x in range(n - 1):
            i = y * n + x
            if cells[i] == '.' and cells[i + 1] == '.' and cells[i + n] == '.' and cells[i + n + 1] == '.':
                clumps += 1
    return total + clumps * 3 + rng.random() * 10


def generate(n, seed, rails, words, cap):
    rng = random.Random(seed)
    cells, protected = place(n, rails)
    if not runs_ok(slots(cells, n)) or not connected(cells, n):
        return None
    target = rng.randint(*words)
    half = (n * n) // 2
    for _ in range(n * n):
        runs = slots(cells, n)
        long_left = any(len(s) > cap and not set(s) <= protected for s in runs)
        if len(runs) >= target and not long_left:
            break
        free = [i for i in range(half) if cells[i] != '.' and i not in protected and n * n - 1 - i not in protected]
        rng.shuffle(free)
        best = None
        for i in free[:60]:
            trial = cells.copy()
            trial[i] = trial[n * n - 1 - i] = '.'
            r = slots(trial, n)
            if not runs_ok(r) or len(r) > words[1] or not connected(trial, n):
                continue
            # Prefer blocks that split answers over blocks that only shorten them (fewer squares wasted).
            c = cost(r, protected, cap, trial, n, rng) - 1.5 * (len(r) - len(runs))
            if best is None or c < best[0]:
                best = (c, trial)
        if best is None:
            return None
        cells = best[1]
    runs = slots(cells, n)
    if not (words[0] <= len(runs) <= words[1]) or any(len(s) > cap and not set(s) <= protected for s in runs):
        return None
    if sum(len(s) == 3 for s in runs) > three_limit(n, words) or max(block_runs(cells, n)) > 3:
        return None
    if cells.count('.') > (42 if n == 15 else 84):
        return None
    return cells


def variants(cells, n):
    grid = [cells[y * n:(y + 1) * n] for y in range(n)]
    out = []
    for _ in range(4):
        grid = [list(row) for row in zip(*grid[::-1])]
        for g in (grid, [row[::-1] for row in grid]):
            out.append(''.join('#' if c == '.' else '.' for row in g for c in row))
    return out


def canonical(cells, n):
    return min(variants(cells, n))


def main():
    catalog = json.loads((ROOT / 'fixtures' / 'layout-catalog.json').read_text())['templates']
    seen = set()
    for t in catalog:
        if t.get('provenance', {}).get('generator') == 'scripts/data/build_catalog_1_0.py':
            continue
        cells = ['.' if c == '#' else ' ' for row in t['rows'] for c in row]
        seen.add((t['size'], canonical(cells, t['size'])))
    patterns = []
    for family, n, count, words, cap, rail_sets in FAMILIES:
        made, attempt = 0, 0
        while made < count and attempt < count * 120:
            attempt += 1
            rails = rail_sets[attempt % len(rail_sets)]
            seed = 2026121000 + n * 100000 + len(patterns) * 1000 + attempt
            cells = generate(n, seed, rails, words, cap)
            if cells is None:
                continue
            key = (n, canonical(cells, n))
            if key in seen:
                continue
            seen.add(key)
            made += 1
            theme = sorted([length for _, length, _ in rails] * 2, reverse=True)
            if any(row == n // 2 for row, _, _ in rails):
                theme.remove(next(length for row, length, _ in rails if row == n // 2))
            patterns.append({'id': f'{family}-{n}-{made:03d}', 'family': family, 'size': n, 'seed': seed,
                             'rails': rails, 'themeLengths': theme, 'wordRange': list(words), 'lengthCap': cap,
                             'rows': [''.join('#' if c == '.' else '.' for c in cells[y * n:(y + 1) * n]) for y in range(n)]})
        print(family, n, made, 'patterns from', attempt, 'attempts', flush=True)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps({'generator': 'scripts/data/build_catalog_1_0.py', 'format': {'block': '#', 'empty': '.'},
                               'note': 'Structure only. Fill evidence is recorded separately by engine/tools/catalog-fill.mjs.',
                               'patterns': patterns}, indent=1) + '\n')
    print(len(patterns), 'patterns written to', OUT.relative_to(ROOT))


if __name__ == '__main__':
    main()
