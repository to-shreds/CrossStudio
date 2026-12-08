#!/usr/bin/env python3
"""Record or compare the fixed-seed fill baseline.

record: two deterministic virtual-clock runs (they must agree exactly) plus repeated
        wall-clock trials, each in a fresh Node process with its CPU time and peak RSS.
traces: one deterministic run of the current engine, checked against the frozen Standard
        traces and vocabulary count; fast enough for every CI run.
compare: gate a candidate against a recorded baseline. For Standard mode every
        deterministic trace must match exactly, every fill must pass the independent
        check, and no wall-clock, CPU or memory median may regress by more than 20%.
"""
import argparse
from datetime import datetime, timezone
import json
import math
import os
from pathlib import Path
import platform
import statistics
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
TOLERANCE = 1.20
FLOOR_MS = 25  # Differences smaller than this are below timer and scheduling noise.
TRACE_FIELDS = ('firstState', 'state', 'firstWitnessMs', 'elapsedMs', 'firstPhase', 'visitsAtFirst', 'stepsAtFirst',
                'restartsAtFirst', 'firstSolutionSha256', 'finalState', 'finalSolutionSha256', 'improvements',
                'visitsAtEnd', 'diagnostics', 'placements', 'attempts')


def run_tool(args, out, extra):
    command = ['node', 'engine/tools/fill-baseline.mjs', '--out', str(out), *args, *extra]
    with open(str(out) + '.log', 'w') as log:
        proc = subprocess.Popen(command, cwd=ROOT, stdout=log, stderr=log)
        _, status, usage = os.wait4(proc.pid, 0)
    code = os.waitstatus_to_exitcode(status)
    if code not in (0, 2):
        raise RuntimeError(f'fill baseline failed ({code}); see {out}.log')
    report = json.loads(Path(out).read_text())
    report['process'] = {'userCpuSeconds': round(usage.ru_utime, 3), 'systemCpuSeconds': round(usage.ru_stime, 3),
                         'peakRssMiB': round(usage.ru_maxrss / 1024, 1)}
    Path(out).write_text(json.dumps(report, indent=2) + '\n')
    return report


def key(case):
    return f"{case['id']}#{case['seed']}"


def trace(case):
    return {f: case.get(f) for f in TRACE_FIELDS if f in case}


def percentile(values, p):
    values = sorted(values)
    return values[max(0, math.ceil(p * len(values)) - 1)] if values else None


def record(args):
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    extra = args.extra or []
    first = run_tool(['--clock', 'virtual'], out / 'virtual-1.json', extra)
    second = run_tool(['--clock', 'virtual'], out / 'virtual-2.json', extra)
    mismatched = [key(c) for c, d in zip(first['cases'], second['cases']) if trace(c) != trace(d)]
    if mismatched:
        raise SystemExit('Deterministic runs disagree: ' + ', '.join(mismatched))
    trials = [run_tool(['--clock', 'wall'], out / f'wall-{i}.json', extra) for i in range(1, args.trials + 1)]
    per_case = {}
    for trial in trials:
        for case in trial['cases']:
            per_case.setdefault(key(case), []).append(case)
    summary = {}
    for name, samples in per_case.items():
        times = [s.get('wallFirstMs', s.get('wallMs')) for s in samples
                 if s.get('firstSolutionSha256') and not s['problems']]
        summary[name] = {'trials': len(samples), 'verified': len(times), 'completionRate': len(times) / len(samples),
                         'medianMs': statistics.median(times) if times else None, 'p95Ms': percentile(times, .95)}
    result = {
        'recordedUtc': datetime.now(timezone.utc).isoformat(), 'host': platform.platform(), 'cpu': platform.processor() or platform.machine(),
        'cpuCount': os.cpu_count(), 'node': first['node'], 'engineSha256': first['engineSha256'], 'inputHashes': first['inputHashes'],
        'extraArguments': extra, 'dictionary': first['dictionary'],
        'deterministic': {'callsPerVirtualMs': first['callsPerVirtualMs'], 'budgets': first['budgets'],
                          'reproducedTwice': True, 'cases': {key(c): trace(c) for c in first['cases']},
                          'independentlyVerifiedFills': first['totals']['verified'], 'problems': first['totals']['problems'] + second['totals']['problems']},
        'wall': {'trials': args.trials, 'cases': summary,
                 'totalMedianMs': sum(v['medianMs'] or 0 for v in summary.values()),
                 'peakRssMiB': statistics.median(t['process']['peakRssMiB'] for t in trials),
                 'cpuSeconds': statistics.median(t['process']['userCpuSeconds'] + t['process']['systemCpuSeconds'] for t in trials),
                 'loadMs': statistics.median(t['loadMs'] for t in trials),
                 'problems': sum(t['totals']['problems'] for t in trials)},
        'scope': 'Linux host Node/V8, not an Android device. Deterministic traces use a counted virtual clock '
                 '(engine work units) so they reproduce on any machine. Wall-clock medians include only verified fills; '
                 'unresolved cases count against completion rate. Peak RSS and CPU are per process and include dictionary load.'}
    (out / 'summary.json').write_text(json.dumps(result, indent=2) + '\n')
    print(json.dumps({k: result['wall'][k] for k in ('totalMedianMs', 'peakRssMiB', 'cpuSeconds', 'problems')}))


