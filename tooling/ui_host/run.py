#!/usr/bin/env python3
"""Render the app's screens on the host JVM (development tool; see tooling/ui_host/README.md).

Started by tooling/ui_shots.sh. Steps, each of which stops with a plain message when it fails:
  1. fetch the pinned Robolectric jars from Maven Central into .build-tools/robolectric/
     (tooling/ui_host/robolectric-lock.json holds every URL and SHA-256),
  2. copy the sources of the checkout to render (--root, default this checkout) into
     build/ui-host/<label>/root, so nothing is ever written into that checkout,
  3. build the engine bundle and the assets there with the checkout's own engine/build.mjs and
     tooling/prepare_assets.py,
  4. compile the app (Java 8 level, as the release build) and the harness,
  5. write the resource archive (build_resources.py; no aapt2 in a session),
  6. run the requested scenarios in one JVM (again in a JVM each for any it did not finish) and
     collect PNG and text files.
"""
import argparse
import fcntl
import hashlib
import http.client
import json
import os
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
HOME = HERE.parents[1]
CACHE = HOME / '.build-tools'
JARS = CACHE / 'robolectric'
LOCK = HERE / 'robolectric-lock.json'
MAVEN = ('https://repo.maven.apache.org/maven2/', 'https://repo1.maven.org/maven2/')
ANDROID_ALL = 'android-all-instrumented-16-robolectric-13921718-i7.jar'
PACKAGE = 'com.jon.crosswordstudio'
# What the snapshot of a checkout holds: everything the engine build, the asset step, the resource
# archive and the Java compile read. Paths that do not exist in a checkout are skipped.
SNAPSHOT = ['engine/build.mjs', 'engine/src', 'engine/vendor', 'engine/NOTICE.md', 'scripts/data', 'data', 'fixtures', 'solving',
            'tooling/prepare_assets.py', 'tooling/licenses', 'android/app/src/main/AndroidManifest.xml',
            'android/app/src/main/res', 'android/app/src/main/java']


# Robolectric reaches into these JDK packages by reflection (file descriptors, class loading, clocks).
OPENS = ['--add-opens=java.base/%s=ALL-UNNAMED' % package for package in (
    'java.lang', 'java.lang.reflect', 'java.lang.invoke', 'java.io', 'java.net', 'java.nio', 'java.security', 'java.text',
    'java.util', 'java.util.concurrent', 'jdk.internal.access', 'jdk.internal.loader', 'jdk.internal.misc', 'jdk.internal.ref',
    'jdk.internal.util.random', 'sun.nio.ch', 'sun.security.action')]


class Stop(Exception):
    pass


def say(text):
    print(text, flush=True)


def sha256(path):
    digest = hashlib.sha256()
    with open(path, 'rb') as stream:
        for block in iter(lambda: stream.read(1 << 20), b''):
            digest.update(block)
    return digest.hexdigest()


def download(url, dest, tries=6):
    """One file into dest. A first run asks for 28 files in a row, and Maven Central or the session's
    proxy may answer 429 (too many requests): that, a busy server and a dropped connection are tried
    again after a pause. A refusal (403, 404, 407) is not."""
    pause = 10
    for attempt in range(1, tries + 1):
        try:
            with urllib.request.urlopen(url, timeout=600) as response, open(dest, 'wb') as stream:
                shutil.copyfileobj(response, stream, 1 << 20)
            time.sleep(1)  # the next file is not asked for at once
            return
        except (OSError, http.client.HTTPException) as error:
            if isinstance(error, urllib.error.HTTPError):
                again = error.code in (408, 429, 500, 502, 503, 504)
            else:
                again = not re.search(r'Tunnel connection failed: (?!429|503)\d', str(error))
            if not again or attempt == tries:
                raise
            after = (error.headers.get('Retry-After') or '') if isinstance(error, urllib.error.HTTPError) and error.headers else ''
            wait = min(int(after), 300) if after.isdigit() else pause
            say('    %s; waiting %d s, then trying again (%d of %d)' % (error, wait, attempt, tries - 1))
            time.sleep(wait)
            pause = min(pause * 2, 120)


