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
            for name, reference in pinned.items():
                frozen[name] = hashlib.sha256(archive.read(name)).hexdigest()
                if frozen[name] != reference['sha256']:
                    raise ValueError('Pinned input differs from its reviewed version: ' + name)
    return {'package': RELEASE_PACKAGE, 'versionCode': code, 'version': version,
            'sha256': hashlib.sha256(apk.read_bytes()).hexdigest(), 'bytes': apk.stat().st_size,
            'abis': ['arm64-v8a', 'x86_64'], 'zipAlignmentKiB': 16, 'offlineAssetsChecked': True,
            'frozenInputs': frozen, 'certificateChecked': False}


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
    parser.add_argument('apk', type=Path)
    parser.add_argument('--inspect-inputs', action='store_true', help='Check production packaging before the private signer is available')
    args = parser.parse_args()
    print(json.dumps(inspect_package(args.apk) if args.inspect_inputs else verify(args.apk), indent=2))
