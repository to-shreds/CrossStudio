"""Repeat fixed host inputs in fresh solver processes and independently verify every witness."""
import argparse
from datetime import datetime, timezone
import hashlib
import json
import math
import os
from pathlib import Path
import platform
import statistics
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def timed_run(script, env, log):
    with log.open('w') as stream:
        proc = subprocess.Popen(['node', script], cwd=ROOT, env=env, stdout=stream, stderr=stream)
        _, status, usage = os.wait4(proc.pid, 0)
        proc.returncode = os.waitstatus_to_exitcode(status)
        if proc.returncode:
            raise RuntimeError(f'{script} failed. See {log}')
    return {'userCpuSeconds': round(usage.ru_utime, 3), 'systemCpuSeconds': round(usage.ru_stime, 3),
            'peakProcessRssMiB': round(usage.ru_maxrss / 1024, 1)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--trials', type=int, default=5)
    parser.add_argument('--out', type=Path, default=ROOT / 'build/repeated-benchmarks')
    args = parser.parse_args()
    if not 1 <= args.trials <= 30:
        parser.error('Choose 1 to 30 trials')
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    subprocess.run(['node', 'engine/build.mjs'], cwd=ROOT, check=True)
    cases, trials = {}, []
    for trial in range(1, args.trials + 1):
        folder = out / str(trial)
        folder.mkdir(exist_ok=True)
        env = dict(os.environ, CROSSWORD_BENCHMARK_DIR=str(folder), CROSSWORD_PROFILE='familiar')
        resources = {'trial': trial}
        for suite, script in [('ordinary', 'engine/tools/standard-benchmark.mjs'), ('phase2', 'engine/phase2-benchmark.mjs')]:
            resources[suite] = timed_run(script, env, folder / (suite + '.log'))
            report = json.loads((folder / (suite + '.json')).read_text())
            resources[suite]['dictionaryLoadMs'] = report['loadMs']
            for case in report['cases']:
                name = f"{case['size']} {case['kind']} {case.get('mode','placement')}"
                sample = {'elapsedMs': case['elapsedMs'], 'completed': bool(case.get('solution') or case.get('results')),
                          'state': case['state']}
                cases.setdefault(name, []).append(sample)
        subprocess.run(['node', 'engine/tools/verify-phase2.mjs'], cwd=ROOT, env=env, check=True)
        witness_bytes = (folder / 'phase2-independent.json').read_bytes()
        resources['checkedWitnesses'] = json.loads(witness_bytes)['checkedSolutions']
        resources['witnessReportSha256'] = hashlib.sha256(witness_bytes).hexdigest()
        trials.append(resources)
    summary = {}
    for name, samples in cases.items():
        times = sorted(s['elapsedMs'] for s in samples if s['completed'])
        summary[name] = {'trials': len(samples), 'verified': len(times), 'completionRate': len(times) / len(samples),
                         'medianFirstFillMs': statistics.median(times) if times else None,
                         'p95FirstFillMs': times[math.ceil(.95 * len(times)) - 1] if times else None, 'samples': samples}
    result = {'checkedUtc': datetime.now(timezone.utc).isoformat(), 'host': platform.platform(),
              'node': subprocess.check_output(['node', '--version'], text=True).strip(),
              'inputHashes': report['hashes'], 'seed': 2, 'ordinaryAndRebusBudgetMs': 20000,
              'themeBudgetMs': 30000, 'themeAttemptMs': 5000, 'cases': summary, 'resources': trials,
              'scope': 'Separate Linux host processes. CPU and peak RSS include dictionary load. Time to first engine-verified fill includes placement for themes. The external witness checker runs after each trial. Percentiles include successful trials only. Witness counts include repeated references. No phone or human editorial measure.'}
    (out / 'summary.json').write_text(json.dumps(result, indent=2) + '\n')
    print('Wrote', out / 'summary.json')


if __name__ == '__main__':
    main()
