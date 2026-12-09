"""Independently inspect an Android package and verify the original signer on release files."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile
from xml.etree import ElementTree as ET

from build_apk import ROOT, CACHE, RELEASE_CERT, RELEASE_PACKAGE

BUILD_TOOLS = CACHE / 'build-tools/android-16'


def inspect_package(apk):
    info = subprocess.check_output([BUILD_TOOLS / 'aapt2', 'dump', 'badging', apk], text=True)
    subprocess.run([BUILD_TOOLS / 'zipalign', '-c', '-P', '16', '4', apk], check=True)
    manifest = ET.parse(ROOT / 'android/app/src/main/AndroidManifest.xml').getroot()
    ns = '{http://schemas.android.com/apk/res/android}'
    code = int(manifest.get(ns + 'versionCode'))
    version = manifest.get(ns + 'versionName')
    expected = f"name='{RELEASE_PACKAGE}' versionCode='{code}' versionName='{version}'"
    if code <= 2 or expected not in info.splitlines()[0]:
        raise ValueError('Production package ID or increasing version does not match')
    recorded = json.loads((ROOT / 'tooling/apk-validation.json').read_text())
    assets = ROOT / 'android/app/src/main/assets'
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)) or archive.testzip() is not None:
            raise ValueError('Damaged APK')
        for source in assets.rglob('*'):
            if source.is_file() and archive.read('assets/' + source.relative_to(assets).as_posix()) != source.read_bytes():
                raise ValueError('Packaged asset differs from build input: ' + source.name)
        for name in recorded['nativeLibraries'] + recorded['licenseAssets']:
            if name not in names:
                raise ValueError('Missing runtime or notice: ' + name)
        if {name for name in names if name.endswith('.so')} != set(recorded['nativeLibraries']):
            raise ValueError('Unexpected native ABI set')
        frozen = {}
        if version == '0.3.0':
            for name, reference in recorded['packagedInputsVerified'].items():
                frozen[name] = hashlib.sha256(archive.read(name)).hexdigest()
                if frozen[name] != reference['sha256']:
                    raise ValueError('Standard input differs from recovered baseline: ' + name)
        elif tuple(map(int, version.split('.'))) >= (0, 4, 0):
            # The engine gains Advanced fill, but every Standard vocabulary and layout input is
            # unchanged, and the Advanced-only inputs are exactly the reviewed files.
            pinned = {name: ref for name, ref in recorded['packagedInputsVerified'].items() if name != 'assets/crossword-engine.js'}
            pinned.update(recorded['advancedInputs'])
            if tuple(map(int, version.split('.'))) >= (1, 0, 0):
                # 1.0 replaces the layout catalog with its reviewed 288-layout version; nothing else changes.
                pinned['assets/layout-catalog.json'] = recorded['layoutCatalog1_0']
            if tuple(map(int, version.split('.'))) >= (1, 1, 0):
                # 1.1 adds the Curated rules, their notice and the gallery audit; every earlier pin stays.
                pinned.update(recorded['inputs1_1'])
            for name, reference in pinned.items():
                if name not in names:
                    raise ValueError('Missing pinned input: ' + name)
                frozen[name] = hashlib.sha256(archive.read(name)).hexdigest()
                if frozen[name] != reference['sha256']:
                    raise ValueError('Pinned input differs from its reviewed version: ' + name)
            if tuple(map(int, version.split('.'))) >= (1, 1, 0):
                # The reviewed repeat exceptions are not a separate asset: engine/build.mjs embeds them
                # in the engine bundle, so the bundle must carry exactly the pinned file.
                rules = recorded['repeatRules1_1']
                text = (ROOT / rules['source']).read_bytes()
                if hashlib.sha256(text).hexdigest() != rules['sha256']:
                    raise ValueError('Repeat rules differ from their reviewed version: ' + rules['source'])
                embedded = ('const REPEAT_RULES_TEXT=' + json.dumps(text.decode('utf-8'), ensure_ascii=False) + ';\n').encode('utf-8')
                if embedded not in archive.read(rules['embeddedIn']):
                    raise ValueError('The engine bundle does not embed the pinned repeat rules')
                frozen[rules['embeddedIn'] + '#REPEAT_RULES_TEXT'] = rules['sha256']
    return {'package': RELEASE_PACKAGE, 'versionCode': code, 'version': version,
            'sha256': hashlib.sha256(apk.read_bytes()).hexdigest(), 'bytes': apk.stat().st_size,
            'abis': ['arm64-v8a', 'x86_64'], 'zipAlignmentKiB': 16, 'offlineAssetsChecked': True,
            'frozenInputs': frozen, 'certificateChecked': False}


# Pins of the current release that may be recomputed from their files. Earlier pins are frozen.
REPINNABLE = ('inputs1_1', 'repeatRules1_1')


def repin():
    """Recompute the 1.1 pins from the files and check that every earlier pin still matches its file."""
    path = ROOT / 'tooling/apk-validation.json'
    recorded = json.loads(path.read_text())
    digest = lambda source: hashlib.sha256((ROOT / source).read_bytes()).hexdigest()
    frozen = {name: ref for name, ref in recorded['packagedInputsVerified'].items() if name != 'assets/crossword-engine.js'}
    frozen.update(recorded['advancedInputs'])
    frozen['assets/layout-catalog.json'] = recorded['layoutCatalog1_0']
    stale = sorted(name for name, ref in frozen.items() if digest(ref['source']) != ref['sha256'])
    if stale:
        raise ValueError('Frozen earlier pins no longer match their files (not repinned): ' + ', '.join(stale))
    changed = []
    for name, ref in [(n, r) for n, r in recorded['inputs1_1'].items()] + [('repeatRules1_1', recorded['repeatRules1_1'])]:
        now = digest(ref['source'])
        if now != ref['sha256']:
            changed.append({'pin': name, 'source': ref['source'], 'old': ref['sha256'], 'new': now})
            ref['sha256'] = now
    if changed:
        path.write_text(json.dumps(recorded, indent=2, ensure_ascii=False) + '\n')
    return {'file': 'tooling/apk-validation.json', 'changed': changed, 'frozenPinsChecked': len(frozen)}


def verify(apk):
    signer = subprocess.check_output(['java', '-jar', BUILD_TOOLS / 'lib/apksigner.jar',
                                      'verify', '--print-certs', apk], text=True)
    if 'Signer #1 certificate SHA-256 digest: ' + RELEASE_CERT not in signer.splitlines():
        raise ValueError('APK is signed by a different certificate')
    report = inspect_package(apk)
    report.update(certificateChecked=True, certificateSha256=RELEASE_CERT)
    return report


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path, nargs='?')
    parser.add_argument('--inspect-inputs', action='store_true', help='Check production packaging before the private signer is available')
    parser.add_argument('--repin', action='store_true', help='Recompute the 1.1 pins in tooling/apk-validation.json from their files (no APK needed)')
    args = parser.parse_args()
    if args.repin:
        print(json.dumps(repin(), indent=2))
    elif args.apk is None:
        parser.error('an APK path is required unless --repin is given')
    else:
        print(json.dumps(inspect_package(args.apk) if args.inspect_inputs else verify(args.apk), indent=2))
