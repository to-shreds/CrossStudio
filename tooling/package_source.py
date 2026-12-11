#!/usr/bin/env python3
"""Package the distributable source with deterministic metadata and a hash manifest.

Use --dry-run before final docs are ready. A normal invocation writes only the
versioned source ZIP under dist/. --verify checks an existing archive without
extracting or executing it. Signing keys, caches, downloaded dependencies,
generated assets, and temporary combined vocabulary lists are never sources.
"""
import argparse
from collections import Counter
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import stat
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = 'SOURCE-MANIFEST.json'
DEFAULT_EPOCH = 1796601600  # 2026-12-07 00:00:00 UTC; reproducibility, not build time.
MAX_SOURCE_BYTES = 256 * 1024 * 1024

# Explicit files and directory/extension rules. Unknown root files, downloads,
# screenshots, runtime binaries, APKs, and generated JS bundles are not included.
ALLOWED_FILES = {
    '.gitignore', 'AGENTS.md', 'LICENSE', 'NOTICE.md', 'README.md', 'HANDOFF.md', 'RECOVERY.md', 'build.sh',
    'recovery/0.2.0/SOURCE-MANIFEST.json',
    'android/build.sh', 'android/app/src/main/AndroidManifest.xml',
    'engine/API.md', 'engine/NOTICE.md', 'engine/build.mjs',
    'engine/benchmark.mjs', 'engine/edit-benchmark.mjs',
    'engine/phase2-benchmark.mjs', 'engine/catalog-benchmark.mjs', 'engine/catalog-repair-fixtures.mjs',
}
ALLOWED_TREES = {
    '.circleci': {'.yml'},
    'solving': {'.js', '.html', '.css', '.json'},
    'android/app/src/main/java': {'.java'},
    'android/app/src/main/res': {'.xml'},
    'data': {'.txt', '.dict', '.json', '.md'},
    'docs': {'.md', '.txt', '.json'},
    'engine/src': {'.js'},
    'engine/tests': {'.mjs', '.js', '.json'},
    'engine/tools': {'.mjs', '.js', '.py', '.json'},
    'engine/vendor/crosshare': {'.ts', '.txt', '.md', ''},
    'engine/benchmarks': {'.json', '.jsonl', '.md'},
    'fixtures': {'.json', '.jsonl', '.md'},
    'scripts/data': {'.py', '.js', '.mjs'},
    'tests': {'.java', '.py', '.mjs', '.json', '.jsonl', '.md', '.txt'},
    '.github/workflows': {'.yml', '.yaml'},
    'tooling': {'.html', '.sh', '.py', '.mjs', '.java', '.json', '.md', '.txt', '.xml'},
}
EXCLUDED_PARTS = {
    '.git', '.signing', '.build-tools', '.data-tools', 'build', 'dist',
    '__pycache__', '.pytest_cache', '.mypy_cache', '.ruff_cache', '.cache',
    '.gradle', '.venv', 'venv', 'node_modules', 'site-packages',
    'wip-1.1',  # internal working notes and helper briefs of the 1.1 work; never distributed
}
PRIVATE_SUFFIXES = {'.p12', '.pfx', '.jks', '.keystore', '.key', '.pem', '.pyc'}
REQUIRED_FILES = {
    'LICENSE', 'NOTICE.md', 'README.md', 'build.sh',
    'android/app/src/main/AndroidManifest.xml',
    'data/NOTICE.md', 'data/FAMILIARITY_NOTICE.md', 'data/wordlist.txt',
    'data/upstream/spreadthewordlist-july-2026.dict',
    'data/familiar-tokens.txt', 'data/familiar-exceptions.txt',
    'data/default-exclusions.txt', 'data/wordfreq-UPSTREAM-CREDITS.md',
    'data/wordfreq-CODE-LICENSE.txt', 'fixtures/templates.json',
    'fixtures/benchmarks/independent-validation.json',
    'fixtures/benchmarks/live-edit-independent-validation.json',
    'engine/vendor/crosshare/LICENSE', 'engine/src/adapter.js',
    'engine/src/witness.js', 'scripts/data/familiarity.js',
    'tooling/package_source.py', 'tooling/dependency-lock.json',
    # 1.1 rebuild inputs: the APK packages the first three, the engine bundle embeds the fourth.
    'data/curated-rules.txt', 'data/CURATED_NOTICE.md', 'fixtures/layout-audit.json', 'data/repeat-rules.txt',
    'tooling/apk-validation.json',
}
REQUIRED_RELEASE_DOCS = {'HANDOFF.md', 'docs/QUICK-START.md', 'docs/VERIFICATION.md'}
PRIVATE_MATERIAL = re.compile(
    rb'-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----'
    rb'|-----BE' rb'GIN PGP PRIVATE KEY BLOCK-----'
    rb'|\bgh[pousr]_[A-Za-z0-9]{30,}\b'
    rb'|\bAKIA[A-Z0-9]{16}\b'
    rb'|\bsk-(?:proj-)?[A-Za-z0-9_-]{40,}\b'
)


