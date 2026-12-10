#!/usr/bin/env python3
"""Assemble RESULTS.md from RESULTS-head.md, RESULTS-body.md and the judged groups."""
import io, contextlib, json, os, statistics
import results as R


def cap(fn, *a):
    buf = io.StringIO()
    with contextlib.redirect_stdout(buf): fn(*a)
    return buf.getvalue().strip()


def pct(a, b): return f'{a} of {b} ({100 * a / b:.1f}%)' if b else '-'


def s_of(g, size): return R.summaries(g)[size]


def runs_table(rows):
    out = ['| Run | Set | Size | Engine, words | Runs | Filled | Both | Pangram | No strict repeat | First fill, median / p95 (CPU ms), per seed | Largest step (ms) |',
           '|---|---|---|---|---|---|---|---|---|---|---|']
    for run, setname, label, gs in rows:
        for size in (15, 21):
            ss = [s_of(g, size) for g in gs if size in R.summaries(g)]
            if not ss: continue
            n = sum(s['runs'] for s in ss)
            f = sum(s['filled'] for s in ss); j = sum(s['joint'] for s in ss)
            p = sum(s['pangram'] for s in ss); nr = sum(s['noStrictRepeat'] for s in ss)
            ff = ' + '.join(f"{(s.get('firstFillMs') or {}).get('median')} / {(s.get('firstFillMs') or {}).get('p95')}" for s in ss)
            step = max((s.get('maxStepMs') or 0) for s in ss)
            out.append(f'| {run} | {setname} | {size} x {size} | {label} | {n} | {pct(f, n)} | {pct(j, n)} | {pct(p, n)} | {pct(nr, n)} | {ff} | {step} |')
    return '\n'.join(out)


A = [('A', 'catalog', '1.0.0, Familiar', ['A-e0-catalog-s1', 'A-e0-catalog-s2']),
     ('A', 'catalog', '1.1.0, Familiar', ['A-e1-catalog-s1', 'A-e1-catalog-s2']),
     ('A', 'held-out', '1.0.0, Familiar', ['A-e0-heldout-s1', 'A-e0-heldout-s2']),
     ('A', 'held-out', '1.1.0, Familiar', ['A-e1-heldout-s1', 'A-e1-heldout-s2'])]
BD = [('B', 'catalog', '1.1.0, Curated', ['B-e1-catalog-curated-s1', 'B-e1-catalog-curated-s2']),
      ('B', 'held-out', '1.1.0, Curated', ['B-e1-heldout-curated-s1', 'B-e1-heldout-curated-s2']),
      ('D', 'catalog', '1.1.0, Curated, Balanced, 30 s', ['D-e1-catalog-balanced-curated-s1'])]
C = [('C', 'catalog', '1.0.0, Clean', ['C-e0-catalog-clean-s1']), ('C', 'catalog', '1.1.0, Clean', ['C-e1-catalog-clean-s1'])]
E = [('E', 'catalog daily', '1.0.0, Familiar, Advanced', ['E-e0-daily-advanced-nopolicy-s1']),
     ('E', 'catalog daily', '1.1.0, Familiar, Advanced', ['E-e1-daily-advanced-nopolicy-s1']),
     ('E', 'catalog daily', '1.1.0, Familiar, Standard', ['E-e1-daily-standard-nopolicy-s1'])]
G = [('G', 'held-out Sunday', '1.0.0, Familiar, Best, 300 s', ['G-e0-heldout21-deep-familiar-s1']),
     ('G', 'held-out Sunday', '1.1.0, Familiar, Deep, 300 s', ['G-e1-heldout21-deep-familiar-s1']),
     ('G', 'held-out Sunday', '1.1.0, Curated, Deep, 300 s', ['G-e1-heldout21-deep-curated-s1'])]


def layouts():
    return '\n\n'.join([cap(R.compare, 'Catalog', ['A-e0-catalog-s1', 'A-e0-catalog-s2'], ['A-e1-catalog-s1', 'A-e1-catalog-s2'], 'catalog'),
                      cap(R.compare, 'Held-out', ['A-e0-heldout-s1', 'A-e0-heldout-s2'], ['A-e1-heldout-s1', 'A-e1-heldout-s2'], 'heldout')])


def all_table():
    out = [R.HEAD]
    for name, s in R.rows():
        line = R.fmt(name, s)
        if s.get('kind') and s['kind'] != 'cold': line = line.replace(f'| {name} |', f'| {name} ({s["kind"]}) |', 1)
        out.append(line)
    return '\n'.join(out)


def time_section():
    lines = []
    for label, gs in [('Run A, 1.0.0', ['A-e0-catalog-s1', 'A-e0-catalog-s2']), ('Run A, 1.1.0', ['A-e1-catalog-s1', 'A-e1-catalog-s2']),
                      ('Run B, 1.1.0', ['B-e1-catalog-curated-s1', 'B-e1-catalog-curated-s2']), ('Run C, 1.0.0', ['C-e0-catalog-clean-s1']),
                      ('Run C, 1.1.0', ['C-e1-catalog-clean-s1']), ('Run D, 1.1.0', ['D-e1-catalog-balanced-curated-s1'])]:
        lines.append(f'| {label} | {R.qualified_ms(gs, 15)} | {R.qualified_ms(gs, 21)} |')
    return '\n'.join(['| Run | 15 x 15 | 21 x 21 |', '|---|---|---|'] + lines)


head = open('RESULTS-head.md').read()
body = open('RESULTS-body.md').read()
doc = head + body
subs = {
    '{{RUN_A_TABLE}}': runs_table(A), '{{RUN_A_LAYOUTS}}': layouts(), '{{RUN_BD_TABLE}}': runs_table(BD), '{{RUN_C_TABLE}}': runs_table(C),
    '{{RUN_E_TABLE}}': runs_table(E), '{{RUN_F_TABLE}}': cap(R.constrained_table).split('\n', 2)[2].strip(), '{{RUN_G_TABLE}}': runs_table(G),
    '{{TARGETS}}': '\n\n'.join([
        cap(R.target_table, 'Run B, Curated words (the 1.1.0 fresh-install list), 1.1.0 engine', 'curated', ['B-e1-catalog-curated-s1', 'B-e1-catalog-curated-s2']),
        cap(R.target_table, 'Run A, Familiar words (the 1.0.0 default), 1.1.0 engine', 'familiar', ['A-e1-catalog-s1', 'A-e1-catalog-s2']),
        cap(R.target_table, 'Run A, Familiar words, 1.0.0 engine, for comparison', 'familiar', ['A-e0-catalog-s1', 'A-e0-catalog-s2'])]),
    '{{TIME_TABLE}}': time_section(), '{{ALL_TABLE}}': all_table(),
}
for k, v in subs.items(): doc = doc.replace(k, v)
open('RESULTS.md', 'w').write(doc)
left = [k for k in ['{{'] if k in doc]
print('placeholders left:', doc.count('{{'))
