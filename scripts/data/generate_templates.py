#!/usr/bin/env python3
"""Generate original rotationally symmetric, connected American grid patterns.

This checks structure only. Fillability is established separately by the engine.
"""
import json
import random
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def slots(cells, n):
    result = []
    for down in (False, True):
        for axis in range(n):
            run = []
            for pos in range(n + 1):
                index = pos * n + axis if down else axis * n + pos
                if pos < n and cells[index] != ".":
                    run.append(index)
                elif run:
                    result.append(run)
                    run = []
    return result


def connected(cells, n):
    open_cells = {i for i, c in enumerate(cells) if c != "."}
    if not open_cells:
        return False
    seen = {next(iter(open_cells))}
    todo = list(seen)
    while todo:
        i = todo.pop()
        row, col = divmod(i, n)
        for j in ((i-n if row else -1), (i+n if row+1<n else -1),
                  (i-1 if col else -1), (i+1 if col+1<n else -1)):
            if j in open_cells and j not in seen:
                seen.add(j)
                todo.append(j)
    return len(seen) == len(open_cells)


def metrics(cells, n):
    runs = slots(cells, n)
    return {"blocks": cells.count("."), "wordCount": len(runs),
            "minLength": min(map(len, runs)), "maxLength": max(map(len, runs)),
            "connected": connected(cells, n),
            "symmetric": [c == "." for c in cells] == [c == "." for c in cells[::-1]]}


def generate(n, seed, target_blocks):
    rng = random.Random(seed)
    cells = [" "] * (n * n)
    for iteration in range(target_blocks // 2):
        candidates = []
        for i in range((n*n)//2):
            j = n*n-1-i
            if cells[i] == ".":
                continue
            trial = cells.copy()
            trial[i] = trial[j] = "."
            runs = slots(trial, n)
            if min(map(len, runs)) < 3 or not connected(trial, n):
                continue
            # Discourage unusually open regions and long unchecked search chains.
            # Every letter still belongs to one across and one down entry.
            cost = sum(max(0, len(s)-8)**2 for s in runs)
            cost += sum(len(s)==3 for s in runs) * 0.5
            cost += rng.random() * 16
            candidates.append((cost, trial))
        if not candidates:
            break
        cells = min(candidates, key=lambda item: item[0])[1]
    return cells


def main():
    folder = ROOT / "fixtures" / "patterns"
    folder.mkdir(parents=True, exist_ok=True)
    manifest = []
    for n, blocks in ((15, 38), (21, 76)):
        for attempt in range(6):
            seed = 20261207 + n * 100 + attempt
            cells = generate(n, seed, blocks)
            identifier = f"original-{n}-{attempt+1}"
            item = {"id": identifier, "width": n, "height": n,
                    "cells": cells, "metrics": metrics(cells, n),
                    "provenance": {"kind": "original-generated-pattern", "seed": seed},
                    "fillability": "not-yet-benchmarked"}
            (folder / (identifier + ".json")).write_text(json.dumps(item, indent=2) + "\n")
            manifest.append({"id": identifier, "file": f"patterns/{identifier}.json", **item["metrics"]})
    (ROOT / "fixtures" / "patterns.json").write_text(json.dumps(manifest, indent=2) + "\n")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
