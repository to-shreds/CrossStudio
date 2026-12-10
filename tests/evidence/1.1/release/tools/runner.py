#!/usr/bin/env python3
"""Detached job queue for the release benchmark.

Reads jobs.txt (one job per line: name<TAB>shell command) again whenever a slot frees, so jobs can be
appended while it runs. A job whose out/<name>.done exists is skipped; out/<name>.err records a
failed exit. The number of parallel jobs is read from parallel.txt each loop (default 2). The
runner stops when every listed job is done or failed and stop.txt exists, or when no job is pending
and stop.txt exists.
"""
import os, subprocess, time, sys

HOME = '/home/user/work/release'
OUT = os.path.join(HOME, 'out')
JOBS = os.path.join(HOME, 'jobs.txt')


def jobs():
    out = []
    with open(JOBS) as f:
        for line in f:
            line = line.rstrip('\n')
            if not line.strip() or line.startswith('#'):
                continue
            name, cmd = line.split('\t', 1)
            out.append((name, cmd))
    return out


def parallel():
    try:
        return max(0, int(open(os.path.join(HOME, 'parallel.txt')).read().strip()))
    except Exception:
        return 2


def log(msg):
    with open(os.path.join(HOME, 'runner.log'), 'a') as f:
        f.write(time.strftime('%H:%M:%S', time.gmtime()) + ' ' + msg + '\n')


running = {}
log('runner started pid %d' % os.getpid())
while True:
    for name, p in list(running.items()):
        code = p.poll()
        if code is None:
            continue
        del running[name]
        if code == 0:
            open(os.path.join(OUT, name + '.done'), 'w').write(time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()) + '\n')
            log('done ' + name)
        else:
            open(os.path.join(OUT, name + '.err'), 'w').write('exit %d\n' % code)
            log('FAILED %s exit %d' % (name, code))
    pending = [(n, c) for n, c in jobs()
               if n not in running and not os.path.exists(os.path.join(OUT, n + '.done'))
               and not os.path.exists(os.path.join(OUT, n + '.err'))]
    while pending and len(running) < parallel():
        name, cmd = pending.pop(0)
        logf = open(os.path.join(OUT, name + '.log'), 'w')
        running[name] = subprocess.Popen(['bash', '-c', cmd], stdout=logf, stderr=subprocess.STDOUT, cwd=os.path.join(HOME, 'tree'))
        log('start ' + name)
    if not running and not pending and os.path.exists(os.path.join(HOME, 'stop.txt')):
        log('runner stopped')
        sys.exit(0)
    time.sleep(5)
