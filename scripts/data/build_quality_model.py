#!/usr/bin/env python3
"""Build the two separately licensed inputs for optional Advanced fill scoring.

Neither output reads the crossword dictionary. The engine combines them with the
dictionary in memory at runtime, as it already does for the Familiar gate.

  data/quality-tokens.txt   Zipf frequency estimates from wordfreq 3.1.1 (CC BY-SA 4.0).
  data/phrase-lemmas.txt    Multiword lemmas from Princeton WordNet 3.0 (WordNet 3.0 license).

Usage, in a build environment with wordfreq==3.1.1 installed:
  python3 scripts/data/build_quality_model.py /path/to/nltk_data/wordnet.zip
"""
import hashlib
import importlib.metadata
import io
import json
import re
import sys
import unicodedata
import zipfile
from pathlib import Path

import wordfreq
from wordfreq import iter_wordlist, zipf_frequency

ROOT = Path(__file__).resolve().parents[2]
EXPECTED_WORDFREQ_DATA = 'dffae8066b78dce0a6667cf5f58e567054f902674667090a7ac8a8a44628b05c'
EXPECTED_WORDNET_ZIP = 'cbda5ea6eef7f36a97a43d4a75f85e07fccbb4f23657d27b4ccbc93e2646ab59'
WORDNET_URL = 'https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/wordnet.zip'
MIN_ZIPF = 2.0

assert importlib.metadata.version('wordfreq') == '3.1.1', 'Use the pinned wordfreq release.'
data_file = Path(wordfreq.__file__).parent / 'data/large_en.msgpack.gz'
assert hashlib.sha256(data_file.read_bytes()).hexdigest() == EXPECTED_WORDFREQ_DATA, 'Pinned English data changed.'
wordnet_zip = Path(sys.argv[1])
wordnet_bytes = wordnet_zip.read_bytes()
assert hashlib.sha256(wordnet_bytes).hexdigest() == EXPECTED_WORDNET_ZIP, 'Pinned WordNet archive changed.'


def normalize(surface):
    # Same normalization as the Familiar token model: letters and apostrophes only.
    if not all(c.isalpha() or c in "'’" for c in surface):
        return None
    value = ''.join(c for c in unicodedata.normalize('NFKD', surface.upper())
                    if not unicodedata.combining(c) and c not in "'’")
    return value if re.fullmatch(r'[A-Z]{1,21}', value) else None


tokens = {}
for surface in iter_wordlist('en', wordlist='large'):
    score = zipf_frequency(surface, 'en', wordlist='large')
    if score < MIN_ZIPF:
        break  # iter_wordlist yields in descending frequency order.
    word = normalize(surface)
    if word and score > tokens.get(word, 0):
        tokens[word] = score
token_path = ROOT / 'data/quality-tokens.txt'
token_path.write_text(
    '# Crossword Studio quality frequency model 1, derived from wordfreq 3.1.1.\n'
    '# Data: CC BY-SA 4.0, https://creativecommons.org/licenses/by-sa/4.0/\n'
    '# wordfreq by Robyn Speer, https://github.com/rspeer/wordfreq\n'
    '# Includes freely available SUBTLEX data by Marc Brysbaert and colleagues;\n'
    '# see QUALITY_NOTICE.md and FAMILIARITY_NOTICE.md for full credits.\n'
    '# Changed: English ASCII-normalized tokens of 1-21 letters with Zipf frequency >= 2.0.\n'
    '# Format TOKEN;Z where Z is ten times the Zipf frequency, rounded. Not a crossword rating.\n'
    + ''.join(f'{w};{round(tokens[w] * 10)}\n' for w in sorted(tokens)))

lemmas = {}
license_text = None
with zipfile.ZipFile(io.BytesIO(wordnet_bytes)) as archive:
    license_text = archive.read('wordnet/LICENSE').decode('latin-1')
    for pos in ('noun', 'verb', 'adj', 'adv'):
        for line in archive.read(f'wordnet/index.{pos}').decode('latin-1').splitlines():
            if line.startswith(' '):
                continue
            lemma = line.split(' ', 1)[0]
            if '_' not in lemma and '-' not in lemma:
                continue  # Only multiword expressions are evidence of a natural phrase.
            parts = [re.sub('[^A-Za-z]', '', p).upper() for p in re.split('[_-]', lemma)]
            joined = ''.join(parts)
            if all(parts) and len(parts) >= 2 and 4 <= len(joined) <= 21:
                lemmas.setdefault(joined, ' '.join(parts))
lemma_path = ROOT / 'data/phrase-lemmas.txt'
lemma_path.write_text(
    '# Multiword lemmas from Princeton WordNet 3.0: words in WordNet order, letters only, 4-21 letters joined.\n'
    '# WordNet 3.0 Copyright 2006 by Princeton University. All rights reserved.\n'
    '# Distributed under the WordNet 3.0 license; see WORDNET-LICENSE.txt and QUALITY_NOTICE.md.\n'
    '# Used only as evidence that a run-together answer is an established phrase.\n'
    + ''.join(f'{lemmas[w]}\n' for w in sorted(lemmas)))
(ROOT / 'data/WORDNET-LICENSE.txt').write_text(license_text)

metadata = {
    'version': 1,
    'tokens': {'file': 'data/quality-tokens.txt', 'source': 'wordfreq', 'sourceVersion': '3.1.1', 'author': 'Robyn Speer',
               'sourceUrl': 'https://github.com/rspeer/wordfreq', 'dataLicense': 'CC-BY-SA-4.0', 'codeLicense': 'Apache-2.0',
               'englishDataSha256': EXPECTED_WORDFREQ_DATA, 'minimumZipf': MIN_ZIPF, 'count': len(tokens),
               'sha256': hashlib.sha256(token_path.read_bytes()).hexdigest()},
    'lemmas': {'file': 'data/phrase-lemmas.txt', 'source': 'Princeton WordNet 3.0', 'sourceUrl': 'https://wordnet.princeton.edu/',
               'archiveUrl': WORDNET_URL, 'archiveSha256': EXPECTED_WORDNET_ZIP, 'license': 'WordNet-3.0',
               'licenseFile': 'data/WORDNET-LICENSE.txt', 'count': len(lemmas),
               'sha256': hashlib.sha256(lemma_path.read_bytes()).hexdigest()},
    'crosswordDictionaryReadByBuilder': False,
    'runtimeRule': 'scripts/data/quality.js',
    'limitations': [
        'Frequency estimates exposure in text through about 2021, not editorial quality.',
        'WordNet 3.0 dates from 2006. A missing lemma does not mean a phrase is unnatural.',
        'Scores only reorder eligible candidates; they never decide whether a fill is valid.',
    ],
}
(ROOT / 'data/quality-metadata.json').write_text(json.dumps(metadata, indent=2) + '\n')
print(json.dumps({'tokens': len(tokens), 'lemmas': len(lemmas)}))
