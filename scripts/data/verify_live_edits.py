#!/usr/bin/env python3
"""Independently audit every recorded production full-fill edit result."""
import hashlib
import json
from pathlib import Path
from verify_witness import verify

ROOT = Path(__file__).resolve().parents[2]
records = []
for n, reference in ((15, 'daily15-reviewed'), (21, 'sunday21-reviewed')):
    evidence = json.loads((ROOT / f'engine/benchmarks/live-edits-familiar-{n}.json').read_text())
    base = json.loads((ROOT / f'fixtures/benchmarks/{reference}.json').read_text())
    for file, sha in evidence['hashes'].items():
        assert hashlib.sha256((ROOT / file).read_bytes()).hexdigest() == sha, file
    cells = base['cells'].copy()
    for revision, edit in enumerate(evidence['edits'], 1):
        assert len(edit['word']) == len(edit['cells'])
        for index, letter in zip(edit['cells'], edit['word']):
            assert cells[index] != '.'
            cells[index] = letter
        audit = verify({'id': f'{n}-edit-{revision}', 'width': n, 'height': n,
                        'cells': cells, 'solution': edit['solution'], 'familiarOnly': True}, True)
        records.append({k: v for k, v in audit.items() if k != 'words'} | {
            'enteredWord': edit['word'], 'elapsedMs': edit['totalMs'],
            'sourceEvidence': f'engine/benchmarks/live-edits-familiar-{n}.json'})
(ROOT / 'fixtures/benchmarks/live-edit-independent-validation.json').write_text(json.dumps(records, indent=2) + '\n')
print(json.dumps({'verifiedEdits': len(records), 'allValid': all(r['valid'] for r in records),
                  'cases': [{'id': r['id'], 'word': r['enteredWord'], 'elapsedMs': r['elapsedMs'],
                             'preservedFixedLetters': r['fixedLetters']} for r in records]}, indent=2))
