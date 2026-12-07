#!/usr/bin/env python3
"""Original benchmark patterns using groups of blocks to reduce large open areas."""
import json
import random
from pathlib import Path
from generate_templates import slots, connected, metrics

ROOT = Path(__file__).resolve().parents[2]


def generate(n, seed, target):
    rng=random.Random(seed)
    cells=[" "]*(n*n)
    for iteration in range(45):
        count=cells.count(".")
        if count>=target:break
        groups=[]
        for length in (3,2,1):
            for direction in (0,1):
                for row in range(n):
                    for col in range(n):
                        indices=[]
                        for offset in range(length):
                            r=row+offset*direction;c=col+offset*(1-direction)
                            if r>=n or c>=n:break
                            i=r*n+c;indices.extend((i,n*n-1-i))
                        else:
                            indices=set(indices)
                            new_count=sum(cells[i]!="." for i in indices)
                            if not new_count or count+new_count>target:continue
                            groups.append(indices)
        rng.shuffle(groups)
        choices=[]
        for indices in groups[:1600]:
            trial=cells[:]
            for i in indices:trial[i]="."
            runs=slots(trial,n)
            if min(map(len,runs))<3 or not connected(trial,n):continue
            adj=sum(trial[i]=="." and trial[i+1]=="." for i in range(n*n-1) if i%n<n-1)
            adj+=sum(trial[i]=="." and trial[i+n]=="." for i in range(n*n-n))
            cost=sum(max(0,len(s)-6)**2 for s in runs)
            cost+=max(0,len(runs)-(78 if n==15 else 144))*20
            cost-=adj*1.4
            cost+=rng.random()*24
            choices.append((cost,trial))
        if not choices:break
        cells=min(choices,key=lambda p:p[0])[1]
    return cells


for attempt in range(6):
    n=21;seed=684221+attempt
    cells=generate(n,seed,78)
    ident=f"cluster-{n}-{attempt+1}"
    item={"id":ident,"width":n,"height":n,"cells":cells,
          "metrics":metrics(cells,n),"provenance":{"kind":"original-generated-pattern","seed":seed},
          "fillability":"not-yet-benchmarked"}
    folder=ROOT/"fixtures/patterns";folder.mkdir(parents=True,exist_ok=True)
    (folder/(ident+".json")).write_text(json.dumps(item,indent=2)+"\n")
    print(ident,item["metrics"],flush=True)
