#!/usr/bin/env python3
"""Build deterministic, attributed offline data. Never invent source scores."""
import collections
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "data/upstream/spreadthewordlist-july-2026.dict"
SOURCE_SHA256 = "9aa4563eb82f9af45f3a9c4fbc7fe3c8c3e27da6b76cc48f5e09c499bd17e4ee"


def main():
    raw = SOURCE.read_bytes()
    assert hashlib.sha256(raw).hexdigest() == SOURCE_SHA256, "Upstream snapshot changed"
    words = {}
    for line in raw.decode("utf-8").splitlines():
        word, score_text = line.rsplit(";", 1)
        word = word.upper()
        score = int(score_text)
        if not re.fullmatch(r"[A-Z]{3,21}", word):
            continue
        if score < 40:
            continue
        words[word] = max(score, words.get(word, -1))
    original_count = len(words)
    supplement = ROOT / "data/long-phrases.txt"
    supplemental_count = 0
    if supplement.exists():
        for line in supplement.read_text().splitlines():
            if not line.strip() or line.startswith("#"):
                continue
            word, score_text = line.rsplit(";", 1)
            assert re.fullmatch(r"[A-Z]{16,21}", word), word
            assert int(score_text) == 50, word
            if word not in words:
                supplemental_count += 1
            words[word] = int(score_text)
    output = "".join(f"{word};{score}\n" for word, score in sorted(words.items()))
    target = ROOT / "data/wordlist.txt"
    target.write_text(output, encoding="utf-8")
    metadata = {
        "name": "Crossword Studio starter dictionary",
        "upstreamName": "Spread the Word(list)",
        "upstreamAuthors": ["Brooke Husic", "Enrique Henestroza Anguiano"],
        "upstreamRelease": "2026-07-01 (mirror commit description)",
        "retrievedDate": "2026-12-07",
        "upstreamUrl": "https://www.spreadthewordlist.com/",
        "mirrorUrl": "https://github.com/crosswordnexus/variety-constructor/blob/ba4492b79aebee2a8ba1ff712051f26193bc3b5e/resources/spreadthewordlist.dict",
        "mirrorBlobSha": "18438e0ca9830113e89497c0990fec2e59b04047",
        "sourceSha256": SOURCE_SHA256,
        "license": "CC-BY-NC-SA-4.0",
        "licenseUrl": "https://creativecommons.org/licenses/by-nc-sa/4.0/",
        "sourceChanges": "Uppercased, deduplicated by highest existing score, restricted to A-Z length3-21 and score40+. Original scores preserved.",
        "supplement": {"file": "long-phrases.txt", "entries": supplemental_count, "license": "CC0-1.0", "scoreMeaning": "50 is initial editorial admission by this project, not a Spread the Word(list) rating."},
        "upstreamEligibleEntries": original_count,
        "entries": len(words),
        "profiles": {"clean": {"minimumScore":50,"entries":sum(s>=50 for s in words.values())},
                     "broader": {"minimumScore":40,"entries":len(words)}},
        "byLength": dict(sorted(collections.Counter(map(len, words)).items())),
        "sha256": hashlib.sha256(output.encode()).hexdigest(),
        "cautions": [
            "The available mirrored snapshot contains entries only through15 letters; a separately authored supplement supplies a limited set of16-21letter phrases.",
            "Clean is the source list rating, not a promise of familiarity, freshness, or suitability for every audience.",
            "The source list can rate crosswordese and proper nouns50. User bans override eligibility.",
            "The publisher has a newer2026-10-01 snapshot. This build does not claim to contain it.",
            "The bundled dictionary is separate data under CC BY-NC-SA4.0, not AGPL program code."
        ]
    }
    (ROOT / "data/metadata.json").write_text(json.dumps(metadata,indent=2)+"\n")
    print(json.dumps({"entries":metadata["entries"],"profiles":metadata["profiles"],"supplement":supplemental_count,"sha256":metadata["sha256"]},indent=2))


if __name__ == "__main__":
    main()