def compare(args):
    base = json.loads(args.baseline.read_text())
    cand = json.loads(args.candidate.read_text())
    failures, notes = [], []
    if base['deterministic']['problems'] or cand['deterministic']['problems'] or cand['wall']['problems']:
        failures.append('An invalid or unverified fill was produced')
    if args.mode == 'standard':
        for name, expected in base['deterministic']['cases'].items():
            actual = cand['deterministic']['cases'].get(name)
            if actual != expected:
                failures.append(f'Standard trace changed for {name}: {expected} -> {actual}')
        if base['dictionary']['eligibleEntries'] != cand['dictionary']['eligibleEntries']:
            failures.append('Eligible vocabulary count changed')
        for name, b in base['wall']['cases'].items():
            c = cand['wall']['cases'].get(name)
            if c is None:
                failures.append('Missing case ' + name); continue
            if c['completionRate'] < b['completionRate']:
                failures.append(f'Completion dropped for {name}')
            if b['medianMs'] is not None and c['medianMs'] is not None:
                if c['medianMs'] > b['medianMs'] * TOLERANCE and c['medianMs'] - b['medianMs'] > FLOOR_MS:
                    failures.append(f"Latency regression for {name}: {b['medianMs']} -> {c['medianMs']} ms")
        for metric in ('totalMedianMs', 'peakRssMiB', 'cpuSeconds'):
            ratio = cand['wall'][metric] / base['wall'][metric]
            notes.append(f'{metric}: {base["wall"][metric]} -> {cand["wall"][metric]} ({ratio:.3f}x)')
            if ratio > TOLERANCE:
                failures.append(f'{metric} regressed {ratio:.3f}x')
    else:
        for metric in ('totalMedianMs', 'peakRssMiB', 'cpuSeconds'):
            notes.append(f'{metric}: Standard {base["wall"][metric]}, Advanced {cand["wall"][metric]} ({cand["wall"][metric] / base["wall"][metric]:.3f}x)')
    report = {'mode': args.mode, 'passed': not failures, 'failures': failures, 'notes': notes,
              'baselineEngine': base['engineSha256'], 'candidateEngine': cand['engineSha256'], 'tolerance': TOLERANCE, 'floorMs': FLOOR_MS}
    print(json.dumps(report, indent=2))
    if args.report:
        args.report.write_text(json.dumps(report, indent=2) + '\n')
    if failures:
        raise SystemExit(1)


def traces(args):
    base = json.loads(args.baseline.read_text())
    args.out.parent.mkdir(parents=True, exist_ok=True)
    cand = run_tool(['--clock', 'virtual'], args.out, [])
    actual = {key(c): trace(c) for c in cand['cases']}
    failures = [f'Standard trace changed for {name}' for name, expected in base['deterministic']['cases'].items()
                if actual.get(name) != expected]
    if cand['dictionary']['eligibleEntries'] != base['dictionary']['eligibleEntries']:
        failures.append('Eligible vocabulary count changed')
    if cand['totals']['problems']:
        failures.append('An invalid or unverified fill was produced')
    result = {'passed': not failures, 'failures': failures, 'cases': len(base['deterministic']['cases']),
              'eligibleEntries': cand['dictionary']['eligibleEntries'], 'verifiedFills': cand['totals']['verified'],
              'baselineEngine': base['engineSha256'], 'candidateEngine': cand['engineSha256']}
    print(json.dumps(result, indent=2))
    if failures:
        raise SystemExit(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    rec = sub.add_parser('record')
    rec.add_argument('--out', type=Path, required=True)
    rec.add_argument('--trials', type=int, default=5)
    rec.add_argument('extra', nargs=argparse.REMAINDER, help='Arguments after -- go to fill-baseline.mjs')
    cmp_ = sub.add_parser('compare')
    cmp_.add_argument('baseline', type=Path)
    cmp_.add_argument('candidate', type=Path)
    cmp_.add_argument('--mode', choices=['standard', 'advanced'], default='standard')
    cmp_.add_argument('--report', type=Path)
    trc = sub.add_parser('traces')
    trc.add_argument('baseline', type=Path)
    trc.add_argument('--out', type=Path, required=True)
    args = parser.parse_args()
    if args.command == 'record':
        if args.extra and args.extra[0] == '--':
            args.extra = args.extra[1:]
        record(args)
    elif args.command == 'traces':
        traces(args)
    else:
        compare(args)


if __name__ == '__main__':
    sys.exit(main())
