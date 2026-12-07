#!/usr/bin/env python3
"""Publish validated starter patterns and reproducible manual-edit scenarios."""
import json
from pathlib import Path
from generate_templates import slots
from verify_witness import verify, dictionary, banned

ROOT=Path(__file__).resolve().parents[2]


def rows(cells,n):
    return ["".join(cells[r*n:(r+1)*n]).replace(".","#").replace(" ",".") for r in range(n)]


sources=[
    ("fixtures/benchmarks/daily15-reviewed.json","Daily 15"),
    ("fixtures/benchmarks/sunday21-reviewed.json","Sunday 21"),
]
templates=[]
audits=[]
scenario_index=[]
folder=ROOT/"fixtures/scenarios";folder.mkdir(parents=True,exist_ok=True)
for source,name in sources:
    item=json.loads((ROOT/source).read_text())
    audit=verify(item,True)
    audits.append(audit)
    n=item["width"];solution=item["solution"]
    template={
        "id":item["id"],"name":name,"size":n,"width":n,"height":n,
        "rows":rows(item["cells"],n),"metrics":audit["metrics"],
        "fillVerified":True,"familiarOnly":True,"referenceSolutionRows":rows(solution,n),
        "referenceSolutionNote":"A complete, independently checked cached example. Validate against the active profile before using as a warm start. It is never a manual constraint or evidence of a new cold solve.",
        "witnessSource":source,"witnessSha256":audit["solutionSha256"],
        "coldFillMethod":"Production hybrid engine, exact constraint search followed by Crosshare optimization. This reference was obtained by a real cold solve under the Familiar profile.",
    }
    templates.append(template)
    all_slots=slots(solution,n)
    theme_slots=sorted(all_slots,key=len,reverse=True)[:2]
    for kind in ("themes-only","partly-manual","near-complete","contradiction"):
        cells=["." if c=="." else " " for c in solution]
        if kind=="themes-only":
            for slot in theme_slots:
                for i in slot:cells[i]=solution[i]
        elif kind=="partly-manual":
            # Keep a representative dispersed quarter of the complete entries.
            for slot in all_slots[::4]:
                for i in slot:cells[i]=solution[i]
        elif kind=="near-complete":
            # A genuine shared unresolved corner, not a single last cell.
            for i,ch in enumerate(solution):
                r,c=divmod(i,n)
                if r>=6 or c>=6:cells[i]=ch
        else:
            # Prove the chosen prefix absent before labeling a negative fixture.
            slot=next(s for s in all_slots if len(s)>=4)
            impossible_prefix=next(p for p in ("QZX","JQX","ZXQ") if not any(
                len(w)==len(slot) and w.startswith(p) and score>=50 and w not in banned
                for w,score in dictionary.items()))
            for i,letter in zip(slot,impossible_prefix):cells[i]=letter
        ident=f"{n}-{kind}"
        record={"id":ident,"width":n,"height":n,"cells":cells,"sourceTemplate":item["id"],"familiarOnly":True,
                "description":"Original construction test position. The saved expected completion is test evidence, never a substitute for live search.",
                "manualEntryCount":sum(all(cells[i]!=" " for i in s) for s in all_slots)}
        if kind!="contradiction":record["knownCompletion"]=solution
        else:
            record["expected"]="No eligible word matches the prefixed unfinished slot. This direct dictionary contradiction is independently checked by the fixture builder."
            record["contradiction"]={"prefix":impossible_prefix,"slotCells":slot,"minimumScore":50}
        filename=ident+".json"
        (folder/filename).write_text(json.dumps(record,indent=2)+"\n")
        scenario_index.append({"id":ident,"file":"scenarios/"+filename})
    if n==21:
        manual=["." if c=="." else " " for c in solution]
        for slot in theme_slots:
            for i in slot:manual[i]=solution[i]
        practice={**template,"id":"sunday-manual-practice","name":"Sunday practice",
                  "manualRows":rows(manual,n),"manualThemeAnswers":["".join(solution[i] for i in s) for s in theme_slots],
                  "practiceNote":"Two fixed sample entries demonstrate manual construction. They are anchors, not a coherent theme."}
        templates.append(practice)

(ROOT/"fixtures/templates.json").write_text(json.dumps({"format":{"block":"#","empty":"."},"templates":templates},indent=2)+"\n")
(ROOT/"fixtures/scenarios.json").write_text(json.dumps(scenario_index,indent=2)+"\n")
(ROOT/"fixtures/benchmarks/independent-validation.json").write_text(json.dumps(audits,indent=2)+"\n")
print(json.dumps({"templates":[{"id":t["id"],"name":t["name"],"size":t["size"]} for t in templates],"scenarios":len(scenario_index)},indent=2))
