#!/usr/bin/env python3
"""Check all saved manual positions independently of the search implementation."""
import json
from pathlib import Path
from generate_templates import slots, metrics
from verify_witness import verify, dictionary, banned, familiar_words

ROOT = Path(__file__).resolve().parents[2]
report = []
for path in sorted((ROOT / 'fixtures/scenarios').glob('*.json')):
    item = json.loads(path.read_text())
    if item['id'].endswith('rapid-edit'):
        for step in item['steps']:
            verify({**item, 'cells': step['cells'], 'solution': step['knownCompletion']}, True)
        report.append({'id': item['id'], 'valid': True, 'verifiedRevisions': len(item['steps'])})
        continue
    if 'knownCompletion' in item:
        result = verify({**item, 'solution': item['knownCompletion']}, True)
        report.append({'id': item['id'], 'valid': True, 'fixedLetters': result['fixedLetters'],
                       'entryCount': result['entryCount']})
    else:
        contradiction = item['contradiction']
        slot = contradiction['slotCells']
        pattern = ''.join(item['cells'][i] for i in slot)
        assert ' ' in pattern, 'A fully manual custom answer is not a vocabulary contradiction.'
        assert not any(len(w) == len(pattern) and all(c == ' ' or c == w[i] for i, c in enumerate(pattern))
                       for w in familiar_words())
        shape = metrics(item['cells'], item['width'])
        assert shape['connected'] and shape['symmetric'] and shape['minLength'] >= 3
        report.append({'id': item['id'], 'valid': True, 'directContradictionPattern': pattern})
(ROOT / 'fixtures/benchmarks/scenario-validation.json').write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps(report, indent=2))
