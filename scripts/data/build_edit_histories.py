#!/usr/bin/env python3
"""Create rapid-edit histories with independently verified real completions."""
import json
from pathlib import Path
from generate_templates import slots
from verify_witness import verify

ROOT = Path(__file__).resolve().parents[2]
cases = [
    (15, 'fixtures/benchmarks/daily15-reviewed.json', 'fixtures/benchmarks/familiar-open-15-2-seed3.json'),
    (21, 'fixtures/benchmarks/sunday21-reviewed.json', 'engine/benchmarks/familiar-3-original-21-4.json'),
]
index = []
for n, source, target in cases:
    base = json.loads((ROOT / source).read_text())
    alt = json.loads((ROOT / target).read_text())
    verify(base, True)
    verify(alt, True)
    assert base['cells'] == alt['cells']
    slot = next(s for s in slots(base['cells'], n)
                if [base['solution'][i] for i in s] != [alt['solution'][i] for i in s])
    cells = base['cells'].copy()
    steps = []
    for revision, cell in enumerate(slot, 1):
        cells[cell] = alt['solution'][cell]
        assert all(c == ' ' or c == alt['solution'][i] for i, c in enumerate(cells))
        steps.append({'revision': revision, 'operation': 'type-letter', 'cell': cell,
                      'letter': cells[cell], 'cells': cells.copy(),
                      'knownCompletion': alt['solution']})
    item = {
        'id': f'{n}-rapid-edit', 'width': n, 'height': n, 'familiarOnly': True,
        'initialCells': base['cells'], 'initialWarmWitness': base['solution'],
        'oldAnswer': ''.join(base['solution'][i] for i in slot),
        'targetAnswer': ''.join(alt['solution'][i] for i in slot),
        'entryCells': slot, 'steps': steps,
        'expectedBehavior': 'Every revision has a real allowed completion. Preserve only manual letters; old automatic fill is a hint. Reject responses from earlier revisions. A complete result must pass validation before display.',
        'scope': 'Deterministic functional positions, not a claim that every intermediate search finishes instantly.'
    }
    file = f'fixtures/scenarios/{n}-rapid-edit.json'
    (ROOT / file).write_text(json.dumps(item, indent=2) + '\n')
    index.append({'id': item['id'], 'file': file, 'steps': len(steps)})
(ROOT / 'fixtures/edit-histories.json').write_text(json.dumps(index, indent=2) + '\n')
print(json.dumps(index, indent=2))