def safe_relative_name(name):
    p = PurePosixPath(name)
    if p.is_absolute() or '..' in p.parts or not p.parts or '\\' in name:
        raise ValueError('Unsafe archive path: ' + name)
    if any(c in name for c in '\r\n\0'):
        raise ValueError('Control character in archive path')
    if any(part in EXCLUDED_PARTS for part in p.parts):
        raise ValueError('Excluded source path: ' + name)
    if name.startswith('android/app/src/main/assets/'):
        raise ValueError('Generated Android assets are excluded')
    base = p.name.lower()
    if p.suffix.lower() in PRIVATE_SUFFIXES or base == '.env' or base.startswith('.env.'):
        raise ValueError('Private or generated file type: ' + name)
    if re.search(r'(^|[._-])(password|credentials|signing)([._-]|$)', base):
        raise ValueError('Potential signing or credential file: ' + name)
    if re.search(r'familiar[-_]entries', base) or ('combined' in base and 'familiar' in base):
        raise ValueError('Internal combined familiarity list is excluded: ' + name)
    return p


def validate_content(name, content):
    safe_relative_name(name)
    if name not in ALLOWED_FILES and not any(
            name.startswith(tree + '/') and PurePosixPath(name).suffix.lower() in suffixes
            for tree, suffixes in ALLOWED_TREES.items()):
        raise ValueError('Path is outside the explicit source allowlist: ' + name)
    if PRIVATE_MATERIAL.search(content):
        raise ValueError('Potential private key or credential content: ' + name)
    try:
        text = content.decode('utf-8')
    except UnicodeDecodeError as error:
        raise ValueError('Unexpected binary in source allowlist: ' + name) from error
    lines = [line for line in text.splitlines() if line and not line.startswith('#')]
    if len(lines) > 10000 and all(re.fullmatch(r'[A-Z]{3,21}', line) for line in lines):
        raise ValueError('Unexpected large unscored word list, possible internal intersection: ' + name)


def source_candidates():
    candidates = {ROOT / name for name in ALLOWED_FILES if (ROOT / name).exists()}
    for tree, suffixes in ALLOWED_TREES.items():
        folder = ROOT / tree
        if not folder.exists():
            continue
        if folder.is_symlink():
            raise ValueError('Source tree may not be a symlink: ' + tree)
        for current, directories, files in os.walk(folder, followlinks=False):
            directories[:] = sorted(d for d in directories if d not in EXCLUDED_PARTS)
            if any((Path(current) / d).is_symlink() for d in directories):
                raise ValueError('A source directory contains a symlink: ' + str(Path(current).relative_to(ROOT)))
            for name in files:
                path = Path(current) / name
                if path.suffix.lower() in suffixes:
                    candidates.add(path)
    return sorted(candidates, key=lambda p: p.relative_to(ROOT).as_posix())