def fetch():
    """Every jar of the lock file is in the cache with its pinned SHA-256, downloading what is missing."""
    lock = json.loads(LOCK.read_text())
    JARS.mkdir(parents=True, exist_ok=True)
    stamp = JARS / '.verified.json'
    try:
        verified = json.loads(stamp.read_text())
    except (OSError, ValueError):
        verified = {}
    changed = False
    for name, pin in lock.items():
        if not any(pin['url'].startswith(prefix) for prefix in MAVEN):
            raise Stop('%s: the lock file names a host other than Maven Central: %s' % (name, pin['url']))
        dest = JARS / name
        if dest.is_file():
            stat = dest.stat()
            mark = [pin['sha256'], stat.st_size, stat.st_mtime_ns]
            if verified.get(name) == mark:
                continue  # checked before and untouched since; hashing 400 MB on every run is not worth it
            if stat.st_size == pin['bytes'] and sha256(dest) == pin['sha256']:
                verified[name] = mark
                changed = True
                continue
            say('  %s in the cache does not match its pin; downloading it again' % name)
        say('  downloading %s (%.1f MB)' % (name, pin['bytes'] / 1e6))
        pending = dest.with_name(dest.name + '.%d.part' % os.getpid())
        try:
            download(pin['url'], pending)
            if pending.stat().st_size != pin['bytes'] or sha256(pending) != pin['sha256']:
                raise Stop('Pinned SHA-256 mismatch for %s downloaded from %s' % (name, pin['url']))
            pending.replace(dest)
        except (OSError, http.client.HTTPException) as error:
            raise Stop('Cannot download %s: %s\nThe jars already downloaded stay in the cache; run the command again later.' % (pin['url'], error))
        finally:
            if pending.exists():
                pending.unlink()
        stat = dest.stat()
        verified[name] = [pin['sha256'], stat.st_size, stat.st_mtime_ns]
        changed = True
    if changed:
        pending = stamp.with_name(stamp.name + '.%d.part' % os.getpid())
        pending.write_text(json.dumps(verified, indent=1) + '\n')
        pending.replace(stamp)
    return [JARS / name for name in lock if name != ANDROID_ALL]


def need(path, hint):
    if not path.exists():
        raise Stop('%s is missing. %s' % (path, hint))
    return path


def run(command, cwd=None, env=None, quiet=True):
    result = subprocess.run([str(part) for part in command], cwd=cwd, env=env, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    output = '\n'.join(line for line in result.stdout.splitlines() if not line.startswith('Picked up '))
    if result.returncode:
        raise Stop('Command failed (%d): %s\n%s' % (result.returncode, ' '.join(str(part) for part in command[:6]), output[-6000:]))
    if not quiet and output.strip():
        say(output)
    return output


def describe_source(root):
    """Where the rendered sources came from, for the record next to the pictures."""
    def git(*args):
        result = subprocess.run(['git', '-C', str(root), *args], text=True, capture_output=True)
        return result.stdout.strip() if result.returncode == 0 else ''
    head, branch = git('rev-parse', 'HEAD'), git('rev-parse', '--abbrev-ref', 'HEAD')
    dirty = [line for line in git('status', '--porcelain', '--', 'android', 'engine', 'data', 'fixtures', 'scripts', 'tooling/prepare_assets.py').splitlines() if line.strip()]
    return {'root': str(root), 'commit': head or 'unknown', 'branch': branch or 'unknown', 'uncommitted': dirty}


def snapshot(root, work):
    """Copy what the build reads into work/root. The checkout itself is only read."""
    copy = work / 'root'
    if copy.exists():
        shutil.rmtree(copy)
    skip = shutil.ignore_patterns('dist', 'node_modules', '__pycache__', '*.pyc', 'assets')
    for part in SNAPSHOT:
        source = root / part
        if source.is_dir():
            shutil.copytree(source, copy / part, ignore=skip)
        elif source.is_file():
            (copy / part).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, copy / part)
    for part in ('engine/build.mjs', 'tooling/prepare_assets.py', 'android/app/src/main/AndroidManifest.xml', 'android/app/src/main/java'):
        need(copy / part, 'Is %s a CrossStudio checkout?' % root)
    return copy


