#!/usr/bin/env python3
"""Build a separately licensed frequency token model, never a merged word list.

Install wordfreq==3.1.1 in a build environment. This script reads no STW data.
The JS policy in familiarity.js performs runtime dictionary intersection.
"""
import hashlib
import importlib.metadata
import json
import re
import unicodedata
from pathlib import Path
import wordfreq
from wordfreq import iter_wordlist, zipf_frequency

ROOT = Path(__file__).resolve().parents[2]
EXPECTED_DATA_SHA = 'dffae8066b78dce0a6667cf5f58e567054f902674667090a7ac8a8a44628b05c'
version = importlib.metadata.version('wordfreq')
assert version == '3.1.1', 'Use the pinned wordfreq release.'
source = Path(wordfreq.__file__).parent / 'data/large_en.msgpack.gz'
source_sha = hashlib.sha256(source.read_bytes()).hexdigest()
assert source_sha == EXPECTED_DATA_SHA, 'The pinned English frequency data changed.'


def normalize(surface):
    # Only letter tokens and their apostrophes are joined. Punctuation and
    # whitespace cannot silently turn unrelated token sequences into a word.
    if not all(c.isalpha() or c in "'’" for c in surface):
        return None
    value = ''.join(c for c in unicodedata.normalize('NFKD', surface.upper())
                    if not unicodedata.combining(c) and c not in "'’")
    return value if re.fullmatch(r'[A-Z]{3,21}', value) else None


tokens = {}
for surface in iter_wordlist('en', wordlist='large'):
    score = zipf_frequency(surface, 'en', wordlist='large')
    if score < 3.0:
        continue
    word = normalize(surface)
    if word:
        kind = 'C' if score >= 3.8 else 'W'
        if kind == 'C' or word not in tokens:
            tokens[word] = kind
header = '''# Crossword Studio frequency token model1, derived from wordfreq3.1.1.
# Data: CC BY-SA4.0, https://creativecommons.org/licenses/by-sa/4.0/
# wordfreq by Robyn Speer, https://github.com/rspeer/wordfreq
# Includes freely available SUBTLEX data by Marc Brysbaert and colleagues;
# see FAMILIARITY_NOTICE.md for full source credits and transformation details.
# Changed: English ASCII-normalized tokens, length3-21, Zipf frequency>=3.0.
# W=whole-token admission; C=whole-token plus phrase component (Zipf>=3.8).
# These flags are frequency classifications, not crossword source ratings.
'''
target = ROOT / 'data/familiar-tokens.txt'
target.write_text(header + '\n'.join(w + ';' + tokens[w] for w in sorted(tokens)) + '\n')

exceptions = set()
for raw in (ROOT / 'data/familiar-exception-surfaces.txt').read_text().splitlines():
    if not raw or raw.startswith('#'):
        continue
    word = re.sub('[^A-Z]', '', unicodedata.normalize('NFKD', raw.upper()))
    assert 3 <= len(word) <= 21, raw
    exceptions.add(word)
# The separately authored long phrases have already received direct review.
for line in (ROOT / 'data/long-phrases.txt').read_text().splitlines():
    if not line or line.startswith('#'):
        continue
    exceptions.add(line.split(';')[0])
exception_path = ROOT / 'data/familiar-exceptions.txt'
exception_path.write_text(
    '# Crossword Studio original editorial exceptions, CC0-1.0.\n'
    '# https://creativecommons.org/publicdomain/zero/1.0/\n'
    '# These do not change source scores and cannot override personal bans.\n'
    + '\n'.join(sorted(exceptions)) + '\n')
metadata = {
    'version': 1, 'source': 'wordfreq', 'sourceVersion': version,
    'author': 'Robyn Speer', 'sourceUrl': 'https://github.com/rspeer/wordfreq',
    'dataLicense': 'CC-BY-SA-4.0', 'sourceCodeLicense': 'Apache-2.0',
    'language': 'en', 'wordlist': 'large', 'englishDataSha256': source_sha,
    'wheelSha256': '4b1c6ecffc6198be3396d5cf871c4423ca71c907c231348d352dd54d62b97473',
    'wholeMinimumZipf': 3.0, 'componentMinimumZipf': 3.8,
    'tokens': len(tokens), 'components': sum(v == 'C' for v in tokens.values()),
    'editorialExceptions': len(exceptions), 'exceptionsLicense': 'CC0-1.0',
    'tokensSha256': hashlib.sha256(target.read_bytes()).hexdigest(),
    'exceptionsSha256': hashlib.sha256(exception_path.read_bytes()).hexdigest(),
    'crosswordDictionaryReadByBuilder': False,
    'runtimeRule': 'scripts/data/familiarity.js',
    'limitations': [
        'Frequency is an estimate of exposure, not a guarantee of familiarity.',
        'Token segmentation does not prove that a proposed phrase is idiomatic.',
        'The original crossword dictionary and user bans still control eligibility.',
        'The source frequency data largely reflects language through 2021; reviewed exceptions help only a small part of the recency gap.',
        'A conservative gate can reject good names and specialist terms. Wider source-list profiles remain explicit choices.'
    ]
}
(ROOT / 'data/familiarity-metadata.json').write_text(json.dumps(metadata, indent=2) + '\n')
print(json.dumps(metadata, indent=2))