def collect_source():
    payload = {}
    for path in source_candidates():
        relative = path.relative_to(ROOT).as_posix()
        safe_relative_name(relative)
        if path.is_symlink() or not path.resolve().is_relative_to(ROOT):
            raise ValueError('Source file may not be a symlink: ' + relative)
        before = path.stat()
        if not stat.S_ISREG(before.st_mode):
            raise ValueError('Source is not a regular file: ' + relative)
        content = path.read_bytes()
        after = path.stat()
        if (before.st_size, before.st_mtime_ns, before.st_ino) != (after.st_size, after.st_mtime_ns, after.st_ino):
            raise ValueError('Source changed while being read; rerun after edits finish: ' + relative)
        validate_content(relative, content)
        payload[relative] = content
    missing = REQUIRED_FILES - payload.keys()
    if missing:
        raise ValueError('Required source files missing: ' + ', '.join(sorted(missing)))
    if len({name.casefold() for name in payload}) != len(payload):
        raise ValueError('Case-insensitive filename collision')
    if sum(map(len, payload.values())) > MAX_SOURCE_BYTES:
        raise ValueError('Unexpected source size; inspect the allowlist before packaging')
    return payload


def version_from(payload):
    manifest = ET.fromstring(payload['android/app/src/main/AndroidManifest.xml'])
    version = manifest.get('{http://schemas.android.com/apk/res/android}versionName')
    if not version or not re.fullmatch(r'\d+\.\d+\.\d+(?:[A-Za-z0-9.-]+)?', version):
        raise ValueError('Invalid application version for archive filename')
    return version


def manifest_for(payload, version, epoch):
    stamp = datetime.fromtimestamp(epoch, timezone.utc)
    if not 1980 <= stamp.year <= 2107:
        raise ValueError('Reproducible timestamp is outside the ZIP date range')
    return {
        'format': 'crossword-studio-source-1', 'version': version,
        'archiveRoot': 'Crossword-Studio-' + version,
        'reproducibleTimestampUtc': stamp.isoformat(), 'sourceDateEpoch': epoch,
        'compression': 'deflate level9; fixed member order, timestamps, permissions, and manifest',
        'manifestScope': 'SHA-256 covers every payload file; the manifest does not hash itself.',
        'policy': 'Explicit source allowlist; no signing material, build caches, downloaded packages, generated Android assets, screenshots, or combined familiarity list.',
        'files': [{'path': name, 'bytes': len(content),
                   'sha256': hashlib.sha256(content).hexdigest(),
                   'mode': '0755' if content.startswith(b'#!') else '0644'}
                  for name, content in sorted(payload.items())],
    }


def verify_archive(path):
    with zipfile.ZipFile(path) as archive:
        infos = archive.infolist()
        if len(infos) > 10000 or sum(i.file_size for i in infos) > MAX_SOURCE_BYTES + 10 * 1024 * 1024:
            raise ValueError('Unexpected archive size')
        if len({i.filename for i in infos}) != len(infos):
            raise ValueError('Duplicate ZIP members')
        manifests = [i for i in infos if len(PurePosixPath(i.filename).parts) == 2 and PurePosixPath(i.filename).name == MANIFEST]
        if len(manifests) != 1:
            raise ValueError('Expected exactly one source manifest')
        manifest = json.loads(archive.read(manifests[0]))
        if manifest.get('format') != 'crossword-studio-source-1':
            raise ValueError('Unknown source manifest format')
        prefix = manifest['archiveRoot'] + '/'
        if not re.fullmatch(r'Crossword-Studio-[A-Za-z0-9.-]+/', prefix):
            raise ValueError('Unsafe archive root')
        expected = {prefix + record['path'] for record in manifest['files']}
        expected.add(prefix + MANIFEST)
        if expected != {i.filename for i in infos}:
            raise ValueError('Archive members do not match the manifest')
        required = REQUIRED_FILES | REQUIRED_RELEASE_DOCS
        missing = required - {record['path'] for record in manifest['files']}
        if missing:
            raise ValueError('Release archive is missing required files: ' + ', '.join(sorted(missing)))
        if archive.testzip() is not None:
            raise ValueError('ZIP CRC verification failed')
        for record in manifest['files']:
            name = record['path']
            content = archive.read(prefix + name)
            validate_content(name, content)
            if len(content) != record['bytes'] or hashlib.sha256(content).hexdigest() != record['sha256']:
                raise ValueError('Source hash or size mismatch: ' + name)
            mode = archive.getinfo(prefix + name).external_attr >> 16
            if stat.S_IFMT(mode) != stat.S_IFREG or stat.S_IMODE(mode) != int(record['mode'], 8):
                raise ValueError('Unexpected source file mode: ' + name)
    return {'archive': str(path), 'files': len(manifest['files']),
            'bytes': path.stat().st_size, 'sha256': hashlib.sha256(path.read_bytes()).hexdigest(),
            'verified': True, 'version': manifest['version']}