def build(root, work, jars):
    copy = snapshot(root, work)
    built = [line for line in run(['node', copy / 'engine/build.mjs'], cwd=copy).splitlines() if line.startswith('Built ')]
    say('  engine: ' + (built[-1] if built else 'built'))
    run([sys.executable, copy / 'tooling/prepare_assets.py'], cwd=copy)
    android_jar = need(Path(os.environ.get('CROSSSTUDIO_UI_ANDROID_JAR', CACHE / 'platform/android-36/android.jar')), 'Run: bash tooling/cloud_session.sh setup')
    ecj = need(CACHE / 'ecj-3.40.0.jar', 'Run: bash tooling/cloud_session.sh setup')
    javet = need(CACHE / 'javet-6.0.4.jar', 'Run: bash tooling/cloud_session.sh setup')
    need(CACHE / 'javet-host/libjavet-v8-linux-x86_64.v.6.0.4.so', 'Run: bash tooling/cloud_session.sh setup')
    classes = work / 'classes'
    if classes.exists():
        shutil.rmtree(classes)
    app_sources = sorted((copy / 'android/app/src/main/java').rglob('*.java'))
    # The app at Java 8 source level with the compiler the release build uses, so a source that
    # would not build for the phone does not build here either.
    run(['java', '-jar', ecj, '-8', '-nowarn', '-encoding', 'UTF-8', '-classpath', os.pathsep.join(map(str, [android_jar, javet])),
         '-d', classes / 'app', *app_sources])
    host_sources = sorted((HERE / 'java').rglob('*.java')) + sorted((HERE / 'standins').rglob('*.java'))
    run(['java', '-jar', ecj, '-8', '-nowarn', '-encoding', 'UTF-8', '-classpath', os.pathsep.join(map(str, [classes / 'app', android_jar, javet, *jars])),
         '-d', classes / 'host', *host_sources])
    sys.path.insert(0, str(HERE))
    import build_resources
    archive = work / 'resources.ap_'
    extra = [('licenses/runtime/' + path.name, path) for path in sorted((copy / 'tooling/licenses').glob('*.txt'))]
    try:
        made = build_resources.build(copy, android_jar, archive, extra)
    except build_resources.Unsupported as error:
        raise Stop('build_resources: %s' % error)
    config = work / 'config/com/android/tools'
    config.mkdir(parents=True, exist_ok=True)
    (config / 'test_config.properties').write_text(
        'android_merged_manifest=%s\nandroid_resource_apk=%s\nandroid_custom_package=%s\n'
        % (copy / 'android/app/src/main/AndroidManifest.xml', archive, PACKAGE))
    # Robolectric looks its Android jar up by file name in one folder; give it a folder with just that.
    sdk = work / 'sdk'
    sdk.mkdir(exist_ok=True)
    link = sdk / ANDROID_ALL
    if link.is_symlink() or link.exists():
        link.unlink()
    link.symlink_to(JARS / ANDROID_ALL)
    say('  compiled %d app sources and %d harness sources; resource archive %d entries, %.1f MB'
        % (len(app_sources), len(host_sources), made['entries'], made['bytes'] / 1e6))
    # The plain framework jar comes last: JUnit reads @Config outside the sandbox, and its defaults name
    # android.app.Application. Inside the sandbox every android class comes from the instrumented jar.
    return [work / 'config', classes / 'host', classes / 'app', javet, *jars, android_jar], sdk


def java_command(classpath, sdk, out, specs, render, heap, source=''):
    return ['java', '-Xmx%dm' % heap, '-XX:+UseSerialGC', '-Djava.awt.headless=true', *OPENS,
            '-Drobolectric.offline=true', '-Drobolectric.dependency.dir=%s' % sdk,
            '-Drobolectric.usePreinstrumentedJars=true', '-Drobolectric.logging.enabled=true',
            '-Djavet.lib.loading.type=custom', '-Djavet.lib.loading.path=%s' % (CACHE / 'javet-host'),
            '-Duihost.out=%s' % out, '-Duihost.scenarios=%s' % ','.join(specs), '-Duihost.render=%s' % render,
            '-Duihost.projects=%s' % (HERE / 'projects'), '-Duihost.source=%s' % source,
            '-cp', os.pathsep.join(map(str, classpath)), 'com.jon.crosswordstudio.uihost.Main']


