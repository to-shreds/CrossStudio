#!/usr/bin/env python3
"""Independently validate saved full-grid witnesses outside the JS engine."""
import argparse
import hashlib
import json
import subprocess
from pathlib import Path
from generate_templates import slots, metrics

ROOT=Path(__file__).resolve().parents[2]
dictionary={w:int(s) for w,s in (line.split(";") for line in (ROOT/"data/wordlist.txt").read_text().splitlines())}
banned=set(json.loads((ROOT/"data/default-exclusions.json").read_text())["banned"])
_familiar=None


def familiar_words():
    global _familiar
    if _familiar is None:
        # Use the exact production policy, but validate grid geometry, all words,
        # duplicates, fixed cells, source scores, and bans independently below.
        output=subprocess.check_output(['node',str(ROOT/'scripts/data/familiarity_report.mjs'),'--words'],cwd=ROOT,text=True)
        _familiar=set(json.loads(output))
    return _familiar


def verify(item, familiar_only=None):
    n=item["width"]
    assert item["height"]==n and n in (15,21)
    solution=item["solution"]
    manual=item["cells"]
    assert len(solution)==len(manual)==n*n
    assert all(c=="." or len(c)==1 and "A"<=c<="Z" for c in solution)
    assert all((c==".")== (solution[i]==".") for i,c in enumerate(manual))
    assert all(c==" " or c==solution[i] for i,c in enumerate(manual))
    m=metrics(manual,n)
    assert m["connected"] and m["symmetric"] and m["minLength"]>=3
    words=["".join(solution[i] for i in slot) for slot in slots(solution,n)]
    assert len(set(words))==len(words), "Repeated complete answer"
    assert all(w not in banned for w in words), "Default excluded entry in witness"
    assert all(dictionary.get(w,0)>=50 for w in words), "Non-clean dictionary entry in witness"
    if familiar_only is None:
        familiar_only=item.get('familiarOnly',False)
    if familiar_only:
        rejected=[w for w in words if w not in familiar_words()]
        assert not rejected, 'Familiarity gate rejected: '+', '.join(rejected)
    return {"id":item["id"],"valid":True,"size":n,"entryCount":len(words),
            "minScore":min(dictionary[w] for w in words),
            "fixedLetters":sum(c!="." and c!=" " for c in manual),
            "defaultExclusions":len(banned),
            "familiarOnly":familiar_only,
            "solutionSha256":hashlib.sha256("".join(solution).encode()).hexdigest(),
            "words":words,"metrics":m}


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("files",nargs="+")
    args=parser.parse_args()
    reports=[]
    for name in args.files:
        p=Path(name)
        report=verify(json.loads(p.read_text()))
        reports.append(report)
        print(json.dumps({k:v for k,v in report.items() if k!="words"}))
    (ROOT/"fixtures/benchmarks/independent-validation.json").write_text(json.dumps(reports,indent=2)+"\n")