def write_archive(output, payload, manifest):
    output.parent.mkdir(parents=True, exist_ok=True)
    handle, temporary = tempfile.mkstemp(prefix=output.name + '.', suffix='.tmp', dir=output.parent)
    os.close(handle)
    temporary = Path(temporary)
    try:
        stamp = datetime.fromtimestamp(manifest['sourceDateEpoch'], timezone.utc).timetuple()[:6]
        contents = dict(payload)
        contents[MANIFEST] = (json.dumps(manifest, indent=2, sort_keys=True) + '\n').encode()
        with zipfile.ZipFile(temporary, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
            for name, content in sorted(contents.items()):
                info = zipfile.ZipInfo(manifest['archiveRoot'] + '/' + name, stamp)
                info.create_system = 3
                info.compress_type = zipfile.ZIP_DEFLATED
                permissions = 0o755 if content.startswith(b'#!') else 0o644
                info.external_attr = (stat.S_IFREG | permissions) << 16
                archive.writestr(info, content, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
        verify_archive(temporary)
        os.replace(temporary, output)
    finally:
        temporary.unlink(missing_ok=True)
    return verify_archive(output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--dry-run', action='store_true', help='Validate and report inventory without writing an archive')
    mode.add_argument('--verify', type=Path, metavar='ARCHIVE', help='Verify an existing archive without extracting it')
    parser.add_argument('--list', action='store_true', help='Include every selected source path in the inventory')
    parser.add_argument('--source-date-epoch', type=int,
                        default=int(os.environ.get('SOURCE_DATE_EPOCH', DEFAULT_EPOCH)))
    args = parser.parse_args()
    if args.verify:
        print(json.dumps(verify_archive(args.verify.resolve()), indent=2))
        return
    payload = collect_source()
    missing_release_docs = sorted(name for name in REQUIRED_RELEASE_DOCS
                                  if name not in payload or not payload[name].strip())
    if missing_release_docs and not args.dry_run:
        raise ValueError('Finish release documentation before packaging: ' + ', '.join(missing_release_docs))
    version = version_from(payload)
    manifest = manifest_for(payload, version, args.source_date_epoch)
    output = ROOT / 'dist' / f'Crossword-Studio-{version}-source.zip'
    if args.dry_run:
        report = {'mode': 'dry-run', 'archiveNotWritten': True, 'output': str(output),
                  'files': len(payload), 'payloadBytes': sum(map(len, payload.values())),
                  'byDirectory': dict(sorted(Counter(name.split('/')[0] for name in payload).items())),
                  'handoffIncluded': 'HANDOFF.md' in payload,
                  'missingReleaseDocs': missing_release_docs,
                  'readyForRelease': not missing_release_docs,
                  'secretAndInternalDataChecks': 'passed',
                  'reproducibleTimestampUtc': manifest['reproducibleTimestampUtc']}
        if args.list:
            report['paths'] = list(payload)
        print(json.dumps(report, indent=2))
    else:
        print(json.dumps(write_archive(output, payload, manifest), indent=2))


if __name__ == '__main__':
    main()