def main():
    parser = argparse.ArgumentParser(prog='tooling/ui_shots.sh', description='Render the screens of the app on the host JVM.')
    parser.add_argument('--root', help='the checkout whose app sources are rendered (default: this checkout); it is only read')
    parser.add_argument('--out', help='output folder (default build/ui-shots, or build/ui-shots/<name of --root>)')
    parser.add_argument('--device', default='phone', help='device for scenarios named without @device: words of phone, narrow, land, bigfont, nobars joined by + (default phone)')
    parser.add_argument('--all-devices', action='store_true', help='run each named scenario on phone, narrow, land and bigfont')
    parser.add_argument('--render', default='hardware', choices=['hardware', 'software'], help='hardware (the device renderer, default) or software (View.draw on a canvas)')
    parser.add_argument('--isolate', action='store_true', help='run every scenario in a JVM of its own (slower; by default one JVM runs them all and only the scenarios it did not finish are run again on their own)')
    parser.add_argument('--heap', type=int, default=1500, help='JVM heap limit in MB (default 1500)')
    parser.add_argument('--timeout', type=int, default=300, help='seconds allowed per scenario; a JVM is stopped after this times the number of scenarios it runs (default 300)')
    parser.add_argument('--list', action='store_true', help='list the scenarios and stop')
    parser.add_argument('scenarios', nargs='*', help='scenario or scenario@device; none means every scenario')
    args = parser.parse_args()
    root = Path(args.root).resolve() if args.root else HOME
    label = 'self' if root == HOME else re.sub(r'[^A-Za-z0-9._-]', '_', root.name) or 'root'
    out = Path(args.out).resolve() if args.out else HOME / 'build/ui-shots' / ('' if root == HOME else label)
    work = HOME / 'build/ui-host' / label
    started = time.time()
    try:
        say('ui_shots: sources %s' % root)
        jars = fetch()
        work.mkdir(parents=True, exist_ok=True)
        # The work folder is rebuilt by every run, so two runs for the same sources must not overlap.
        guard = open(work / '.lock', 'w')
        try:
            fcntl.flock(guard, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            raise Stop('another ui_shots run is using %s; wait for it to end' % work)
        if not args.list and (not args.scenarios or any(s.split('@')[0] in ('autoclue-file', 'autoclue-online') for s in args.scenarios)):
            run([sys.executable, HOME / 'tests/fixtures/autoclue-1.1.2/generate.py'])
        classpath, sdk = build(root, work, jars)
        listing = run(java_command(classpath, sdk, out, [], args.render, 256) + ['--list'])
        # Every scenario except the harness self-tests, which run only when they are named.
        known = [line.split()[0] for line in listing.splitlines() if line.strip() and not line.startswith('selftest-')]
        if args.list:
            say(listing)
            return 0
        devices = ['phone', 'narrow', 'land', 'bigfont'] if args.all_devices else [args.device]
        specs = []
        for name in args.scenarios or known:
            specs += [name] if '@' in name else ['%s@%s' % (name, device) for device in devices]
        out.mkdir(parents=True, exist_ok=True)
        origin = describe_source(root)
        (out / 'SOURCE.json').write_text(json.dumps(origin, indent=2) + '\n')
        source = '%s at %s (%s)%s' % (origin['root'], origin['commit'][:12], origin['branch'], ', with %d uncommitted changes' % len(origin['uncommitted']) if origin['uncommitted'] else '')
        # One JVM runs every scenario (the Android runtime is loaded once). A scenario that fails is
        # reported and the next one starts; scenarios the JVM never finished, because it crashed or was
        # stopped, are run again in a JVM each.
        pending = [[spec] for spec in specs] if args.isolate else [specs]
        passed, failed = [], []
        while pending:
            group = pending.pop(0)
            limit = args.timeout * len(group)
            command = java_command(classpath, sdk, out, group, args.render, args.heap, source)
            log = work / ('run-%s.log' % re.sub(r'[^A-Za-z0-9._-]', '_', '+'.join(group))[:120])
            ok, bad = set(), set()
            with open(log, 'w') as record:
                process = subprocess.Popen(command, cwd=work, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
                deadline = time.time() + limit
                killer = threading.Timer(limit, process.kill)
                killer.start()
                try:
                    for line in process.stdout:
                        record.write(line)
                        if line.startswith('Picked up '):
                            continue
                        if line.startswith(('SCENARIO ', 'SNAPSHOT ', 'FAILURE SNAPSHOT ', 'DONE ', 'FAILED', 'MEASURE ', 'RESULT ', '  ')):
                            say(line.rstrip('\n'))
                        if line.startswith('DONE '):
                            ok.add(line.split()[1])
                        named = re.match(r'FAILED (\S+@\S+): ', line)
                        if named:
                            bad.add(named.group(1))
                    code = process.wait()
                finally:
                    killer.cancel()
                if time.time() >= deadline and code != 0:
                    say('FAILED: the JVM was stopped after %d s (see %s)' % (limit, log))
                elif code not in (0, 1):
                    say('FAILED: the JVM ended with code %d (see %s)' % (code, log))
            passed += [spec for spec in group if spec in ok]
            failed += [spec for spec in group if spec in bad and spec not in ok]
            unfinished = [spec for spec in group if spec not in ok and spec not in bad]
            if unfinished and len(group) > 1:
                say('ui_shots: the JVM ended before %d scenario(s) finished; running each in a JVM of its own' % len(unfinished))
                pending = [[spec] for spec in unfinished] + pending
            else:
                failed += unfinished
        say('ui_shots: %d of %d scenario runs passed in %.0f s; output in %s' % (len(passed), len(specs), time.time() - started, out))
        if failed:
            say('ui_shots: failed: ' + ', '.join(failed) + ' (logs in %s)' % work)
        return 1 if failed else 0
    except Stop as error:
        say('ui_shots: ' + str(error))
        return 2


if __name__ == '__main__':
    sys.exit(main())
