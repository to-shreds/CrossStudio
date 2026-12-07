"""Generate test witnesses with a separate CSP, never used by the Android app.

This provides independently constructed, strictly eligible full grids for testing
Crosshare's edit behavior. It is not the production autofill engine or a performance
substitute for it. Run from the project root with fixture path and time limit.
"""
import hashlib, json, math, random, sys, time
from pathlib import Path
from collections import defaultdict, deque

root=Path(__file__).resolve().parents[2]
fixture=json.loads(Path(sys.argv[1]).read_text())
limit=float(sys.argv[2]) if len(sys.argv)>2 else 60
seed=int(sys.argv[3]) if len(sys.argv)>3 else 1
allowlist_path=Path(sys.argv[4]) if len(sys.argv)>4 else None
allowlist=set(allowlist_path.read_text().splitlines()) if allowlist_path else None
if allowlist is not None and not allowlist:raise ValueError('Empty supplied allowlist')
rng=random.Random(seed)
banned={s for s in (root/'data/default-exclusions.txt').read_text().splitlines() if s.isalpha() and s.isupper()}
words=defaultdict(list)
for line in (root/'data/wordlist.txt').read_text().splitlines():
    w,s=line.split(';')
    if int(s)>=50 and w not in banned and (allowlist is None or w in allowlist):words[len(w)].append(w)
index={}
for n,ws in words.items():
    idx=[[0]*26 for _ in range(n)]
    for i,w in enumerate(ws):
        bit=1<<i
        for p,c in enumerate(w):idx[p][ord(c)-65]|=bit
    index[n]=idx
W,H=fixture['width'],fixture['height'];cells=fixture['cells'];slots=[];bycell=defaultdict(list)
for i,c in enumerate(cells):
    if c=='.':continue
    for d in (0,1):
        x,y=i%W,i//W
        if (d==0 and x>0 and cells[i-1]!='.') or (d==1 and y>0 and cells[i-W]!='.'):continue
        cs=[]
        while x<W and y<H and cells[y*W+x]!='.':
            cs.append(y*W+x);x+=d==0;y+=d==1
        if len(cs)<3:raise ValueError('Short slot')
        k=len(slots);slots.append(cs)
        for p,j in enumerate(cs):bycell[j].append((k,p))
crosses=[[] for _ in slots];lengths=[len(s) for s in slots];same=defaultdict(list)
for k,n in enumerate(lengths):same[n].append(k)
for j,entries in bycell.items():
    if len(entries)!=2:raise ValueError('Unchecked cell')
    (a,p),(b,q)=entries;crosses[a].append((b,p,q));crosses[b].append((a,q,p))
domains=[]
for cs in slots:
    n=len(cs);d=(1<<len(words[n]))-1
    for p,j in enumerate(cs):
        if cells[j]!=' ':d&=index[n][p][ord(cells[j])-65]
    domains.append(d)
deadline=time.monotonic()+limit;nodes=0

def propagate(ds,changed):
    queue=deque(changed);queued=set(changed);singletons=set()
    while queue:
        a=queue.popleft();queued.discard(a);da=ds[a]
        if not da:return False
        n=lengths[a]
        if da&(da-1)==0 and a not in singletons:
            singletons.add(a)
            for b in same[n]:
                if b==a or not(ds[b]&da):continue
                ds[b]&=~da
                if not ds[b]:return False
                if b not in queued:queue.append(b);queued.add(b)
        for b,p,q in crosses[a]:
            possible=[c for c in range(26) if da&index[n][p][c]]
            if len(possible)==26:continue
            match=0
            for c in possible:match|=index[lengths[b]][q][c]
            value=ds[b]&match
            if value!=ds[b]:
                if not value:return False
                ds[b]=value
                if b not in queued:queue.append(b);queued.add(b)
    return True

def solve(ds,changed):
    global nodes
    nodes+=1
    if time.monotonic()>deadline:raise TimeoutError
    if not propagate(ds,changed):return None
    open_=[(d.bit_count(),-sum(ds[b].bit_count()>1 for b,_,_ in crosses[a]),a) for a,d in enumerate(ds) if d&(d-1)]
    if not open_:return ds
    _,_,a=min(open_);d=ds[a];n=lengths[a];opts=[]
    while d:
        bit=d&-d;d-=bit;opts.append(bit.bit_length()-1)
    rng.shuffle(opts)
    def promise(i):
        w=words[n][i];value=0
        for b,p,q in crosses[a]:value+=math.log2(1+(ds[b]&index[lengths[b]][q][ord(w[p])-65]).bit_count())
        return value
    # Rank a sample, then retain all other candidates for bounded backtracking.
    sample=sorted(opts[:128],key=promise,reverse=True);opts=sample+opts[128:]
    for i in opts:
        new=ds.copy();new[a]=1<<i
        result=solve(new,[a])
        if result is not None:return result
    return None

begin=time.monotonic()
try:result=solve(domains,range(len(slots)))
except TimeoutError:result=None
record={'generator':'independent CSP fixture generator, not production engine','seed':seed,'elapsedMs':round((time.monotonic()-begin)*1000),'nodes':nodes,'minScore':50,'bannedCount':len(banned),'solved':result is not None}
if allowlist_path:
    record.update({'profile':'Familiar','allowlistSha256':hashlib.sha256(allowlist_path.read_bytes()).hexdigest(),'allowlistSource':'Shared runtime familiarity policy, temporary in-memory/intermediate intersection only'})
print(json.dumps(record),flush=True)
if result:
    solution=cells.copy();answers=[]
    for a,bit in enumerate(result):
        word=words[lengths[a]][bit.bit_length()-1];answers.append(word)
        for p,j in enumerate(slots[a]):
            if solution[j] not in (' ',word[p]):raise AssertionError('Cross conflict')
            solution[j]=word[p]
    assert len(answers)==len(set(answers));assert ' ' not in solution
    label=('generated-familiar-'+fixture['id']+'-seed'+str(seed)) if allowlist_path else ('generated-'+fixture['id'])
    out=root/'engine/benchmarks'/(label+'.json')
    out.parent.mkdir(exist_ok=True,parents=True)
    out.write_text(json.dumps({**fixture,'solution':solution,'familiarOnly':allowlist is not None,'generation':record},indent=2)+'\n')
    print(str(out),flush=True)
