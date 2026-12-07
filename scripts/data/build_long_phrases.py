#!/usr/bin/env python3
"""Make a small transparent original supplement, separate from source scores."""
import collections
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
source = ROOT / "data/long-phrase-surfaces.txt"
entries = {}
for line in source.read_text().splitlines():
    if line.startswith("#") or not line.strip():
        continue
    word = re.sub("[^A-Z]", "", line.upper())
    if 16 <= len(word) <= 21:
        entries[word] = line
out = "# Original Crossword Studio starter long-phrase supplement. CC0-1.0.\n"
out += "# These50scores mean project editorial admission; they are not source-list ratings.\n"
out += "".join(f"{word};50\n" for word in sorted(entries))
(ROOT / "data/long-phrases.txt").write_text(out)
print(dict(sorted(collections.Counter(map(len,entries)).items())))
print("entries", len(entries))
