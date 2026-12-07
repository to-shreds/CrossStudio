#!/usr/bin/env python3
"""Reproduce the original higher-word-count benchmark patterns."""
import json
import random
from pathlib import Path
from generate_templates import slots, connected, metrics

ROOT = Path(__file__).resolve().parents[2]


def generate(n, seed, target_blocks):
    rng = random.Random(seed)
    cells = [' '] * (n * n)
    for _ in range(target_blocks // 2):
        choices = []
        for i in range((n * n) // 2):
            j = n * n - 1 - i
            if cells[i] == '.':
                continue
            trial = cells.copy()
            trial[i] = trial[j] = '.'
            runs = slots(trial, n)
            if min(map(len, runs)) < 3 or not connected(trial, n):
                continue
            cost = sum(max(0, len(s) - 6) ** 2 for s in runs)
            cost += 0.25 * sum(len(s) == 3 for s in runs) - len(runs)
            cost += rng.random() * 8
            choices.append((cost, trial))
        if not choices:
            break
        cells = min(choices, key=lambda pair: pair[0])[1]
    return cells


def main():
    folder = ROOT / 'fixtures/patterns'
    for n, blocks in ((15, 40), (21, 76)):
        for attempt in range(6):
            seed = 515121 + n * 100 + attempt
            cells = generate(n, seed, blocks)
            ident = f'open-{n}-{attempt + 1}'
            item = {'id': ident, 'width': n, 'height': n, 'cells': cells,
                    'metrics': metrics(cells, n),
                    'provenance': {'kind': 'original-generated-pattern', 'seed': seed},
                    'fillability': 'established separately in benchmark witnesses'}
            (folder / (ident + '.json')).write_text(json.dumps(item, indent=2) + '\n')
            print(ident, item['metrics'])


if __name__ == '__main__':
    main()
