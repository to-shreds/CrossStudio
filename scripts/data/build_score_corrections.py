#!/usr/bin/env python3
"""Check the reviewed score corrections against their stated evidence and write the shipped file.

Every reviewed entry must be a source-list entry scored under 40, a multiword lemma in the
separately built WordNet phrase list, and made only of words with wordfreq Zipf at least 4.0
(ignoring one- and two-letter function words, which must still reach 3.0). The output keeps
the source dictionary's terms because it restates source entries with a changed score.
"""
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SHORT = set('A I AN AS AT BY IN IS IT ME MY NO OF ON OR SO TO UP US WE'.split())


def lines(path):
    return [l.strip() for l in (ROOT / path).read_text().splitlines() if l.strip() and not l.startswith('#')]


zipf = {w: int(v) / 10 for w, v in (l.split(';') for l in lines('data/quality-tokens.txt'))}
lemmas = {''.join(l.split()): l.split() for l in lines('data/phrase-lemmas.txt')}
upstream = {}
for line in (ROOT / 'data/upstream/spreadthewordlist-july-2026.dict').read_text().splitlines():
    word, score = line.rsplit(';', 1)
    word = re.sub('[^A-Za-z]', '', word).upper()
    if 3 <= len(word) <= 21:
        upstream[word] = max(int(score), upstream.get(word, -1))
current = {l.split(';')[0] for l in lines('data/wordlist.txt')}

evidence, problems = [], []
reviewed = lines('data/score-corrections-review.txt')
if len(reviewed) != len(set(reviewed)):
    problems.append('duplicate review entry')
for word in reviewed:
    parts = lemmas.get(word)
    if word not in upstream:
        problems.append(word + ': not a source entry'); continue
    if upstream[word] >= 40 or word in current:
        problems.append(word + ': already eligible from the source'); continue
    if not parts:
        problems.append(word + ': not a WordNet multiword lemma'); continue
    common = all(zipf.get(p, 0) >= (3.0 if p in SHORT or len(p) <= 2 else 4.0) for p in parts)
    if not common:
        problems.append(word + ': a component is not common enough'); continue
    evidence.append({'entry': word, 'sourceScore': upstream[word], 'wordnetLemma': ' '.join(parts).lower(),
                     'allWordsCommon': True, 'advancedScore': 50})
if problems:
    raise SystemExit('Correction review failed:\n' + '\n'.join(problems))
out = ROOT / 'data/score-corrections.txt'
out.write_text(
    '# Crossword Studio Advanced fill score corrections, version 1.\n'
    '# These restate Spread the Word(list) entries (CC BY-NC-SA 4.0) with a raised score of 50.\n'
    '# They apply only when Advanced fill is on. The source list and Standard fill are unchanged.\n'
    '# Evidence and the review rule: score-corrections.json, score-corrections-review.txt, QUALITY_NOTICE.md.\n'
    + ''.join(f"{e['entry']};50\n" for e in sorted(evidence, key=lambda e: e['entry'])))
report = {'version': 1, 'entries': len(evidence), 'bySourceScore': {}, 'sha256': hashlib.sha256(out.read_bytes()).hexdigest(),
          'license': 'CC-BY-NC-SA-4.0 (restated source entries); selection CC0-1.0',
          'rule': 'Source score under 40; WordNet 3.0 multiword lemma; every word wordfreq Zipf >= 4.0 (short function words >= 3.0); reviewed by hand to exclude vulgar, violent, slur, real-person, brand and generic two-noun entries.',
          'corrections': evidence}
for e in evidence:
    report['bySourceScore'][str(e['sourceScore'])] = report['bySourceScore'].get(str(e['sourceScore']), 0) + 1
(ROOT / 'data/score-corrections.json').write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps({k: report[k] for k in ('entries', 'bySourceScore', 'sha256')}))
