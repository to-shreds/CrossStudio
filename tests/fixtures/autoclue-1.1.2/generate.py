"""Create original test wording in the documented Ginsberg binary layout. No archive data."""
import io
import json
import os
import tempfile
from pathlib import Path
import re
import struct

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OUT = ROOT / 'build/autoclue-fixtures'
OUT.mkdir(parents=True, exist_ok=True)

def write(name, data):
    with tempfile.NamedTemporaryFile(dir=OUT, delete=False) as f:
        f.write(data)
    os.replace(f.name, OUT / name)

catalog = json.loads((ROOT / 'fixtures/layout-catalog.json').read_text())['templates']
words = set()
for layout_id in ('original-15-1', 'original-21-4'):
    rows = next(x['referenceSolutionRows'] for x in catalog if x['id'] == layout_id)
    for line in rows + [''.join(col) for col in zip(*rows)]:
        words.update(re.findall('[A-Z]{3,}', line))
    if layout_id == 'original-15-1':
        project = dict(format='crossword-studio', version=2, id='reference-test', title='AutoclueCheck',
                       size=15, cells=list(''.join(rows)), targetDay='Wednesday')
        write('AutoclueCheck.crossword.json', (json.dumps(project) + '\n').encode())

words = sorted(words)
def string(s):
    raw = s.encode('latin-1')
    return bytes([len(raw)]) + raw

with io.BytesIO() as out:
    out.write(struct.pack('<i', len(words)))
    for word in words:
        out.write(string(word))
    out.write(struct.pack('<i', 3 * len(words)))
    for i, word in enumerate(words):
        for clue in (f'Controlled reference {i}', f'Alternate reference {i}', f'Theme reference {i}'):
            out.write(string(clue) + struct.pack('<ii', 1, 0))
    for i, word in enumerate(words):
        # The first wording includes a separate non-NYT appearance. The second wording permits reroll.
        day = 2 if i % 2 == 0 else 3
        for uses, pub, year, clue, theme in [(2,8,2019,0,0),(1,4,2021,0,0),(2,8,2018,1,0),(90,8,2023,2,1)]:
            out.write(struct.pack('<iHHHBBi', i, uses, (day+1)*uses, year, theme, pub, 3*i+clue))
    write('AutoclueCheck.cluedata', out.getvalue())

with io.BytesIO() as out:
    out.write(struct.pack('<i', 1) + string('APPLE') + struct.pack('<i', 3))
    for clue in ('First wording', 'Second wording', 'Aggregate wording'):
        out.write(string(clue) + struct.pack('<i', 0))
    for uses, difficulty, clue in [(65535, 65535, 0), (10000, 60000, 1)]:
        out.write(struct.pack('<iHHHBBi', 0, uses, difficulty, 2021, 0, 8, clue))
    out.write(struct.pack('<iHHHBBi', 0, 10000, 60000, 2021, 0, 8, 2) * 36000)
    write('UnsignedFields.cluedata', out.getvalue())
