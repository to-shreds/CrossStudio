"""Independently check packaged inputs, Android identity and signer on the exact release file."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile
from xml.etree import ElementTree as ET

from build_apk import ROOT, CACHE, RELEASE_CERT, RELEASE_PACKAGE

def verify(apk):
    bt=CACHE/"build-tools/android-16"
    info=subprocess.check_output([bt/"aapt2","dump","badging",apk],text=True)
    signer=subprocess.check_output(["java","-jar",bt/"lib/apksigner.jar","verify","--print-certs",apk],text=True)
    subprocess.run([bt/"zipalign","-c","-P","16","4",apk],check=True)
    manifest=ET.parse(ROOT/"android/app/src/main/AndroidManifest.xml").getroot()
    ns="{http://schemas.android.com/apk/res/android}"
    code=int(manifest.get(ns+"versionCode")); version=manifest.get(ns+"versionName")
    if (code<=2 or f"name='{RELEASE_PACKAGE}' versionCode='{code}' versionName='{version}'" not in info.splitlines()[0]
            or "Signer #1 certificate SHA-256 digest: "+RELEASE_CERT not in signer.splitlines()):
        raise ValueError("Release application ID, version or certificate mismatch")
    recorded=json.loads((ROOT/"tooling/apk-validation.json").read_text())
    with zipfile.ZipFile(apk) as archive:
        names=archive.namelist()
        if len(names)!=len(set(names)) or archive.testzip() is not None: raise ValueError("Damaged APK")
        assets=ROOT/"android/app/src/main/assets"
        for file in assets.rglob("*"):
            if file.is_file() and archive.read("assets/"+file.relative_to(assets).as_posix())!=file.read_bytes():
                raise ValueError("Packaged asset mismatch: "+file.name)
        for name in recorded["nativeLibraries"]+recorded["licenseAssets"]:
            if name not in names: raise ValueError("Missing runtime or notice: "+name)
        if set(n for n in names if n.endswith(".so"))!=set(recorded["nativeLibraries"]):
            raise ValueError("Unexpected native ABI set")
        if version=="0.3.0":
            for name,ref in recorded["packagedInputsVerified"].items():
                if hashlib.sha256(archive.read(name)).hexdigest()!=ref["sha256"]:
                    raise ValueError("0.3.0 Standard input differs from recovered baseline: "+name)
    return {"package":RELEASE_PACKAGE,"versionCode":code,"version":version,"certificateSha256":RELEASE_CERT,
            "sha256":hashlib.sha256(apk.read_bytes()).hexdigest(),"bytes":apk.stat().st_size,
            "abis":["arm64-v8a","x86_64"],"zipAlignmentKiB":16,"offlineAssetsChecked":True}

if __name__=="__main__":
    parser=argparse.ArgumentParser();parser.add_argument("apk",type=Path)
    print(json.dumps(verify(parser.parse_args().apk),indent=2))
