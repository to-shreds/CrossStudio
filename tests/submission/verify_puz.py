#!/usr/bin/env python3
"""Independently parse production PUZ files using puzpy; emit reference-written files."""
import json
from pathlib import Path
import sys
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / '.build-tools/puz-validation'))
import puz
assert puz.__version__ == json.loads((ROOT / 'tests/submission/dependencies.json').read_text())['puzpy']['version']
OUT = ROOT / 'build/submission-exports'
count = 0
for expected_path in sorted(OUT.glob('test-*-plain.json')) + sorted(OUT.glob('test-*-rebus.json')):
    expected = json.loads(expected_path.read_text())
    puzzle = puz.read(str(expected_path.with_suffix('.puz')))
    assert puzzle.version_tuple() == (2, 0)
    assert puzzle.width == puzzle.height == expected['size']
    for field in ('title', 'author', 'copyright', 'notes'):
        assert getattr(puzzle, field) == expected[field], (expected_path.name, field)
    assert puzzle.clues == [item['clue'] for item in expected['clues']]
    numbered = puzzle.clue_numbering()
    for across, entries in ((True, numbered.across), (False, numbered.down)):
        required = [item for item in expected['clues'] if item['across'] == across]
        assert len(entries) == len(required)
        for actual, wanted in zip(entries, required):
            assert actual['num'] == wanted['number'] and actual['cell'] == wanted['cell']
            assert actual['clue'] == wanted['clue']
    rebus = puzzle.rebus()
    circles = puzzle.markup()
    for cell, wanted in enumerate(expected['cells']):
        if wanted in ('#', '.'):
            assert puzzle.solution[cell] == '.'
        elif len(wanted) > 1:
            assert rebus.get_rebus_solution(cell) == wanted
            assert puzzle.solution[cell] == wanted[0]
        else:
            assert puzzle.solution[cell] == wanted
        assert bool((circles.markup[cell] if cell < len(circles.markup) else 0) & 0x80) == (cell in expected['circles'])
    if '-rebus.' in expected_path.name:
        puzzle.save(str(OUT / ('puzpy-' + str(expected['size']) + '-roundtrip.puz')))
    count += 1
legacy = puz.Puzzle()
legacy.set_version('1.3')
legacy.width = legacy.height = 3
legacy.title = 'Legacy café'
legacy.author = 'Example'
legacy.solution = 'SIRorenap'.upper()
legacy.fill = '-' * 9
legacy.clues = ['First across', 'First down', 'Second down', 'Third down', 'Second across', 'Third across']
legacy.save(str(OUT / 'puzpy-legacy.puz'))
for size in (15, 21):
    old = puz.read(str(OUT / f'test-{size}-legacy.puz'))
    assert old.version_tuple() == (1, 3) and old.title == f'''Constructor's "café" {size}'''

print(f'PASS: puzpy {puz.__version__} independently validates {count} 15/21 PUZ exports, checksums, Unicode, clue order, rebuses, and circles; wrote 3 reference files')
