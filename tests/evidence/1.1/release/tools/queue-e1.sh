#!/bin/bash
# Queue every E1 job of tests/evidence/1.1/release/PLAN.md (and the gallery audit) for the bundle given.
# Usage: bash /home/user/work/release/queue-e1.sh /abs/path/crossword-engine.js
set -euo pipefail
R=/home/user/work/release
src=$1
sha=$(sha256sum "$src" | cut -d' ' -f1)
if grep -q 'engines/e1-' $R/jobs.txt; then echo "E1 jobs are already queued ($(grep -o 'engines/e1-[0-9a-f]*' $R/jobs.txt | sort -u)); refusing." >&2; exit 1; fi
E1=$R/engines/e1-${sha:0:12}.js
cp "$src" "$E1"
python3 - "$E1" <<'PY'
import sys
E1=sys.argv[1]
R='/home/user/work/release'
NODE='PATH=/home/user/tools/node-v24.22.3-linux-x64/bin:$PATH node'
OUT=R+'/out'
def cfg(profile,intensity='quick',b15=15000,b21=40000):
    return '{"profile":"%s","scoring":"advanced","policy":{"pangram":"require","duplication":"require","intensity":"%s"},"budget":{"15":%d,"21":%d},"extra":{"solver":2}}'%(profile,intensity,b15,b21)
lines=['# E1 jobs (1.1.0 release engine %s), declared in PLAN.md'%E1.split('/')[-1]]
def job(name,setname,config,seeds,k,n,extra=''):
    lines.append(f"{name}\t{NODE} engine/tools/bench.mjs --engine {E1} --set fixtures/bench-1.1/{setname}.json --config '{config}' --seeds {seeds} --shard {k}/{n}{extra} --clock cpu --out {OUT}/{name}.json")
for k in range(4):
    lines.append(f"audit-{k}\t{NODE} engine/tools/gallery-audit.mjs --engine {E1} --reference {E1} --profiles familiar,curated,clean --seeds 1,2 --stop-when-qualified --intensity quick --budget15 15000 --budget21 40000 --clock cpu --shard {k}/4 --resume --out {OUT}/audit-{k}.json")
for seed in (1,2):
    for k in range(8): job(f'A-e1-catalog-s{seed}-{k}','catalog',cfg('familiar'),seed,k,8)
    for k in range(2): job(f'A-e1-heldout-s{seed}-{k}','heldout',cfg('familiar'),seed,k,2)
for seed in (1,2):
    for k in range(8): job(f'B-e1-catalog-curated-s{seed}-{k}','catalog',cfg('curated'),seed,k,8)
    for k in range(2): job(f'B-e1-heldout-curated-s{seed}-{k}','heldout',cfg('curated'),seed,k,2)
for k in range(8): job(f'C-e1-catalog-clean-s1-{k}','catalog',cfg('clean'),1,k,8)
for k in range(8): job(f'D-e1-catalog-balanced-curated-s1-{k}','catalog',cfg('curated','balanced',30000,30000),1,k,8)
for k in range(2): job(f'E-e1-daily-advanced-nopolicy-s1-{k}','catalog','advanced-nopolicy-familiar',1,k,2,' --sizes 15')
for k in range(2): job(f'E-e1-daily-standard-nopolicy-s1-{k}','catalog','standard-nopolicy-familiar',1,k,2,' --sizes 15')
for k in range(2): job(f'F-e1-constrained-familiar-s1-{k}','constrained',cfg('familiar'),1,k,2)
for k in range(2): job(f'F-e1-constrained-curated-s1-{k}','constrained',cfg('curated'),1,k,2)
for k in range(4): job(f'G-e1-heldout21-deep-familiar-s1-{k}','heldout',cfg('familiar','deep',180000,300000),1,k,4,' --sizes 21')
for k in range(4): job(f'G-e1-heldout21-deep-curated-s1-{k}','heldout',cfg('curated','deep',180000,300000),1,k,4,' --sizes 21')
old=open(R+'/jobs.txt').read()
# E1 jobs go first, so the gallery audit and run A finish early; pending E0 jobs follow.
open(R+'/jobs.txt','w').write('\n'.join(lines)+'\n'+old)
print(len(lines)-1,'E1 jobs queued for',E1)
PY
echo "E1 bundle SHA-256 $sha" | tee -a $R/runner.log
