#!/usr/bin/env python3
"""Publish original preset geometry with explicit, independently checked metrics.

The catalog distinguishes geometry validation from actual complete-fill witnesses.
No publisher grids or proprietary layout collections are copied.
"""
import json
import random
from collections import Counter
from pathlib import Path
from generate_templates import slots, connected, metrics

ROOT = Path(__file__).resolve().parents[2]


def themed(n, seed, lengths, target):
    rng = random.Random(seed)
    cells = [' '] * (n*n)
    protected = set()
    rows = [3, n//2, n-4] if len(lengths)==3 else [3,7,n//2,n-8,n-4]
    for row,length in zip(rows,lengths):
        left=(n-length)//2 if row<=n//2 else (n-length+1)//2
        for col in range(n):
            i=row*n+col
            if left<=col<left+length: protected.add(i)
            else: cells[i]='.'
    if any(len(s)<3 for s in slots(cells,n)) or not connected(cells,n):
        raise ValueError('Initial theme rails are not a valid grid')
    for _ in range((target-cells.count('.'))//2):
        choices=[]
        for i in range((n*n)//2):
            j=n*n-1-i
            if cells[i]=='.' or i in protected or j in protected: continue
            trial=cells.copy();trial[i]=trial[j]='.'
            runs=slots(trial,n)
            if any(len(s)<3 for s in runs) or not connected(trial,n):continue
            cost=sum(max(0,len(s)-7)**2 for s in runs if not set(s)<=protected)
            cost+=sum(len(s)==3 for s in runs)*.3+rng.random()*12
            choices.append((cost,trial))
        if not choices:break
        cells=min(choices,key=lambda x:x[0])[1]
    return cells


def detail(cells,n):
    m=metrics(cells,n);lengths=[len(s) for s in slots(cells,n)]
    m.update({'blackPercentage':round(m['blocks']/(n*n)*100,1),
              'threeLetterWords':sum(v==3 for v in lengths),
              'lengthHistogram':dict(sorted(Counter(lengths).items())),
              'whiteCells':n*n-m['blocks']})
    return m


def template(ident,name,n,cells,group,**extra):
    m=detail(cells,n)
    if not(m['symmetric'] and m['connected'] and m['minLength']>=3):raise ValueError(ident)
    return {'id':ident,'name':name,'size':n,'width':n,'height':n,
            'rows':[''.join('#' if c=='.' else '.' for c in cells[y*n:(y+1)*n]) for y in range(n)],
            'metrics':m,'category':group,'geometryVerified':True,'fillVerified':False,
            'provenance':{'kind':'original-project-generated-layout'},**extra}


def main():
    existing=json.loads((ROOT/'fixtures/templates.json').read_text())['templates']
    catalog=[];seen=set()
    for t in existing:
        cells=['.' if c=='#' else ' ' for row in t['rows'] for c in row]
        item=dict(t);item['metrics']=detail(cells,t['size']);item['category']='Verified starters';item['geometryVerified']=True
        item['fillVerified']=bool(t.get('referenceSolutionRows'));catalog.append(item)
        seen.add((t['size'],tuple(cells)))
    for p in sorted((ROOT/'fixtures/patterns').glob('*.json')):
        if p.name.startswith('theme-rails-'):continue
        t=json.loads(p.read_text());n=t['width'];cells=t['cells'];key=(n,tuple(cells))
        if key in seen:continue
        m=detail(cells,n)
        # Keep publication-sized general templates; original starters remain available.
        if m['wordCount']>(78 if n==15 else 140):continue
        seen.add(key)
        catalog.append(template(t['id'],f"{n} × {n} · {m['wordCount']} words · pattern {len(catalog)+1}",n,cells,'General layouts'))
    plan=[(15,[11,9,11],34),(15,[13,7,13],36),(15,[15,9,15],36),(15,[9,11,9],32),
          (21,[17,13,17],72),(21,[15,9,15],70),(21,[19,11,19],74),(21,[17,13,21,13,17],76),
          (15,[10,9,10],34),(15,[12,7,12],36),(15,[14,9,14],36),
          (21,[16,11,16],72),(21,[18,13,18],74),(21,[20,9,20],74)]
    for index,(n,lengths,blocks) in enumerate(plan):
        seed=2026120800+index
        ident=f'theme-rails-{n}-{index+1}'
        save=ROOT/'fixtures/patterns'/f'{ident}.json'
        if save.exists():cells=json.loads(save.read_text())['cells']
        else:
            cells=themed(n,seed,lengths,blocks)
            save.write_text(json.dumps({'id':ident,'width':n,'height':n,'cells':cells,'metrics':detail(cells,n),'seed':seed,'themeLengths':lengths},indent=2)+'\n')
        key=(n,tuple(cells))
        if key in seen:continue
        seen.add(key)
        catalog.append(template(ident,f"Theme rows {' / '.join(map(str,lengths))}",n,cells,'Long theme layouts',themeLengths=lengths))
    for proof in sorted((ROOT/'fixtures/phase2').glob('catalog-*.json')):
        f=json.loads(proof.read_text());n=f['width'];cells=f['cells'];reference=f['solution']
        if len(reference)!=n*n or not f.get('validation',{}).get('valid'):raise ValueError('Invalid catalog witness '+str(proof))
        rows=[''.join('#' if c=='.' else c for c in reference[y*n:(y+1)*n]) for y in range(n)]
        item=next((t for t in catalog if t['id']==f['id']),None)
        if item is None:
            m=detail(cells,n);item=template(f['id'],f"Sunday 21 · {m['wordCount']} words · verified",n,cells,'Verified starters');catalog.append(item)
        item['referenceSolutionRows']=rows;item['fillVerified']=True;item['referenceEvidence']=str(proof.relative_to(ROOT))
    # Quarter-turn rotations give a deliberate Down-theme option, not duplicate Across labels.
    originals=catalog.copy()
    for t in originals:
        if t['category']!='Long theme layouts':continue
        n=t['size'];flat=''.join(t['rows']);rot=[flat[(n-1-x)*n+y] for y in range(n) for x in range(n)]
        cells=['.' if c=='#' else ' ' for c in rot];key=(n,tuple(cells))
        if key in seen:continue
        seen.add(key);catalog.append(template(t['id']+'-down',t['name']+' · Down',n,cells,'Down theme layouts',themeLengths=t['themeLengths']))
    out={'format':{'block':'#','empty':'.'},'version':1,'templates':catalog,
         'notes':'Geometry is checked for every preset. A fillVerified flag is set only when a complete reference witness is supplied. Word-count guidelines differ by publication.'}
    (ROOT/'fixtures/layout-catalog.json').write_text(json.dumps(out,indent=2)+'\n')
    print(json.dumps({'templates':len(catalog),'sizes':dict(Counter(t['size'] for t in catalog)),
                      'range':{n:{'blocks':sorted(set(t['metrics']['blocks'] for t in catalog if t['size']==n)),
                                  'words':sorted(set(t['metrics']['wordCount'] for t in catalog if t['size']==n))} for n in (15,21)}}))


if __name__=='__main__':main()
