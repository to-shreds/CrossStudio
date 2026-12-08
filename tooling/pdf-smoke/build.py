#!/usr/bin/env python3
"""Build a small framework-only Android app from the exact production PDF sources."""
from pathlib import Path
import hashlib
import importlib.util
import json
import os
import shutil
import subprocess
import sys
import zipfile
ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'tooling/pdf-smoke'
STAGING = ROOT / 'build/pdf-smoke-source'
BUILD = ROOT / 'build/pdf-smoke-build'
CACHE = ROOT / '.build-tools'
spec = importlib.util.spec_from_file_location('production_builder', ROOT / 'tooling/build_apk.py')
builder = importlib.util.module_from_spec(spec)
spec.loader.exec_module(builder)
builder.require_tools()
for folder in (STAGING, BUILD):
    if folder.exists():
        shutil.rmtree(folder)
    folder.mkdir(parents=True)
shutil.copytree(SOURCE / 'java', STAGING / 'java')
shutil.copy2(SOURCE / 'AndroidManifest.xml', STAGING / 'AndroidManifest.xml')
production = ROOT / 'android/app/src/main/java/com/jon/crosswordstudio'
target = STAGING / 'java/com/jon/crosswordstudio'
names = ('SubmissionData.java', 'PuzFormat.java', 'SubmissionProfiles.java', 'PublisherRules.java', 'NytSubmission.java', 'SubmissionPdf.java')
for name in names:
    shutil.copy2(production / name, target / name)
assets = STAGING / 'assets'
assets.mkdir()
for name in ('daily15-reviewed.json', 'sunday21-reviewed.json'):
    shutil.copy2(ROOT / 'fixtures/benchmarks' / name, assets / name)
for folder in ('classes','generated','dex'):
    (BUILD/folder).mkdir()
bt = CACHE / 'build-tools/android-16'
android = CACHE / 'platform/android-36/android.jar'
def run(args):
    subprocess.run([str(x) for x in args], cwd=ROOT, check=True)
run([bt/'aapt2','link','-o',BUILD/'resources.ap_','-I',android,'--manifest',STAGING/'AndroidManifest.xml','--java',BUILD/'generated','-A',assets])
sources = sorted((STAGING/'java').rglob('*.java')) + sorted((BUILD/'generated').rglob('*.java'))
run(['java','-jar',CACHE/'ecj-3.40.0.jar','-8','-encoding','UTF-8','-warn:-unused','-bootclasspath',str(android)+os.pathsep+str(bt/'core-lambda-stubs.jar'),'-d',BUILD/'classes',*sources])
with zipfile.ZipFile(BUILD/'classes.jar','w',compression=zipfile.ZIP_DEFLATED) as archive:
    for path in sorted((BUILD/'classes').rglob('*.class')):
        archive.write(path,path.relative_to(BUILD/'classes').as_posix())
run(['java','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','29','--lib',android,'--output',BUILD/'dex',BUILD/'classes.jar'])
shutil.copy2(BUILD/'resources.ap_',BUILD/'unsigned.apk')
with zipfile.ZipFile(BUILD/'unsigned.apk','a',compression=zipfile.ZIP_DEFLATED) as archive:
    for path in sorted((BUILD/'dex').glob('classes*.dex')):
        archive.write(path,path.name)
run([bt/'zipalign','-f','4',BUILD/'unsigned.apk',BUILD/'aligned.apk'])
key,password,alias=builder.emulator_identity()
output=CACHE/'pdf-smoke.apk'
run(['java','-jar',bt/'lib/apksigner.jar','sign','--ks',key,'--ks-key-alias',alias,'--ks-pass','file:'+str(password),'--out',output,BUILD/'aligned.apk'])
run(['java','-jar',bt/'lib/apksigner.jar','verify','--verbose',output])
result={'apk':str(output),'bytes':output.stat().st_size,'sha256':hashlib.sha256(output.read_bytes()).hexdigest(),'runtime':'Android framework PdfDocument; no V8 dependency','productionSources':{name:hashlib.sha256((production/name).read_bytes()).hexdigest() for name in names}}
(CACHE/'pdf-smoke-build.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result,indent=2))
