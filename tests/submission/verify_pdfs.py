#!/usr/bin/env python3
"""Check and render the PDFs emitted by Android’s production PdfDocument code."""
import os
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import unicodedata
import fitz
from PIL import Image, ImageDraw
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'build/submission-pdfs'
EVIDENCE = Path(os.environ.get('CROSSWORD_PDF_EVIDENCE', ROOT / 'build/pdf-verification'))
EVIDENCE.mkdir(parents=True, exist_ok=True)
sys.path.insert(0, str(ROOT / '.build-tools/puz-validation'))
import puz
manifest = json.loads((OUT / 'result.json').read_text())
assert manifest['status'] == 'PASS' and manifest['runtime'] == 'android.graphics.pdf.PdfDocument'
build = json.loads((ROOT / '.build-tools/pdf-smoke-build.json').read_text())
for name, digest in build['productionSources'].items():
    assert hashlib.sha256((ROOT / 'android/app/src/main/java/com/jon/crosswordstudio' / name).read_bytes()).hexdigest() == digest, ('PDF harness needs rebuild after source change', name)
records = []
covers = []
normalize = lambda text: re.sub(r'\s+', ' ', unicodedata.normalize('NFKC', text)).strip()
for item in manifest['files']:
    path = OUT / item['file']
    doc = fitz.open(path)
    assert len(doc) == item['pages'], path.name
    assert all(abs(page.rect.width - 612) < .1 and abs(page.rect.height - 792) < .1 for page in doc), path.name
    whole = '\n'.join(page.get_text() for page in doc)
    assert 'Printer’s proof:' in whole and 'Example Constructor' in whole, path.name
    if '-editor.' in path.name or '-rebus.' in path.name:
        assert 'constructor@example.invalid' in whole and '(000) 000-0000' in whole and '123 Example Street' in whole, path.name
        if '-nyt-' in path.name:
            assert 'NO TEXT MAY BE LOST' not in whole and 'Clue research notes' not in whole
            cover = doc[0].get_text()
            assert '123 Example Street' in cover and 'constructor@example.invalid' in cover and 'Example Constructor' in cover
            assert doc[0].get_drawings(), "Expected numbered solution grid on contact page"
            answer_spans = [span for page in list(doc)[1:] for block in page.get_text('dict')['blocks']
                            for line in block.get('lines',[]) for span in line.get('spans',[])
                            if span['bbox'][0] > 400 and span['text'].strip()]
            assert len(answer_spans) >= 70 and all(abs(span['bbox'][2]-558) <= 1.5 for span in answer_spans)
        else:
            assert 'NO TEXT MAY BE LOST' in whole, path.name
        size = 21 if '-21-' in path.name else 15
        reference = puz.read(str(OUT / f'test-{size}-rebus.puz'))
        clue_lines = []
        for page in doc:
            for block in page.get_text('dict')['blocks']:
                for line in block.get('lines', []):
                    for span in line.get('spans', []):
                        x0,y0,x1,y1 = span['bbox']
                        if 87.5 <= x0 < 392 and 45 < y0 < 738:
                            clue_lines.append(span['text'])
        actual = normalize(' '.join(clue_lines))
        for clue in reference.clues:
            assert normalize(clue) in actual, (path.name, 'missing or clipped clue', clue[:70])
        if size == 21:
            assert 'Pagination stress marker START.' in actual and 'Pagination stress marker END.' in actual
        if '-rebus.' in path.name or '-nyt-' in path.name:
            assert 'ABCDEFGHIJKL' in whole and 'HEART' in whole and 'STAR' in whole, path.name
            assert '[HEART]' in whole and '[ABCDEFGHIJKL]' in whole, path.name
    small = re.fullmatch(r'test-(5|9|11)-(solver|solution)\.pdf', path.name)
    if small:
        size, mode = int(small.group(1)), small.group(2)
        assert doc[0].get_drawings(), (path.name, 'missing printable grid')
        if mode == 'solver':
            text = normalize(whole)
            assert text.count('Small puzzle clue') == 2*size, (path.name, 'missing clues')
        else:
            assert 'Solution' in whole
    for page in doc:
        for block in page.get_text('dict')['blocks']:
            for line in block.get('lines', []):
                for span in line.get('spans', []):
                    x0,y0,x1,y1 = span['bbox']
                    assert 50 <= x0 <= x1 <= 561 and 15 <= y0 <= y1 <= 775, (path.name,page.number,span)
    png = EVIDENCE / (path.stem + '-cover.png')
    subprocess.run(['pdftoppm','-f','1','-l','1','-scale-to','1100','-png','-singlefile',str(path),str(png.with_suffix(''))],check=True,stdout=subprocess.DEVNULL)
    covers.append((path.name,png))
    records.append({'file':path.name,'pages':len(doc),'bytes':path.stat().st_size,'sha256':hashlib.sha256(path.read_bytes()).hexdigest(),'textWithinMargins':True})
    doc.close()
assert {r['file'] for r in records}.issuperset({f'test-{n}-{m}.pdf' for n in (5,9,11) for m in ('solver','solution')})
# Detailed inspection pages include both ordinary clue columns and a split long clue.
for filename,pages in [('test-15-editor.pdf',[2,4]),('test-21-rebus.pdf',[2,3,4,5])]:
    for number in pages:
        target=EVIDENCE/(Path(filename).stem+f'-page-{number}')
        subprocess.run(['pdftoppm','-f',str(number),'-l',str(number),'-r','120','-png','-singlefile',str(OUT/filename),str(target)],check=True,stdout=subprocess.DEVNULL)
thumbs=[]
for label,path in covers:
    image=Image.open(path).convert('RGB');image.thumbnail((306,396));tile=Image.new('RGB',(330,435),'#e8e8e8');tile.paste(image,((330-image.width)//2,30));ImageDraw.Draw(tile).text((9,9),label,fill='black');thumbs.append(tile)
sheet=Image.new('RGB',(330*4,435*((len(thumbs)+3)//4)),'white')
for i,tile in enumerate(thumbs):sheet.paste(tile,((i%4)*330,(i//4)*435))
sheet.save(EVIDENCE/'pdf-cover-contact-sheet.png')
result={'checked':datetime.now(timezone.utc).isoformat(),'runtime':manifest['runtime'],'androidSdk':manifest['sdk'],'smokeApkSha256':build['sha256'],'files':records,'checks':['US Letter page dimensions','reported page counts','contact information retained','every original editor clue retained across wrapping and page breaks','long clue continuation markers retained','rebus legends and bracketed full answers retained','all text spans within page margins'],'sources':{name:hashlib.sha256((ROOT/'android/app/src/main/java/com/jon/crosswordstudio'/name).read_bytes()).hexdigest() for name in ('SubmissionData.java','SubmissionPdf.java','SubmissionProfiles.java','NytSubmission.java')}}
(EVIDENCE/'native-pdf-validation.json').write_text(json.dumps(result,indent=2)+'\n')
print(f'PASS: {len(records)} native Android PDFs validated and rendered.')
print(json.dumps(records,indent=2))
