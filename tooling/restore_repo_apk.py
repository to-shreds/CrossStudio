#!/usr/bin/env python3
"""Restore the exact signed APK from repository parts, checking every checksum."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import tempfile


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def safe_name(value):
    if not isinstance(value, str) or not value or Path(value).name != value or '/' in value or '\\' in value:
        raise ValueError('Artifact names must be plain filenames.')
    return value


def restore(manifest_path, destination=None):
    manifest_path = Path(manifest_path).resolve()
    data = json.loads(manifest_path.read_text())
    name = safe_name(data['file_name'])
    expected = data['sha256']
    if not re.fullmatch(r'[0-9a-f]{64}', expected):
        raise ValueError('Invalid APK checksum.')
    parts = data['parts']
    if not parts or sum(part['bytes'] for part in parts) != data['bytes']:
        raise ValueError('Part sizes do not equal the APK size.')
    target = Path(destination).resolve() if destination else manifest_path.parent / name
    if target.exists():
        if target.stat().st_size == data['bytes'] and digest(target) == expected:
            print('The complete APK already exists and its checksum matches: ' + str(target))
            return target
        raise ValueError('The destination exists with different contents. Choose a new --output path.')
    target.parent.mkdir(parents=True, exist_ok=True)
    handle, temporary = tempfile.mkstemp(prefix='.restoring-apk-', dir=target.parent)
    temporary = Path(temporary)
    try:
        whole = hashlib.sha256()
        with os.fdopen(handle, 'wb') as output:
            for part in parts:
                source = manifest_path.parent / safe_name(part['file_name'])
                if source.stat().st_size != part['bytes']:
                    raise ValueError('Wrong part size: ' + source.name)
                current = hashlib.sha256()
                with source.open('rb') as stream:
                    for block in iter(lambda: stream.read(1024 * 1024), b''):
                        current.update(block)
                        whole.update(block)
                        output.write(block)
                if current.hexdigest() != part['sha256']:
                    raise ValueError('Part checksum mismatch: ' + source.name)
        if temporary.stat().st_size != data['bytes'] or whole.hexdigest() != expected:
            raise ValueError('Reconstructed APK checksum mismatch.')
        os.replace(temporary, target)
    finally:
        temporary.unlink(missing_ok=True)
    print('Restored and verified: ' + str(target))
    return target


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    available = list(Path(__file__).parent.glob('Crossword-Studio-*-apk-parts.json'))
    available.sort(key=lambda p: tuple(int(n) for n in re.findall(r'\d+', p.name)))
    latest = available[-1] if available else Path(__file__).with_name('Crossword-Studio-0.2.0-apk-parts.json')
    parser.add_argument('manifest', nargs='?', default=str(latest))
    parser.add_argument('--output')
    args = parser.parse_args()
    restore(args.manifest, args.output)
