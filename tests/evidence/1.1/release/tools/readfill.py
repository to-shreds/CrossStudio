#!/usr/bin/env python3
"""Print the answers of a recorded fill so it can be read: python3 readfill.py GROUP ID [SEED]"""
import glob, json, sys
R = '/home/user/work/release'
group, cid = sys.argv[1], sys.argv[2]
seed = int(sys.argv[3]) if len(sys.argv) > 3 else None
for f in sorted(glob.glob(f'{R}/out/{group}-[0-9]*.json')):
    for r in json.load(open(f))['results']:
        if r['id'] != cid or (seed and r['seed'] != seed): continue
        g = r.get('solution')
        if not g: print(cid, 'no fill', r['state'], r.get('reason')); continue
        rows = [''.join(c if len(c) == 1 else '[' + c + ']' for c in row) for row in g]
        print(f"{group} {cid} seed {r['seed']} state {r['state']}/{r['policyState']} first fill {r['firstFillMs']} ms qualified {r.get('engineQualifiedMs')} ms")
        for row in rows: print('  ' + row)
        H, W = len(g), len(g[0])
        def runs(lines):
            out = []
            for line in lines:
                for w in ''.join(line).split('#'):
                    if len(w) >= 3: out.append(w)
            return out
        across = runs(g)
        down = runs([[g[i][j] for i in range(H)] for j in range(W)])
        print('  Across:', ' '.join(across))
        print('  Down:  ', ' '.join(down))
