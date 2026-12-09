#!/usr/bin/env python3
"""Write the saved projects the harness scenarios open (tooling/ui_host/projects/*.json).

The grids and their complete fills are fills already in the repository: the two reviewed fills
(fixtures/benchmarks/daily15-reviewed.json and sunday21-reviewed.json, each validated by the
engine when it was recorded), a fill with repeated words (the reference fill of the catalog layout
themed-daily-15-053) and one that misses six letters (fixtures/benchmarks/open-15-2-seed7.json). The files are in the 1.0 project format with only the fields a 1.0
project always has, so opening them also exercises the reading of an old save. The clue texts are
test content written for this harness.

Run it again only to change the test content: python3 tooling/ui_host/make_projects.py
"""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent / 'projects'
MODIFIED = 1796774400000  # fixed, so the files do not change from run to run

# Clues by answer for the 15 x 15 fill: 46 of 78 written, with one long clue, one that contains
# its answer and two written for an answer that has since changed (shown as needing review).
ACROSS = {
    'SHAFTS': 'Mine passages', 'MODEM': "Router's partner", 'PAULIE': '"Rocky" brother-in-law',
    'EPALAB': 'Where emissions are tested, for short', 'ISSUED': 'Put out, as a statement', 'LETSPASS': 'Waves through',
    'LOS': '___ Angeles', 'SAT': 'Took a chair', 'HOC': 'Ad ___ committee', 'LUIS': 'San ___ Obispo',
    'NAMES': 'Items on a guest list', 'SAME': ('A few', 'SOME'), 'STEER': 'Take the wheel', 'PAD': 'Place for notes',
    'ROMAN': 'Like Roman numerals', 'PATEL': 'Actor Dev of "Slumdog Millionaire"', 'RESALE': 'Thrift shop transaction',
    'DRS': 'Hosp. staffers',
    'CARTOON': 'Saturday-morning staple that might star a wisecracking rabbit, a coyote with a mail-order habit or a family of four from Springfield',
    'SIS': "Bro's sibling", 'RELIED': 'Counted (on)', 'EATER': 'Picky ___', 'IPADS': 'Tablets since 2010', 'WORST': 'Least good',
    'LENA': 'Actress Headey of "Game of Thrones"', 'SAEED': 'Actor Jaffrey', 'YETI': 'Himalayan legend', 'MAT': 'Welcome ___',
    'STEPOVER': 'Soccer feint', 'BARING': 'Exposing', 'RAVENS': 'Baltimore team', 'TRANCE': 'Hypnotic state',
    'PESTS': 'Ants at a picnic, e.g.', 'STOKED': 'Really excited',
}
DOWN = {
    'SPILLS': 'Tips over a glass, say', 'HASOUT': 'Settles by arguing, with "it"', 'AUSSIE': 'Sydney native', 'FLU': 'Winter bug',
    'TIES': ('Little piggies', 'TOES'), 'SEDAN': 'Four-door car', 'MEL': 'Brooks of comedy', 'OPENED': 'Unwrapped',
    'DATES': 'Calendar squares', 'ELSE': 'Otherwise', 'MAP': 'Atlas page', 'BAHAMAS': 'Nassau\'s country, with "the"',
}


def entries(size, solution):
    """(across, cells, answer) for every entry, numbered as Puzzle.entries() numbers them."""
    blocks = [token == '.' for token in solution]
    found = []
    for i in range(size * size):
        if blocks[i]:
            continue
        x, y = i % size, i // size
        if x == 0 or blocks[i - 1]:
            cells, j = [], i
            while j < size * size and not blocks[j] and j // size == y:
                cells.append(j)
                j += 1
            found.append((True, cells, ''.join(solution[c] for c in cells)))
        if y == 0 or blocks[i - size]:
            cells, j = [], i
            while j < size * size and not blocks[j]:
                cells.append(j)
                j += size
            found.append((False, cells, ''.join(solution[c] for c in cells)))
    return found


def catalog_fill(template):
    """The reference fill of a layout of the catalog, in the shape of a benchmark fixture."""
    for entry in json.loads((ROOT / 'fixtures/layout-catalog.json').read_text())['templates']:
        if entry['id'] == template:
            return {'width': entry['width'], 'height': entry['height'],
                    'solution': ['.' if token == '#' else token for row in entry['referenceSolutionRows'] for token in row]}
    raise SystemExit('No catalog layout ' + template)


def project(identifier, title, fixture, clues):
    data = catalog_fill(fixture[len('catalog:'):]) if fixture.startswith('catalog:') else json.loads((ROOT / fixture).read_text())
    size, solution = data['width'], data['solution']
    if data['height'] != size or len(solution) != size * size or any(len(token) != 1 for token in solution):
        raise SystemExit('Unexpected fixture shape: ' + fixture)
    written = {}
    for across, cells, answer in entries(size, solution):
        clue = (ACROSS if across else DOWN).get(answer) if clues else None
        if clue is None:
            continue
        text, written_for = clue if isinstance(clue, tuple) else (clue, answer)
        # The key is Puzzle.Entry.key(): direction, then every cell index followed by a comma.
        written[('A:' if across else 'D:') + ''.join('%d,' % c for c in cells)] = {'text': text, 'answer': written_for, 'source': ''}
    if clues and len(written) != len(ACROSS) + len(DOWN):
        raise SystemExit('A clue names an answer that is not in the fill.')
    return {'format': 'crossword-studio', 'version': 2, 'id': identifier, 'title': title, 'size': size, 'cells': solution, 'selected': 0, 'across': True,
            'symmetry': True, 'minScore': 50, 'modified': MODIFIED, 'familiarOnly': True, 'clues': written}


def main():
    OUT.mkdir(exist_ok=True)
    for name, made in [
        ('daily-15', project('uihost-daily-15', 'Harness daily 15', 'fixtures/benchmarks/daily15-reviewed.json', True)),
        ('daily-15-noclues', project('uihost-daily-15-noclues', 'Harness daily 15, no clues', 'fixtures/benchmarks/daily15-reviewed.json', False)),
        ('sunday-21', project('uihost-sunday-21', 'Harness Sunday 21', 'fixtures/benchmarks/sunday21-reviewed.json', False)),
        # A fill with a clear repeat (AGE ONE and AGE) and two possible ones, one letter short of a pangram:
        # the fill of case "daily-advisory" in fixtures/quality-1.1/reviews.json.
        ('repeats-15', project('uihost-repeats-15', 'Harness repeats 15', 'catalog:themed-daily-15-053', False)),
        # A fill that misses six letters (F J Q V X Z): the longest list the Pangram indicator has to cope with here.
        ('missing-15', project('uihost-missing-15', 'Harness missing letters 15', 'fixtures/benchmarks/open-15-2-seed7.json', False)),
    ]:
        (OUT / (name + '.json')).write_text(json.dumps(made, indent=1, ensure_ascii=False) + '\n', encoding='utf-8')
        print('%s: %d x %d, %d clues' % (name, made['size'], made['size'], len(made['clues'])))


if __name__ == '__main__':
    main()
